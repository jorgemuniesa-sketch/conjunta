package es.carteraconjunta.app.sincronizacion

import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.android.gms.common.api.internal.ApiKey
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsOptions
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * Nearby Connections de mentira para las pruebas: varios móviles en el mismo «aire», con lo que pasa en los de verdad
 * (que uno vea al otro y no al revés, peticiones que fallan con el 8012 del Bluetooth, conexiones que tardan o se
 * quedan a medias, los dos pidiendo a la vez). Los avisos van por el hilo principal, como en Nearby; el tiempo lo
 * avanza [avanzar] con el reloj de Robolectric. Los payloads llegan al momento, desde el hilo que los envía.
 */
class AireNearby {
    private val principal = Handler(Looper.getMainLooper())
    private val moviles = mutableListOf<MovilNearby>()
    private val conexiones = mutableListOf<Conexion>()

    /** Si [quien] ve a [otro] al buscar. Por defecto todos ven a todos. */
    var ve: (quien: MovilNearby, otro: MovilNearby) -> Boolean = { _, _ -> true }

    /** Códigos con los que fallarán las próximas peticiones de conexión, por orden. */
    val fallosAlPedir = ArrayDeque<Int>()

    /** Si no es null, todas las peticiones fallan con este código. */
    var siempreFallaCon: Int? = null

    /** Lo que tarda Nearby en anunciar una conexión pedida. */
    var retrasoMs = 1_500L

    /** Cuántas conexiones aceptadas por los dos se quedarán sin resultado (como un móvil que se aparta a medias). */
    var resultadosPerdidos = 0

    /**
     * Si una petición hecha mientras el otro ya pidió la suya (los dos a la vez) se convierte en la misma conexión,
     * anunciada otra vez a los dos, en vez de fallar con «ya conectados».
     */
    var duplicarSimultaneas = false

    /** Peticiones de conexión que han llegado, bien o mal. */
    var peticiones = 0
        private set

    fun movil(id: String) = MovilNearby(this, id).also { moviles += it }

    /** Avanza [ms] el reloj del hilo principal, ejecutando lo que toque por el camino. */
    fun avanzar(ms: Long) {
        var quedan = ms
        while (quedan > 0) {
            val paso = minOf(quedan, 250L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(paso))
            quedan -= paso
        }
    }

    private fun despues(ms: Long = 0, accion: () -> Unit) {
        principal.postDelayed(accion, ms)
    }

    private fun porId(id: String) = moviles.firstOrNull { it.id == id }

    private fun entre(a: MovilNearby, b: MovilNearby) = conexiones.firstOrNull { (it.pide == a && it.recibe == b) || (it.pide == b && it.recibe == a) }

    private class Conexion(
        val pide: MovilNearby,
        val recibe: MovilNearby,
        val nombrePide: String,
        val cicloPide: ConnectionLifecycleCallback,
        val cicloRecibe: ConnectionLifecycleCallback,
    ) {
        val aceptados = HashMap<MovilNearby, PayloadCallback>()
        var hecha = false
        fun ciclo(m: MovilNearby) = if (m == pide) cicloPide else cicloRecibe
        fun otro(m: MovilNearby) = if (m == pide) recibe else pide
    }

    /** Un móvil en el aire: su cliente de Nearby. */
    class MovilNearby(private val aire: AireNearby, val id: String) : ConnectionsClient {
        internal var anuncio: Pair<String, Pair<String, ConnectionLifecycleCallback>>? = null
        internal var busqueda: Pair<String, EndpointDiscoveryCallback>? = null

        /** Si no es null, empezar a anunciarse falla con este código. */
        var fallarAlAnunciar: Int? = null

        /** Si no es null, empezar a buscar falla con este código. */
        var fallarAlBuscar: Int? = null

        /** Cuántas veces fallarán aún [fallarAlAnunciar] y [fallarAlBuscar]; después, todo va bien. */
        @Volatile
        var vecesQueFalla = Int.MAX_VALUE

        /** Cuántas veces se ha intentado empezar a anunciarse. */
        @Volatile
        var anuncios = 0
            private set

        private val nombre get() = anuncio?.first

        override fun startAdvertising(nombre: String, servicio: String, ciclo: ConnectionLifecycleCallback, opciones: AdvertisingOptions): Task<Void> {
            anuncios++
            if (anuncios <= vecesQueFalla) fallarAlAnunciar?.let { return fallo(it) }
            anuncio = nombre to (servicio to ciclo)
            for (m in aire.moviles) if (m != this) m.quizaVer(this)
            return Tasks.forResult(null)
        }

        override fun startAdvertising(nombre: ByteArray, servicio: String, ciclo: ConnectionLifecycleCallback, opciones: AdvertisingOptions): Task<Void> =
            startAdvertising(String(nombre), servicio, ciclo, opciones)

        override fun startDiscovery(servicio: String, descubrimiento: EndpointDiscoveryCallback, opciones: DiscoveryOptions): Task<Void> {
            if (anuncios <= vecesQueFalla) fallarAlBuscar?.let { return fallo(it) }
            busqueda = servicio to descubrimiento
            for (m in aire.moviles) if (m != this) quizaVer(m)
            return Tasks.forResult(null)
        }

        private fun quizaVer(otro: MovilNearby) {
            val (servicio, cb) = busqueda ?: return
            val (nombre, datos) = otro.anuncio ?: return
            if (datos.first != servicio || !aire.ve(this, otro)) return
            aire.despues { if (busqueda != null) cb.onEndpointFound(otro.id, DiscoveredEndpointInfo(servicio, nombre)) }
        }

        override fun stopAdvertising() {
            if (anuncio == null) return
            anuncio = null
            for (m in aire.moviles) {
                val cb = m.busqueda?.second ?: continue
                if (m != this) aire.despues { cb.onEndpointLost(id) }
            }
        }

        override fun stopDiscovery() {
            busqueda = null
        }

        override fun requestConnection(nombre: String, endpoint: String, ciclo: ConnectionLifecycleCallback, opciones: ConnectionOptions): Task<Void> {
            aire.peticiones++
            val otro = aire.porId(endpoint) ?: return fallo(ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN)
            val (_, datos) = otro.anuncio ?: return fallo(ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN)
            aire.siempreFallaCon?.let { return fallo(it) }
            aire.fallosAlPedir.removeFirstOrNull()?.let { return fallo(it) }
            val ya = aire.entre(this, otro)
            if (ya != null) {
                if (!aire.duplicarSimultaneas || ya.hecha) return fallo(ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT)
                // Nearby anuncia otra vez la misma conexión a los dos.
                aire.despues(aire.retrasoMs) { anunciar(ya) }
                return Tasks.forResult(null)
            }
            val c = Conexion(this, otro, nombre, ciclo, datos.second)
            aire.conexiones += c
            aire.despues(aire.retrasoMs) { if (c in aire.conexiones) anunciar(c) }
            return Tasks.forResult(null)
        }

        private fun anunciar(c: Conexion) {
            c.cicloPide.onConnectionInitiated(c.recibe.id, ConnectionInfo(c.recibe.nombre.orEmpty(), "1234", false))
            c.cicloRecibe.onConnectionInitiated(c.pide.id, ConnectionInfo(c.nombrePide, "1234", true))
        }

        override fun requestConnection(nombre: String, endpoint: String, ciclo: ConnectionLifecycleCallback): Task<Void> =
            requestConnection(nombre, endpoint, ciclo, ConnectionOptions.Builder().build())

        override fun requestConnection(nombre: ByteArray, endpoint: String, ciclo: ConnectionLifecycleCallback, opciones: ConnectionOptions): Task<Void> =
            requestConnection(String(nombre), endpoint, ciclo, opciones)

        override fun requestConnection(nombre: ByteArray, endpoint: String, ciclo: ConnectionLifecycleCallback): Task<Void> =
            requestConnection(String(nombre), endpoint, ciclo)

        override fun acceptConnection(endpoint: String, payloads: PayloadCallback): Task<Void> {
            val otro = aire.porId(endpoint) ?: return fallo(ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN)
            val c = aire.entre(this, otro) ?: return fallo(ConnectionsStatusCodes.STATUS_NOT_CONNECTED_TO_ENDPOINT)
            c.aceptados[this] = payloads
            if (c.aceptados.size == 2 && !c.hecha) {
                if (aire.resultadosPerdidos > 0) {
                    aire.resultadosPerdidos--
                } else {
                    c.hecha = true
                    aire.despues(300) {
                        c.cicloPide.onConnectionResult(c.recibe.id, ConnectionResolution(Status(ConnectionsStatusCodes.STATUS_OK)))
                        c.cicloRecibe.onConnectionResult(c.pide.id, ConnectionResolution(Status(ConnectionsStatusCodes.STATUS_OK)))
                    }
                }
            }
            return Tasks.forResult(null)
        }

        override fun rejectConnection(endpoint: String): Task<Void> {
            val otro = aire.porId(endpoint) ?: return fallo(ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN)
            val c = aire.entre(this, otro) ?: return Tasks.forResult(null)
            aire.conexiones -= c
            val rechazo = ConnectionResolution(Status(ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED))
            aire.despues {
                c.cicloPide.onConnectionResult(c.recibe.id, rechazo)
                c.cicloRecibe.onConnectionResult(c.pide.id, rechazo)
            }
            return Tasks.forResult(null)
        }

        override fun sendPayload(endpoint: String, payload: Payload): Task<Void> {
            val otro = aire.porId(endpoint) ?: return fallo(ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN)
            val c = aire.entre(this, otro)?.takeIf { it.hecha } ?: return fallo(ConnectionsStatusCodes.STATUS_NOT_CONNECTED_TO_ENDPOINT)
            c.aceptados[otro]?.onPayloadReceived(id, Payload.fromBytes(payload.asBytes()!!.copyOf()))
            return Tasks.forResult(null)
        }

        override fun sendPayload(endpoints: List<String>, payload: Payload): Task<Void> {
            endpoints.forEach { sendPayload(it, payload) }
            return Tasks.forResult(null)
        }

        override fun cancelPayload(id: Long): Task<Void> = Tasks.forResult(null)

        override fun disconnectFromEndpoint(endpoint: String) {
            val otro = aire.porId(endpoint) ?: return
            val c = aire.entre(this, otro) ?: return
            aire.conexiones -= c
            val cb = c.ciclo(otro)
            if (c.hecha) {
                aire.despues { cb.onDisconnected(id) }
            } else {
                aire.despues { cb.onConnectionResult(id, ConnectionResolution(Status(ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR))) }
            }
        }

        override fun stopAllEndpoints() {
            stopAdvertising()
            stopDiscovery()
            aire.conexiones.filter { it.pide == this || it.recibe == this }.forEach { disconnectFromEndpoint(it.otro(this).id) }
        }

        override fun getApiKey(): ApiKey<ConnectionsOptions> = throw UnsupportedOperationException()

        private fun fallo(codigo: Int): Task<Void> = Tasks.forException(ApiException(Status(codigo)))
    }
}
