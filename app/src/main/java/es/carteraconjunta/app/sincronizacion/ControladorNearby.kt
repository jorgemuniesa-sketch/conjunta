package es.carteraconjunta.app.sincronizacion

import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Lo que se hace por Nearby estando juntos. */
enum class Modo { EMPAREJAR, SINCRONIZAR }

/** Por qué no salió. La pantalla lo convierte en un texto. */
enum class MotivoFallo {
    NO_ENCONTRADO, NEARBY, BLUETOOTH_APAGADO, UBICACION_APAGADA, SIN_PERMISO,
    NO_COINCIDE, CANCELADO_OTRO, NO_EMPAREJADO, VERSION, OCUPADO, CONEXION,
}

/** Estado de la sección de Ajustes mientras se empareja o sincroniza por Nearby. */
sealed interface EstadoNearby {
    data object Inactivo : EstadoNearby
    data class Buscando(val modo: Modo) : EstadoNearby
    data object Conectando : EstadoNearby
    data class Codigo(val codigo: String) : EstadoNearby
    data object EsperandoAlOtro : EstadoNearby
    data object Sincronizando : EstadoNearby
    data class Hecho(val modo: Modo, val enviados: Int, val recibidos: Int) : EstadoNearby
    /** [codigo]: el código de Nearby cuando no pudo empezar, para poder decir exactamente qué pasó. */
    data class Fallo(val motivo: MotivoFallo, val codigo: Int? = null) : EstadoNearby
}

/**
 * Emparejar y "Sincronizar ahora" por Nearby Connections. Vive con el proceso (no con la pantalla) para que girar el
 * móvil no corte nada. Nunca deja Nearby encendido fuera de una búsqueda: al terminar, fallar o cancelar se para.
 */
class ControladorNearby(private val app: AppConjunta) {

    private val _estado = MutableStateFlow<EstadoNearby>(EstadoNearby.Inactivo)
    val estado: StateFlow<EstadoNearby> = _estado

    private val cliente by lazy { Nearby.getConnectionsClient(app) }

    private var trabajo: Job? = null

    @Volatile
    private var decision: CompletableDeferred<Boolean>? = null

    @Volatile
    private var conexion: ConexionNearby? = null

    @Volatile
    private var cancelado = false

    val ocupado: Boolean get() = trabajo?.isActive == true

    /** Lo último que se empezó: emparejar o sincronizar. La pantalla enseña el progreso junto a su botón. */
    @Volatile
    var modo: Modo? = null
        private set

    fun empezar(modo: Modo) {
        if (ocupado) return
        cancelado = false
        this.modo = modo
        trabajo = app.ambito.launch { ejecutar(modo) }
    }

    /** La persona dice si el código de su pantalla coincide con el del otro móvil. */
    fun responder(coincide: Boolean) {
        decision?.complete(coincide)
    }

    fun cancelar() {
        cancelado = true
        decision?.complete(false)
        conexion?.terminar()
        trabajo?.cancel()
        _estado.value = EstadoNearby.Inactivo
    }

    /** Quita el aviso de "hecho" o del fallo. */
    fun aceptarAviso() {
        if (!ocupado) _estado.value = EstadoNearby.Inactivo
    }

    private suspend fun ejecutar(modo: Modo) {
        val sincronizador = app.sincronizador
        val servicio = if (modo == Modo.EMPAREJAR) ConexionNearby.SERVICIO_EMPAREJAR else ConexionNearby.SERVICIO_SINCRONIZAR
        val conectado = CompletableDeferred<ConexionEstablecida>()
        val nearby = ConexionNearby(cliente, servicio, conectado)
        conexion = nearby
        var dijoQueNo = false
        try {
            if (!bluetoothEncendido()) {
                _estado.value = EstadoNearby.Fallo(MotivoFallo.BLUETOOTH_APAGADO)
                return
            }
            _estado.value = EstadoNearby.Buscando(modo)
            try {
                withContext(Dispatchers.IO) { nearby.empezar() }
            } catch (e: ConexionNearby.NoEmpieza) {
                _estado.value = EstadoNearby.Fallo(motivoAlEmpezar(e.codigo), e.codigo)
                return
            } catch (e: java.io.IOException) {
                // Falta un permiso, el Bluetooth está apagado o (en Android 11) la ubicación.
                _estado.value = EstadoNearby.Fallo(motivoAlEmpezar((e as? FalloNearby)?.codigo))
                return
            }
            val c = withTimeoutOrNull(BUSQUEDA_MS) { conectado.await() }
            if (c == null) {
                _estado.value = EstadoNearby.Fallo(MotivoFallo.NO_ENCONTRADO)
                return
            }
            nearby.dejarDeBuscar()
            _estado.value = EstadoNearby.Conectando
            withContext(Dispatchers.IO) {
                if (modo == Modo.EMPAREJAR) {
                    sincronizador.emparejar(c.canal, c.rol) { codigo ->
                        val d = CompletableDeferred<Boolean>()
                        decision = d
                        _estado.value = EstadoNearby.Codigo(codigo.legible())
                        // Mientras una persona mira el código, el otro móvil puede tardar en confirmar.
                        c.canal.esperaMs = DECISION_MS
                        val coincide = runBlocking { withTimeoutOrNull(DECISION_MS) { d.await() } } ?: false
                        dijoQueNo = !coincide
                        if (coincide) _estado.value = EstadoNearby.EsperandoAlOtro
                        coincide
                    }
                    c.canal.esperaMs = ConexionNearby.ESPERA_MS
                    // Ya hay con quién hablar: quedan programadas las tareas automáticas del buzón y de la wifi.
                    ProgramacionSincronizacion.reprogramar(app)
                }
                // Justo después de emparejar, por el mismo canal: así llegan las claves de los bancos y de EODHD.
                _estado.value = EstadoNearby.Sincronizando
                val r = sincronizador.sincronizar(c.canal, c.rol, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE, esperaMs = OCUPADO_MS)
                _estado.value = EstadoNearby.Hecho(modo, r.enviados, r.recibidos)
                // El último mensaje lo envía el respondedor: no se corta hasta que el otro lo tenga y cierre.
                if (c.rol == Rol.RESPONDEDOR) c.canal.esperarCierre(CIERRE_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!cancelado) _estado.value = EstadoNearby.Fallo(motivo(e, dijoQueNo))
        } finally {
            decision = null
            conexion = null
            nearby.terminar()
        }
    }

    /** Si el Bluetooth del móvil está encendido. Sin poder saberlo (sin Bluetooth en el móvil), se intenta igual. */
    private fun bluetoothEncendido(): Boolean = try {
        (app.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)
            ?.adapter?.isEnabled ?: true
    } catch (e: SecurityException) {
        true
    }

    companion object {
        /**
         * Por qué Nearby no pudo empezar, según su código de estado (`ConnectionsStatusCodes`): un permiso que falta, la
         * ubicación apagada (algunos móviles la piden para buscar por Bluetooth), el Bluetooth apagado o algo distinto.
         */
        fun motivoAlEmpezar(codigo: Int?): MotivoFallo = when (codigo) {
            8025 -> MotivoFallo.UBICACION_APAGADA
            8007 -> MotivoFallo.BLUETOOTH_APAGADO
            8029, 8030, 8031, 8032, 8033, 8034, 8036, 8037, 8038, 8039 -> MotivoFallo.SIN_PERMISO
            else -> MotivoFallo.NEARBY
        }

        /** Cuánto se busca al otro móvil antes de rendirse. */
        const val BUSQUEDA_MS = 60_000L

        /** Cuánto se espera a que las personas comparen el código. */
        const val DECISION_MS = 120_000L

        /** Si la sincronización automática está en marcha, cuánto se espera a que termine. */
        const val OCUPADO_MS = 60_000L

        /** Cuánto espera el respondedor a que el otro cierre tras el último mensaje. */
        const val CIERRE_MS = 5_000L

        fun motivo(e: Throwable, dijoQueNo: Boolean): MotivoFallo = when (e) {
            is ErrorSincronizacion.Cancelado -> if (dijoQueNo) MotivoFallo.NO_COINCIDE else MotivoFallo.CANCELADO_OTRO
            is ErrorSincronizacion.OtroMovilDesconocido, is ErrorSincronizacion.AutenticacionFallida -> MotivoFallo.NO_EMPAREJADO
            is ErrorSincronizacion.VersionDistinta, is EsquemaDistinto -> MotivoFallo.VERSION
            is SincronizacionOcupada -> MotivoFallo.OCUPADO
            is java.io.IOException -> if (dijoQueNo) MotivoFallo.NO_COINCIDE else MotivoFallo.CONEXION
            else -> MotivoFallo.CONEXION
        }
    }
}

val AppConjunta.nearby: ControladorNearby
    get() = servicio("sincronizacion.nearby") { ControladorNearby(this) }
