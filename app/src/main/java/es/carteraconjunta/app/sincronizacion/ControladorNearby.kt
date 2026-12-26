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
import es.carteraconjunta.core.sincronizacion.Limites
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

/** Lo que se hace con los dos móviles delante. */
enum class Modo { EMPAREJAR, SINCRONIZAR }

/** Por qué no salió. La pantalla lo convierte en un texto y, si hay un ajuste que lo arregla, en un botón. */
enum class MotivoFallo {
    /** No se vio al otro móvil en todo el rato. */
    NO_ENCONTRADO,

    /** Se vio al otro móvil, pero la conexión por Bluetooth no llegó a hacerse. */
    NO_CONECTA,

    /** Nearby no pudo empezar y no dijo por qué. */
    NEARBY,

    /** Los servicios de Google han fallado por dentro (8), también al repetirlo: no es un permiso ni un ajuste. */
    FALLO_GOOGLE,

    /** Emparejar por la wifi sin estar en ninguna (o con una VPN puesta). */
    SIN_WIFI,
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

    /** Lo que llega del otro móvil viene con horas de más de un día en el futuro: la hora de uno de los dos está mal. */
    RELOJ,
}

/** Estado de la sección de Ajustes mientras se empareja o sincroniza por Nearby. */
sealed interface EstadoNearby {
    data object Inactivo : EstadoNearby
    /** [ubicacionApagada]: en algunos móviles sin ella no se encuentra al otro, así que la pantalla lo avisa. */
    data class Buscando(val modo: Modo, val ubicacionApagada: Boolean = false, val via: Via = Via.NEARBY) : EstadoNearby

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
    data class Fallo(
        val motivo: MotivoFallo,
        val codigo: Int? = null,
        val ubicacionApagada: Boolean = false,
        val via: Via = Via.NEARBY,
    ) : EstadoNearby
}

/**
 * Emparejar y "Sincronizar ahora" por Nearby Connections, y emparejar por la wifi de casa ([ConexionPorWifi]). Vive con el proceso (no con la pantalla) para que girar el
 * móvil no corte nada. Nunca deja Nearby encendido fuera de una búsqueda: al terminar, fallar o cancelar se para.
 *
 * Antes de buscar mira que el Bluetooth esté encendido; luego busca al otro móvil durante [busquedaMs], así que da
 * igual cuál de los dos toque antes el botón mientras no pase ese rato. Si no sale, dice por qué con un [MotivoFallo]
 * y el código de Nearby.
 */
class ControladorNearby internal constructor(
    private val app: AppConjunta,
    private val crearCliente: () -> ConnectionsClient = { Nearby.getConnectionsClient(app) },
    private val busquedaMs: Long = BUSQUEDA_MS,
    private val reintentoEmpezarMs: Long = ConexionNearby.REINTENTO_EMPEZAR_MS,
    private val crearRed: () -> RedDeCasa? = { RedDeCasaNsd.actual(app) },
) {

    private val _estado = MutableStateFlow<EstadoNearby>(EstadoNearby.Inactivo)
    val estado: StateFlow<EstadoNearby> = _estado

    private val cliente by lazy { crearCliente() }

    private var trabajo: Job? = null

    @Volatile
    private var decision: CompletableDeferred<Boolean>? = null

    @Volatile
    private var conexion: BusquedaDeMovil? = null

    @Volatile
    private var cancelado = false

    /** Lo que guarda [estado], [intento] y [cancelado] de cambiar a la vez desde la pantalla y desde la búsqueda. */
    private val cerrojo = Any()

    /** Cuántas búsquedas se han empezado: una que ya no es la última no puede cambiar lo que se ve. */
    private var intento = 0

    val ocupado: Boolean get() = trabajo?.isActive == true && !cancelado

    /** Lo último que se empezó: emparejar o sincronizar. La pantalla enseña el progreso junto a su botón. */
    @Volatile
    var modo: Modo? = null
        private set

    /**
     * Empieza a buscar el otro móvil para [modo]. Si hay una búsqueda en marcha no hace nada; si se acaba de cancelar
     * una, esta espera a que la anterior termine de cerrar Nearby y empieza después, sin que la persona note nada.
     *
     * [via] es por dónde se busca: por Bluetooth o, para emparejar cuando Nearby no va, por la wifi de casa. Lo eligen
     * las personas, el mismo botón en los dos móviles: buscar por los dos sitios a la vez podría acabar con cada móvil
     * conectado por uno.
     */
    fun empezar(modo: Modo, via: Via = Via.NEARBY) {
        synchronized(cerrojo) {
            if (ocupado) return
            cancelado = false
            val este = ++intento
            this.modo = modo
            // Ya buscando desde el primer momento: la pantalla no parpadea entre el botón y el progreso.
            _estado.value = EstadoNearby.Buscando(modo, via = via)
            val anterior = trabajo
            trabajo = app.ambito.launch {
                anterior?.join()
                ejecutar(modo, via, este)
            }
        }
    }

    /** La persona dice si el código de su pantalla coincide con el del otro móvil. */
    fun responder(coincide: Boolean) {
        decision?.complete(coincide)
    }

    fun cancelar() {
        synchronized(cerrojo) {
            cancelado = true
            _estado.value = EstadoNearby.Inactivo
        }
        decision?.complete(false)
        conexion?.terminar()
        trabajo?.cancel()
    }

    /** Quita el aviso de "hecho" o del fallo. */
    fun aceptarAviso() {
        synchronized(cerrojo) {
            if (_estado.value is EstadoNearby.Hecho || _estado.value is EstadoNearby.Fallo) _estado.value = EstadoNearby.Inactivo
        }
    }

    /**
     * Lo que ve la pantalla, si [este] sigue siendo la búsqueda en curso y no se ha cancelado: una búsqueda cancelada
     * que aún está cerrando no puede volver a poner «Buscando» encima de lo que la persona ya ha decidido.
     */
    private fun poner(este: Int, estado: EstadoNearby, soloSi: (EstadoNearby) -> Boolean = { true }) {
        synchronized(cerrojo) {
            if (este == intento && !cancelado && soloSi(_estado.value)) _estado.value = estado
        }
    }

    private suspend fun ejecutar(modo: Modo, via: Via, este: Int) {
        val sincronizador = app.sincronizador
        val porWifi = via == Via.WIFI
        val conectado = CompletableDeferred<ConexionEstablecida>()
        // Visto el otro móvil: lo que queda es conectar, y la pantalla lo dice.
        val alVerAlOtro = { poner(este, EstadoNearby.Conectando) { it is EstadoNearby.Buscando } }
        val nearby: BusquedaDeMovil = if (porWifi) {
            val red = crearRed() ?: return poner(este, EstadoNearby.Fallo(MotivoFallo.SIN_WIFI, via = via))
            ConexionPorWifi(red, app.packageName, conectado, alVerAlOtro = alVerAlOtro)
        } else {
            // El de este paquete: la versión de pruebas no ve a la de verdad (ver ConexionNearby.servicio).
            val servicio = ConexionNearby.servicio(app.packageName, emparejar = modo == Modo.EMPAREJAR)
            ConexionNearby(cliente, servicio, conectado, reintentoEmpezarMs = reintentoEmpezarMs, alVerAlOtro = alVerAlOtro)
        }
        conexion = nearby
        var dijoQueNo = false
        try {
            if (!porWifi && !bluetoothEncendido()) {
                poner(este, EstadoNearby.Fallo(MotivoFallo.BLUETOOTH_APAGADO))
                return
            }
            if (!porWifi) poner(este, EstadoNearby.Buscando(modo, ubicacionApagada = !ubicacionEncendida()))
            try {
                withContext(Dispatchers.IO) { nearby.empezar() }
            } catch (e: ConexionNearby.NoEmpieza) {
                poner(este, EstadoNearby.Fallo(motivoAlEmpezar(e.codigo), e.codigo))
                return
            } catch (e: java.io.IOException) {
                val codigo = (e as? FalloNearby)?.codigo
                // Por la wifi solo puede fallar abrir el puerto: el móvil acaba de salir de la red.
                poner(este, EstadoNearby.Fallo(if (porWifi) MotivoFallo.SIN_WIFI else motivoAlEmpezar(codigo), codigo, via = via))
                return
            }
            val c = withTimeoutOrNull(busquedaMs) { conectado.await() }
            if (c == null) {
                poner(
                    este,
                    EstadoNearby.Fallo(
                        if (nearby.seVioAlOtro) MotivoFallo.NO_CONECTA else MotivoFallo.NO_ENCONTRADO,
                        nearby.ultimoCodigo,
                        ubicacionApagada = !porWifi && !ubicacionEncendida(),
                        via = via,
                    ),
                )
                return
            }
            nearby.dejarDeBuscar()
            poner(este, EstadoNearby.Conectando)
            withContext(Dispatchers.IO) {
                if (modo == Modo.EMPAREJAR) {
                    sincronizador.emparejar(c.canal, c.rol) { codigo ->
                        val d = CompletableDeferred<Boolean>()
                        decision = d
                        poner(este, EstadoNearby.Codigo(codigo.legible()))
                        // Mientras una persona mira el código, el otro móvil puede tardar en confirmar.
                        c.canal.esperaMs = DECISION_MS
                        val coincide = runBlocking { withTimeoutOrNull(DECISION_MS) { d.await() } } ?: false
                        dijoQueNo = !coincide
                        if (coincide) poner(este, EstadoNearby.EsperandoAlOtro)
                        coincide
                    }
                    // Si este móvil está recién estrenado, lo que manda es lo del otro.
                    MovilNuevo.ceder(app)
                    // Ya hay con quién hablar: queda programada la tarea automática de la wifi.
                    ProgramacionSincronizacion.reprogramar(app)
                }
                // Justo después de emparejar, por el mismo canal: así llegan las claves de los bancos y de EODHD.
                poner(este, EstadoNearby.Sincronizando)
                // La primera vez viaja todo y el otro móvil puede tardar en guardarlo antes de contestar; si la
                // conexión se corta, Nearby lo dice al momento y no hace falta esperar tanto.
                c.canal.esperaMs = ESPERA_SINCRONIZAR_MS
                val maximo = if (porWifi) Limites.MAXIMO_MENSAJE else ConexionNearby.MAXIMO_MENSAJE
                val r = sincronizador.sincronizar(c.canal, c.rol, via, maximo, esperaMs = OCUPADO_MS)
                poner(este, EstadoNearby.Hecho(modo, r.enviados, r.recibidos))
                // El último mensaje lo envía el respondedor: no se corta hasta que el otro lo tenga y cierre.
                if (c.rol == Rol.RESPONDEDOR) c.canal.esperarCierre(CIERRE_MS)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            poner(este, EstadoNearby.Fallo(motivo(e, dijoQueNo), via = via))
        } finally {
            decision = null
            if (conexion === nearby) conexion = null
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
            CommonStatusCodes.INTERNAL_ERROR -> MotivoFallo.FALLO_GOOGLE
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
            is RelojAdelantado -> MotivoFallo.RELOJ
            is SincronizacionOcupada -> MotivoFallo.OCUPADO
            is java.io.IOException -> if (dijoQueNo) MotivoFallo.NO_COINCIDE else MotivoFallo.CONEXION
            else -> MotivoFallo.CONEXION
        }
    }
}

val AppConjunta.nearby: ControladorNearby
    get() = servicio("sincronizacion.nearby") { ControladorNearby(this) }
