package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.core.sincronizacion.Buzon
import es.carteraconjunta.core.sincronizacion.Canal
import es.carteraconjunta.core.sincronizacion.CodigoSas
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.Emparejamiento
import es.carteraconjunta.core.sincronizacion.ErrorBuzon
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.Limites
import es.carteraconjunta.core.sincronizacion.ResultadoBuzon
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import es.carteraconjunta.core.sincronizacion.Sincronizacion
import es.carteraconjunta.core.sincronizacion.TransporteBuzon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** Ya hay otra sincronización en marcha (por ejemplo, la automática de la wifi). */
class SincronizacionOcupada : Exception("Ya hay una sincronización en marcha")

/**
 * Emparejar y sincronizar sobre cualquier [Canal], sea Nearby, un socket de la wifi o memoria en las pruebas.
 * Lleva el estado de la última sincronización y la registra en `sync_runs`. Todo bloquea: se llama desde un hilo
 * de fondo. Nunca anota contenido ni secretos: solo cuántos registros y el tipo de fallo.
 */
class Sincronizador(
    val datos: DatosRoom,
    val emparejados: Emparejados,
    private val idPropio: () -> String,
    private val ahora: () -> Long,
    private val estado: EstadoSincronizacion? = null,
    private val registrar: (EjecucionE) -> Unit = {},
) {
    private val enCurso = Semaphore(1)
    private val _ultima = MutableStateFlow(estado?.ultima())

    /** Última sincronización (bien o mal), para Ajustes. */
    val ultima: StateFlow<UltimaSincronizacion?> = _ultima

    private val _buzon = MutableStateFlow(EstadoPasadaBuzon(false, estado?.buzonBien() ?: 0L, estado?.buzonFallo()))

    /** Cómo va el buzón cifrado, para Ajustes. */
    val buzon: StateFlow<EstadoPasadaBuzon> = _buzon

    private val _emparejamientos = MutableStateFlow(0)

    /** Cambia cada vez que este móvil se empareja o se desempareja, para que Ajustes vuelva a mirar si lo está. */
    val emparejamientos: StateFlow<Int> = _emparejamientos

    /**
     * Empareja con el móvil del otro lado de [canal]. [decidir] recibe el código de 6 cifras y devuelve si la persona
     * dice que coincide con el de la otra pantalla (puede bloquear hasta que conteste). Si coincide y el otro también
     * lo confirma, guarda el emparejamiento y lo devuelve; si no, lanza [ErrorSincronizacion.Cancelado].
     */
    fun emparejar(canal: Canal, rol: Rol, decidir: (CodigoSas) -> Boolean): Emparejado {
        val emparejamiento = Emparejamiento(canal, rol, idPropio())
        val codigo = emparejamiento.codigo()
        val coincide = try {
            decidir(codigo)
        } catch (e: Throwable) {
            emparejamiento.cancelar()
            throw e
        }
        if (!coincide) {
            emparejamiento.cancelar()
            throw ErrorSincronizacion.Cancelado()
        }
        return emparejamiento.confirmar().also {
            emparejados.guardar(it)
            _emparejamientos.value += 1
        }
    }

    /**
     * Desempareja este móvil: olvida al otro, la clave de emparejamiento, lo que llevaba recibido de él y lo recordado
     * del buzón, y deja la última sincronización como antes de emparejar. Desde aquí ya no pasa cambios con el otro
     * móvil, ni directamente ni por el buzón, hasta que se vuelvan a emparejar estando juntos.
     *
     * No borra nada más: los datos de las tablas, las claves de los bancos, la de EODHD y las sesiones se quedan como
     * están (en los dos móviles). Si hay una sincronización en marcha espera [esperaMs] y, si no termina, lanza
     * [SincronizacionOcupada] sin haber cambiado nada.
     */
    fun desemparejar(esperaMs: Long = 0) {
        enExclusiva(esperaMs) {
            emparejados.olvidar()
            estado?.olvidar()
            _ultima.value = null
            _buzon.value = EstadoPasadaBuzon(false, 0L, null)
            _emparejamientos.value += 1
        }
    }

    /**
     * Una sincronización completa con el móvil emparejado. Si ya hay otra en marcha, espera [esperaMs] y si no
     * termina lanza [SincronizacionOcupada]. [maximoMensaje] lo fija el transporte (igual en los dos móviles).
     *
     * [alAutenticar] se llama en cuanto el otro lado demuestra ser el móvil emparejado, antes de pasar nada. Con
     * [anotarSinAutenticar] a false, un intento que no llega a ese punto no queda como sincronización fallida: en la
     * wifi puede llamar a la puerta cualquiera de la red, y eso no es un fallo con el otro móvil.
     */
    fun sincronizar(
        canal: Canal,
        rol: Rol,
        via: Via,
        maximoMensaje: Int = Limites.MAXIMO_MENSAJE,
        esperaMs: Long = 0,
        alAutenticar: () -> Unit = {},
        anotarSinAutenticar: Boolean = true,
    ): ResultadoSincronizacion {
        if (!enCurso.tryAcquire(esperaMs, TimeUnit.MILLISECONDS)) throw SincronizacionOcupada()
        try {
            var autenticado = false
            val sincronizacion = Sincronizacion(
                datos, idPropio(), maximoMensaje,
                alAutenticar = {
                    autenticado = true
                    alAutenticar()
                },
            )
            val resultado = try {
                when (rol) {
                    Rol.INICIADOR -> sincronizacion.comoIniciador(canal, emparejados::claveDe)
                    Rol.RESPONDEDOR -> sincronizacion.comoRespondedor(canal, emparejados::claveDe)
                }
            } catch (e: Exception) {
                if (autenticado || anotarSinAutenticar) {
                    anotar(UltimaSincronizacion(ahora(), via, false, 0, 0), "fallo: ${tipoDeFallo(e)}")
                }
                throw e
            }
            anotar(
                UltimaSincronizacion(ahora(), via, true, resultado.enviados, resultado.recibidos),
                "${resultado.enviados} enviados, ${resultado.recibidos} recibidos, ${resultado.cambiados} cambios, " +
                    "${resultado.secretosCambiados} claves",
            )
            return resultado
        } finally {
            enCurso.release()
        }
    }

    /**
     * Una pasada por el buzón cifrado: baja lo que el otro móvil dejó, lo une y sube lo propio si ha cambiado. No hace
     * falta que el otro móvil esté cerca ni conectado. Devuelve null si este móvil no está emparejado.
     *
     * Solo queda como sincronización (en `sync_runs` y en «última sincronización») cuando llega un bloque nuevo del
     * otro móvil: subir sin recibir nada no demuestra que los dos sigan al día. Un fallo de red no se anota, porque
     * se reintenta solo; los demás, sí.
     */
    fun porBuzon(transporte: TransporteBuzon, esperaMs: Long = 0): ResultadoBuzon? {
        val idOtro = emparejados.idOtro() ?: return null
        val clave = emparejados.claveDe(idOtro) ?: return null
        if (!enCurso.tryAcquire(esperaMs, TimeUnit.MILLISECONDS)) throw SincronizacionOcupada()
        try {
            _buzon.value = _buzon.value.copy(enCurso = true)
            val resultado = try {
                Buzon(datos, idPropio(), transporte, emparejados.estadoBuzon, esquema = datos.versionEsquema).pasada(idOtro, clave)
            } catch (e: Exception) {
                val tipo = tipoDeFallo(e)
                estado?.guardarBuzon(ahora(), tipo)
                _buzon.value = EstadoPasadaBuzon(false, _buzon.value.ultimaBien, tipo)
                if (e !is ErrorBuzon.Red) anotar(UltimaSincronizacion(ahora(), Via.BUZON, false, 0, 0), "fallo: $tipo")
                throw e
            }
            val cuando = ahora()
            estado?.guardarBuzon(cuando, null)
            _buzon.value = EstadoPasadaBuzon(false, cuando, null)
            if (resultado.bajado) {
                anotar(
                    UltimaSincronizacion(cuando, Via.BUZON, true, resultado.enviados, resultado.recibidos),
                    "${resultado.enviados} enviados, ${resultado.recibidos} recibidos, ${resultado.cambiados} cambios",
                )
            }
            return resultado
        } finally {
            // Pase lo que pase (también quedarse sin memoria), la pantalla no se queda en «comprobando».
            if (_buzon.value.enCurso) _buzon.value = _buzon.value.copy(enCurso = false)
            enCurso.release()
        }
    }

    /**
     * Ejecuta [trabajo] sin ninguna sincronización a la vez: lo usa la restauración de una copia, que sustituye las
     * tablas enteras. Si hay una sincronización en marcha espera [esperaMs] y, si no termina, lanza
     * [SincronizacionOcupada].
     */
    fun <T> enExclusiva(esperaMs: Long, trabajo: () -> T): T {
        if (!enCurso.tryAcquire(esperaMs, TimeUnit.MILLISECONDS)) throw SincronizacionOcupada()
        try {
            return trabajo()
        } finally {
            enCurso.release()
        }
    }

    private fun anotar(u: UltimaSincronizacion, nota: String) {
        estado?.guardar(u)
        _ultima.value = u
        try {
            registrar(EjecucionE(kind = TIPO_EJECUCION, startedAt = u.cuando, ok = u.ok, note = "${u.via.name.lowercase()}: $nota"))
        } catch (e: Exception) {
            // Registrar es secundario: no se pierde la sincronización por no poder anotarla.
        }
    }

    companion object {
        const val TIPO_EJECUCION = "sincronizar"

        /** Nombre del tipo de fallo, sin el mensaje: un error de red puede citar direcciones y uno de datos, contenido. */
        fun tipoDeFallo(e: Throwable): String = when (e) {
            is ErrorSincronizacion, is ErrorBuzon, is EsquemaDistinto, is SincronizacionOcupada -> e.javaClass.simpleName
            is java.io.IOException -> "red"
            else -> "error"
        }
    }
}
