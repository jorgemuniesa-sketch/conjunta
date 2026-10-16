package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.CabecerasPsu
import es.carteraconjunta.core.banco.ClienteEnableBanking
import es.carteraconjunta.core.banco.ErrorBanco
import es.carteraconjunta.core.banco.LectorCuenta
import es.carteraconjunta.core.banco.VueltaBanco
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock

/** Bancos que se conectan desde la app, con los países donde se buscan en `GET /aspsps` por orden. */
enum class BancoConocido(val nombre: String, val paises: List<String>) {
    IBERCAJA("Ibercaja", listOf("ES")),

    /** Enable Banking lo anunció como *Trade Republic (DE)*: si no está en España, se busca en Alemania. */
    TRADE_REPUBLIC("Trade Republic", listOf("ES", "DE")),
}

/** Falta la clave de Enable Banking de quien quiere conectar. */
class SinClaveBanco : Exception("Falta la clave de Enable Banking en Ajustes")

/** El banco no aparece en la lista de Enable Banking de ninguno de sus países. */
class BancoNoEncontrado(banco: BancoConocido) :
    Exception("${banco.nombre} no aparece en Enable Banking (${banco.paises.joinToString()})")

/**
 * Conexión de un banco (fase 5): autorización en el navegador, vuelta a la app, sesión y cuentas, y descarga del
 * historial completo, que el banco solo da la primera hora tras autorizar.
 */
class ConexionBancos(
    private val repo: RepositorioBancos,
    private val sesiones: SesionesBanco,
    private val clientes: (Persona) -> ClienteEnableBanking?,
    private val ahora: () -> Long,
    private val reloj: Clock = Clock.systemUTC(),
    /** Dónde se apunta, antes de guardar el historial, que aún no se ha recategorizado (ver [ApunteRecalculo]). */
    private val apunte: ApunteRecalculo? = null,
    private val alCambiarMovimientos: suspend () -> Unit = {},
) {
    sealed interface Resultado {
        /** [sinAcceso]: cuentas que el banco devolvió sin `uid` (no se pueden leer). */
        class Conectado(val banco: String, val cuentas: Int, val sinAcceso: Int, val movimientos: Int, val avisos: List<String>) : Resultado

        class Cancelado(val descripcion: String?) : Resultado

        /** La vuelta no corresponde a la autorización pendiente de este móvil: se ignora. */
        data object StateNoValido : Resultado

        /** No hay ninguna autorización empezada en este móvil. */
        data object SinPendiente : Resultado
    }

    /**
     * Busca el banco, pide la autorización y guarda el `state` para comprobar la vuelta. Devuelve la URL que hay que
     * abrir en el navegador. Lanza [SinClaveBanco], [BancoNoEncontrado] o [ErrorBanco].
     */
    suspend fun iniciar(persona: Persona, banco: BancoConocido): String = withContext(Dispatchers.IO) {
        val cliente = clientes(persona) ?: throw SinClaveBanco()
        val aspsp = cliente.buscarBanco(banco.nombre, banco.paises) ?: throw BancoNoEncontrado(banco)
        val autorizacion = cliente.iniciarAutorizacion(aspsp, URL_VUELTA, idioma = "es")
        sesiones.guardarPendiente(
            AutorizacionPendiente(
                state = autorizacion.state,
                persona = persona,
                banco = aspsp.nombre,
                pais = aspsp.pais,
                cabecerasRequeridas = aspsp.cabecerasPsuRequeridas,
                creadaEn = ahora(),
            ),
        )
        autorizacion.url
    }

    /**
     * Procesa la vuelta del banco: comprueba el `state`, crea la sesión, guarda cuentas (emparejadas por
     * `identification_hash`) y sesiones, y descarga el historial completo de cada cuenta.
     * [url] es la que abre la app ([ESQUEMA_VUELTA]) o la que pega el usuario (`https://localhost/vuelta?code=…&state=…`
     * u otra): solo cuentan su `code` y su `state`.
     * Lanza [ErrorBanco] si no se puede crear la sesión; los fallos del historial van en los avisos.
     */
    suspend fun completar(url: String, presencia: CabecerasPsu?, maxPeticiones: Int = LectorBancos.MAX_PETICIONES): Resultado {
        val pendiente = sesiones.pendiente(ahora()) ?: return Resultado.SinPendiente
        val code = when (val vuelta = VueltaBanco.leer(url.trim(), pendiente.state)) {
            is VueltaBanco.Autorizada -> vuelta.code
            is VueltaBanco.Cancelada -> {
                sesiones.borrarPendiente()
                return Resultado.Cancelado(vuelta.descripcion ?: vuelta.error)
            }
            // Una vuelta falsa o de otra autorización no gasta la pendiente: la buena puede llegar después.
            VueltaBanco.StateNoValido, VueltaBanco.NoValida -> return Resultado.StateNoValido
        }
        // El `code` solo vale una vez: la autorización pendiente ya no sirve, salga bien o mal.
        sesiones.borrarPendiente()
        val inicio = ahora()
        val cliente = clientes(pendiente.persona) ?: throw SinClaveBanco()
        val sesion = withContext(Dispatchers.IO) { cliente.crearSesion(code) }

        val conectadas = mutableListOf<Pair<String, String>>()
        for (cuenta in sesion.cuentas) {
            val uid = cuenta.uid ?: continue
            val id = repo.guardarCuentaConectada(sesion, cuenta, pendiente.persona, pendiente.cabecerasRequeridas)
            sesiones.guardar(id, SesionCuenta(sesion.sessionId, sesion.validaHasta, pendiente.persona, uid, sesion.banco, sesion.pais))
            conectadas += id to uid
        }

        val avisos = mutableListOf<String>()
        var movimientos = 0
        val lector = LectorCuenta(cliente, reloj)
        // Antes de guardar el historial: si Android cierra la app a medias, el siguiente arranque lo recategoriza.
        val pedido = apunte?.apuntar()
        for ((id, uid) in conectadas) {
            val cuenta = repo.cuenta(id) ?: continue
            val nombre = LectorBancos.nombreCuenta(cuenta)
            val conCabeceras = presencia?.paraBanco(pendiente.cabecerasRequeridas).orEmpty().isNotEmpty()
            val paginas = maxPeticiones - cliente.peticiones - 1 - (if (conCabeceras) 1 else 0)
            if (paginas < 1) {
                avisos += "$nombre: no quedaron peticiones para el historial; se leerán los últimos días en la siguiente pasada"
                continue
            }
            try {
                val lectura = withContext(Dispatchers.IO) {
                    lector.leerHistorial(id, uid, cuenta.currency, presencia, pendiente.cabecerasRequeridas, paginas)
                }
                movimientos += repo.guardarLectura(id, lectura)
                if (!lectura.completa) avisos += "$nombre: el historial era demasiado largo y se descargó en parte"
            } catch (e: ErrorBanco) {
                avisos += "$nombre: ${e.message}"
            }
        }
        val sinAcceso = sesion.cuentas.size - conectadas.size
        val nota = "Conectado ${sesion.banco}: ${conectadas.size} cuentas, $movimientos movimientos del historial." +
            (if (sinAcceso > 0) " $sinAcceso cuentas sin acceso." else "") +
            avisos.joinToString("") { " $it" }
        repo.registrar(inicio, avisos.isEmpty(), nota)
        if (movimientos > 0) {
            alCambiarMovimientos()
        } else if (pedido != null) {
            apunte.hecho(pedido)
        }
        return Resultado.Conectado(sesion.banco, conectadas.size, sinAcceso, movimientos, avisos)
    }

    companion object {
        /**
         * `redirect_url` que se manda en `POST /auth` y que hay que registrar en la aplicación de Enable Banking.
         * Enable Banking no acepta esquemas propios (`carteraconjunta://`), así que es una página estática mínima, sin
         * datos, que reenvía la consulta (`code`, `state`) a [ESQUEMA_VUELTA]. Se cambia aquí y en el panel.
         */
        const val URL_VUELTA = "https://jorgemuniesa-sketch.github.io/conjunta-legal/vuelta.html"

        /**
         * Dirección que abre [VueltaBancoActivity]. Si se cambia, hay que cambiar también su `intent-filter` en el
         * manifiesto (bloque `bancos`).
         */
        const val ESQUEMA_VUELTA = "carteraconjunta://vuelta"
    }
}
