package es.carteraconjunta.app.sincronizacion

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.ConnectionsClient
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Lo que se hace por Nearby estando juntos. */
enum class Modo { EMPAREJAR, SINCRONIZAR }

/** Por qué no salió. La pantalla lo convierte en un texto y, si hay un ajuste que lo arregla, en un botón. */
enum class MotivoFallo {
    /** No se vio al otro móvil en todo el rato. */
    NO_ENCONTRADO,

    /** Se vio al otro móvil, pero la conexión por Bluetooth no llegó a hacerse. */
    NO_CONECTA,

    /** Nearby no pudo empezar y no dijo por qué. */
    NEARBY,
    BLUETOOTH_APAGADO,

    /** El Bluetooth está encendido pero Nearby dice que no responde (8007). */
    BLUETOOTH_ERROR,
    UBICACION_APAGADA,
    SIN_PERMISO,

    /** Los servicios de Google Play faltan, están desactivados o piden actualizarse. */
    GOOGLE_PLAY,

    /** Otra app está usando la conexión con móviles cercanos (8050). */
    OTRA_APP,
    NO_COINCIDE, CANCELADO_OTRO, NO_EMPAREJADO, VERSION, OCUPADO, CONEXION,
}

/** Estado de la sección de Ajustes mientras se empareja o sincroniza por Nearby. */
sealed interface EstadoNearby {
    data object Inactivo : EstadoNearby
    /** [ubicacionApagada]: en algunos móviles sin ella no se encuentra al otro, así que la pantalla lo avisa. */
    data class Buscando(val modo: Modo, val ubicacionApagada: Boolean = false) : EstadoNearby

    /** Ya se ve al otro móvil o ya hay conexión, y se está abriendo la sesión cifrada. */
    data object Conectando : EstadoNearby
    data class Codigo(val codigo: String) : EstadoNearby
    data object EsperandoAlOtro : EstadoNearby
    data object Sincronizando : EstadoNearby
    data class Hecho(val modo: Modo, val enviados: Int, val recibidos: Int) : EstadoNearby

    /**
     * [codigo]: el código de Nearby (`ConnectionsStatusCodes`) cuando lo hay, para poder decir exactamente qué pasó.
     * [ubicacionApagada]: si la ubicación de este móvil estaba apagada al fallar; en algunos móviles sin ella no se
     * encuentra al otro, así que la pantalla lo sugiere.
     */
    data class Fallo(val motivo: MotivoFallo, val codigo: Int? = null, val ubicacionApagada: Boolean = false) : EstadoNearby
}

/**
 * Emparejar y "Sincronizar ahora" por Nearby Connections. Vive con el proceso (no con la pantalla) para que girar el
 * móvil no corte nada. Nunca deja Nearby encendido fuera de una búsqueda: al terminar, fallar o cancelar se para.
 *
 * Antes de buscar mira que el Bluetooth esté encendido; luego busca al otro móvil durante [busquedaMs], así que da
 * igual cuál de los dos toque antes el botón mientras no pase ese rato. Si no sale, dice por qué con un [MotivoFallo]
 * y el código de Nearby.
 */
class ControladorNearby(
    private val app: AppConjunta,
    private val crearCliente: () -> ConnectionsClient = { Nearby.getConnectionsClient(app) },
    private val busquedaMs: Long = BUSQUEDA_MS,
) {

    private val _estado = MutableStateFlow<EstadoNearby>(EstadoNearby.Inactivo)
    val estado: StateFlow<EstadoNearby> = _estado

    private val cliente by lazy { crearCliente() }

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
        // Ya buscando desde el primer momento: la pantalla no parpadea entre el botón y el progreso.
        _estado.value = EstadoNearby.Buscando(modo)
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
        val nearby = ConexionNearby(cliente, servicio, conectado) {
            // Visto el otro móvil: lo que queda es conectar, y la pantalla lo dice.
            _estado.update { if (it is EstadoNearby.Buscando) EstadoNearby.Conectando else it }
        }
        conexion = nearby
        var dijoQueNo = false
        try {
            if (!bluetoothEncendido()) {
                _estado.value = EstadoNearby.Fallo(MotivoFallo.BLUETOOTH_APAGADO)
                return
            }
            _estado.value = EstadoNearby.Buscando(modo, ubicacionApagada = !ubicacionEncendida())
            try {
                withContext(Dispatchers.IO) { nearby.empezar() }
            } catch (e: ConexionNearby.NoEmpieza) {
                _estado.value = EstadoNearby.Fallo(motivoAlEmpezar(e.codigo), e.codigo)
                return
            } catch (e: java.io.IOException) {
                _estado.value = EstadoNearby.Fallo(motivoAlEmpezar((e as? FalloNearby)?.codigo), (e as? FalloNearby)?.codigo)
                return
            }
            val c = withTimeoutOrNull(busquedaMs) { conectado.await() }
            if (c == null) {
                _estado.value = EstadoNearby.Fallo(
                    if (nearby.seVioAlOtro) MotivoFallo.NO_CONECTA else MotivoFallo.NO_ENCONTRADO,
                    nearby.ultimoCodigo,
                    ubicacionApagada = !ubicacionEncendida(),
                )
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
                    // Ya hay con quién hablar: quedan programadas las tareas automáticas del buzón y de la wifi.
                    ProgramacionSincronizacion.reprogramar(app)
                }
                // Justo después de emparejar, por el mismo canal: así llegan las claves de los bancos y de EODHD.
                _estado.value = EstadoNearby.Sincronizando
                // La primera vez viaja todo y el otro móvil puede tardar en guardarlo antes de contestar; si la
                // conexión se corta, Nearby lo dice al momento y no hace falta esperar tanto.
                c.canal.esperaMs = ESPERA_SINCRONIZAR_MS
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
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled ?: true
    } catch (e: SecurityException) {
        true
    }

    /** Si la ubicación del móvil está encendida. Sin poder saberlo, se da por encendida (no se sugiere nada). */
    private fun ubicacionEncendida(): Boolean = try {
        (app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.let(LocationManagerCompat::isLocationEnabled) ?: true
    } catch (e: RuntimeException) {
        true
    }

    companion object {
        /**
         * Por qué Nearby no pudo empezar, según su código de estado (`ConnectionsStatusCodes` y, para los servicios de
         * Google Play, `CommonStatusCodes`): un permiso que falta, la ubicación apagada (algunos móviles la piden para
         * buscar por Bluetooth), el Bluetooth que no responde, otra app usándolo o algo distinto.
         */
        fun motivoAlEmpezar(codigo: Int?): MotivoFallo = when (codigo) {
            ConnectionsStatusCodes.MISSING_SETTING_LOCATION_MUST_BE_ON -> MotivoFallo.UBICACION_APAGADA
            ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR -> MotivoFallo.BLUETOOTH_ERROR
            ConnectionsStatusCodes.MISSING_PERMISSION_NEARBY_WIFI_DEVICES,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_ADMIN,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_WIFI_STATE,
            ConnectionsStatusCodes.MISSING_PERMISSION_CHANGE_WIFI_STATE,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_FINE_LOCATION,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_SCAN,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_ADVERTISE,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_CONNECT,
            -> MotivoFallo.SIN_PERMISO
            ConnectionsStatusCodes.API_CONNECTION_FAILED_ALREADY_IN_USE -> MotivoFallo.OTRA_APP
            SERVICIOS_FALTAN,
            CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED,
            CommonStatusCodes.SERVICE_DISABLED,
            SERVICIOS_NO_VALIDOS,
            CommonStatusCodes.API_NOT_CONNECTED,
            SERVICIOS_ACTUALIZANDOSE,
            -> MotivoFallo.GOOGLE_PLAY
            else -> MotivoFallo.NEARBY
        }

        // Los de `ConnectionResult` que también llegan como estado de una tarea cuando faltan los servicios de Google.
        private const val SERVICIOS_FALTAN = 1
        private const val SERVICIOS_NO_VALIDOS = 9
        private const val SERVICIOS_ACTUALIZANDOSE = 18

        /** Cuánto se busca al otro móvil antes de rendirse: da tiempo a que el otro toque el botón un rato después. */
        const val BUSQUEDA_MS = 90_000L

        /** Cuánto se espera a que las personas comparen el código. */
        const val DECISION_MS = 120_000L

        /** Lo más que se espera cada mensaje de la sincronización (si la conexión se corta, se sabe antes). */
        const val ESPERA_SINCRONIZAR_MS = 120_000L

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
