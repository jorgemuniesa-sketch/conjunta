package es.carteraconjunta.app.sincronizacion

import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import es.carteraconjunta.core.sincronizacion.Limites
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import java.io.IOException
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** Un móvil encontrado y conectado por Nearby, con su canal y el papel de este móvil. */
class ConexionEstablecida(val canal: CanalEnCola, val rol: Rol)

/**
 * Nearby no ha podido hacer algo. [codigo] es su código de estado (`ConnectionsStatusCodes`), si lo dio: con él la
 * pantalla dice qué falta (el Bluetooth, la ubicación en Android 11, un permiso).
 */
internal class FalloNearby(val codigo: Int?) : IOException("Nearby no ha podido completar la operación")

/**
 * Una búsqueda por Nearby Connections: este móvil se anuncia y busca a la vez (estrategia P2P_POINT_TO_POINT) con un
 * nombre aleatorio que no dice nada de la persona ni del móvil. Los dos móviles se hablan directamente: se encuentran
 * por Bluetooth y, si pueden, pasan a una wifi directa entre ellos para ir más rápido. No hace falta estar en ninguna
 * red ni tener datos. Cuando los dos se ven, pide la conexión el de nombre
 * menor (si en unos segundos no llega, la pide también el otro), y el que la pide es el iniciador del protocolo.
 * Nearby no autentica nada aquí: el código de 6 cifras y la clave de emparejamiento lo hacen encima.
 *
 * Los mensajes van como payloads de bytes, de [MAXIMO_BYTES] como mucho cada uno. Las llamadas que esperan
 * (empezar, enviar) bloquean: se hacen desde un hilo de fondo.
 */
internal class ConexionNearby(
    private val cliente: ConnectionsClient,
    private val servicio: String,
    private val conectado: CompletableDeferred<ConexionEstablecida>,
) {
    private val nombre = nombreAleatorio()
    private val principal = Handler(Looper.getMainLooper())

    @Volatile
    private var endpoint: String? = null

    @Volatile
    private var canal: CanalEnCola? = null

    @Volatile
    private var rol: Rol? = null

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, payload: Payload) {
            if (id != endpoint || payload.type != Payload.Type.BYTES) return
            payload.asBytes()?.let { canal?.entregar(it) }
        }

        override fun onPayloadTransferUpdate(id: String, update: PayloadTransferUpdate) = Unit
    }

    private val ciclo = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            synchronized(this@ConexionNearby) {
                if (endpoint != null) {
                    cliente.rejectConnection(id)
                    return
                }
                endpoint = id
                rol = if (info.isIncomingConnection) Rol.RESPONDEDOR else Rol.INICIADOR
                canal = CanalEnCola({ enviar(id, it) }, MAXIMO_BYTES, ESPERA_MS)
            }
            cliente.acceptConnection(id, payloads)
        }

        override fun onConnectionResult(id: String, resolucion: ConnectionResolution) {
            if (id != endpoint) return
            val c = canal
            val r = rol
            if (resolucion.status.isSuccess && c != null && r != null) {
                conectado.complete(ConexionEstablecida(c, r))
            } else {
                // El otro lado rechazó o falló: se sigue buscando.
                synchronized(this@ConexionNearby) {
                    endpoint = null
                    canal = null
                    rol = null
                }
            }
        }

        override fun onDisconnected(id: String) {
            if (id == endpoint) canal?.cerrar()
        }
    }

    private val descubrimiento = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != servicio || endpoint != null) return
            // Lo pide el de nombre menor; el otro espera un poco por si el primero no lo ha visto.
            val espera = if (nombre < info.endpointName) 0L else REINTENTO_MS
            principal.postDelayed({
                if (endpoint == null && !conectado.isCompleted) {
                    cliente.requestConnection(nombre, id, ciclo).addOnFailureListener { /* lo pedirá el otro o se reintenta */ }
                }
            }, espera)
        }

        override fun onEndpointLost(id: String) = Unit
    }

    /** Empieza a anunciarse y a buscar. Lanza una excepción si Nearby no puede (permisos, Bluetooth o wifi apagados). */
    fun empezar() {
        esperar(cliente.startAdvertising(nombre, servicio, ciclo, AdvertisingOptions.Builder().setStrategy(ESTRATEGIA).build()))
        esperar(cliente.startDiscovery(servicio, descubrimiento, DiscoveryOptions.Builder().setStrategy(ESTRATEGIA).build()))
    }

    /** Ya conectados: deja de anunciarse y de buscar para no aceptar a nadie más. */
    fun dejarDeBuscar() {
        cliente.stopAdvertising()
        cliente.stopDiscovery()
    }

    fun terminar() {
        principal.removeCallbacksAndMessages(null)
        dejarDeBuscar()
        canal?.cerrar()
        cliente.stopAllEndpoints()
    }

    private fun enviar(id: String, datos: ByteArray) = esperar(cliente.sendPayload(id, Payload.fromBytes(datos)))

    private fun <T> esperar(tarea: Task<T>): T = try {
        Tasks.await(tarea, ESPERA_MS, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
        // Sin la causa: no hace falta y así no arrastra nada del transporte. De Nearby solo queda su código de estado.
        throw FalloNearby(((e as? ExecutionException)?.cause as? ApiException)?.statusCode)
    }

    companion object {
        /** Lo más que admite Nearby en un payload de bytes (`ConnectionsClient.MAX_BYTES_DATA_SIZE`, 32 KiB). */
        const val MAXIMO_BYTES = 32 * 1024

        /** Mensaje máximo de la sincronización por Nearby: que la trama cifrada quepa en un payload. */
        const val MAXIMO_MENSAJE = MAXIMO_BYTES - Limites.SOBRECARGA_CIFRADO

        const val SERVICIO_EMPAREJAR = "es.carteraconjunta.app.emparejar"
        const val SERVICIO_SINCRONIZAR = "es.carteraconjunta.app.sincronizar"

        /** Espera por defecto de cada mensaje y de cada operación de Nearby. */
        const val ESPERA_MS = 30_000L
        private const val REINTENTO_MS = 4_000L
        private val ESTRATEGIA = Strategy.P2P_POINT_TO_POINT

        private fun nombreAleatorio(): String {
            val bytes = ByteArray(6).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
        }
    }
}
