package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.core.sincronizacion.Canal
import es.carteraconjunta.core.sincronizacion.CodigoSas
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.Emparejamiento
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.Limites
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import es.carteraconjunta.core.sincronizacion.Sincronizacion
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
    /** El nombre de la versión de la app de este móvil: se dice al otro si las bases de datos no coinciden. */
    private val versionApp: String = "",
    /** Se llama cuando un fallo es de los que no se arreglan solos (otra versión de la app, la hora): para avisar ya. */
    private val alAtascarse: () -> Unit = {},
    /** Se llama tras cada sincronización que ha ido bien, con lo recibido ya guardado. */
    private val alIrBien: () -> Unit = {},
    /** Se llama justo antes de cada sincronización, sin ninguna otra en marcha. */
    private val alEmpezar: () -> Unit = {},
) {
    private val enCurso = Semaphore(1)
    private val _ultima = MutableStateFlow(estado?.ultima())

    /** Última sincronización (bien o mal), para Ajustes. */
    val ultima: StateFlow<UltimaSincronizacion?> = _ultima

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
     * Desempareja este móvil: olvida al otro, la clave de emparejamiento y lo que llevaba recibido de él, y deja la
     * última sincronización como antes de emparejar. Desde aquí ya no pasa cambios con el otro móvil hasta que se
     * vuelvan a emparejar estando juntos.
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
            alEmpezar()
            var autenticado = false
            val sincronizacion = Sincronizacion(
                datos, idPropio(), maximoMensaje,
                alAutenticar = {
                    autenticado = true
                    alAutenticar()
                },
                // Con versiones distintas de la base de datos no se pasan cambios, tampoco por Nearby ni por la wifi.
                esquema = datos.versionEsquema,
                app = versionApp,
            )
            val resultado = try {
                when (rol) {
                    Rol.INICIADOR -> sincronizacion.comoIniciador(canal, emparejados::claveDe)
                    Rol.RESPONDEDOR -> sincronizacion.comoRespondedor(canal, emparejados::claveDe)
                }
            } catch (e: Exception) {
                if (autenticado || anotarSinAutenticar) anotarFallo(via, e)
                throw e
            }
            anotar(
                UltimaSincronizacion(ahora(), via, true, resultado.enviados, resultado.recibidos),
                "${resultado.enviados} enviados, ${resultado.recibidos} recibidos, ${resultado.cambiados} cambios, " +
                    "${resultado.secretosCambiados} claves",
            )
            // Lo recibido ya está guardado: un fallo aquí no puede dar por mala la sincronización.
            runCatching(alIrBien)
            return resultado
        } finally {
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

    /**
     * Apunta que la última sincronización falló por [e], con el motivo en palabras para Ajustes (otra versión de la app,
     * la hora de un móvil, la conexión). La wifi lo usa también cuando ve al otro móvil y no llega a conectar.
     */
    fun anotarFallo(via: Via, e: Throwable) {
        val appOtro = (e as? ErrorSincronizacion.VersionDistinta)?.appOtro
        val motivo = ControladorNearby.motivo(e, false)
        anotar(UltimaSincronizacion(ahora(), via, false, 0, 0, motivo, appOtro), "fallo: ${tipoDeFallo(e)}")
        if (motivo == MotivoFallo.VERSION || motivo == MotivoFallo.RELOJ) runCatching(alAtascarse)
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
            is ErrorSincronizacion, is EsquemaDistinto, is SincronizacionOcupada -> e.javaClass.simpleName
            is java.io.IOException -> "red"
            else -> "error"
        }
    }
}
