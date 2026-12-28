package es.carteraconjunta.app.sincronizacion

import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionOptions
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionType
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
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
import java.util.concurrent.TimeUnit

/** Un móvil encontrado y conectado, por Nearby o por la wifi, con su canal y el papel de este móvil. */
class ConexionEstablecida(val canal: CanalDeMovil, val rol: Rol)

/** Una búsqueda del otro móvil estando los dos con la app abierta: por Bluetooth o por la wifi de casa. */
internal interface BusquedaDeMovil {
    /** Si se ha llegado a ver algún móvil con la app (aunque luego no se pudiera conectar). */
    val seVioAlOtro: Boolean

    /** El último código de Nearby de algo que falló; null si no ha fallado nada o no lo dio. */
    val ultimoCodigo: Int?

    /** Empieza a buscar. Bloquea: desde un hilo de fondo. */
    fun empezar()

    /** Ya conectados: deja de anunciarse y de buscar para no aceptar a nadie más. */
    fun dejarDeBuscar()

    /** Corta y cierra todo lo que quede. */
    fun terminar()
}

/**
 * Nearby no ha podido hacer algo. [codigo] es su código de estado (`ConnectionsStatusCodes`), si lo dio: con él la
 * pantalla dice qué falta (el Bluetooth, la ubicación, un permiso).
 */
internal class FalloNearby(val codigo: Int?) : IOException("Nearby no ha podido completar la operación")

/**
 * Una búsqueda por Nearby Connections: este móvil se anuncia y busca a la vez (estrategia P2P_POINT_TO_POINT) con un
 * nombre aleatorio que no dice nada de la persona ni del móvil. Los dos móviles se hablan directamente, por Bluetooth:
 * no hace falta estar en ninguna wifi ni tener datos.
 *
 * Cómo se conectan, pensado para móviles de verdad, donde el Bluetooth falla a menudo al primer intento:
 *
 * - Cuando los dos se ven, pide la conexión el de nombre menor; el otro espera [ESPERA_SEGUNDO_MS] por si el primero no
 *   lo ha visto (pasa: a veces solo uno de los dos ve al otro) y entonces la pide él.
 * - Una petición que falla (el típico 8012 del Bluetooth) o una conexión que no se completa se reintentan solas, con
 *   esperas que crecen un poco y un pequeño azar para que los dos móviles no choquen, mientras el otro siga a la vista.
 *   Quien manda en cuánto se busca es [ControladorNearby].
 * - Una conexión que se queda a medias más de [ESPERA_RESULTADO_MS] se corta y se vuelve a pedir.
 * - El papel en el protocolo (iniciador o respondedor) sale de los nombres, no de quién pidió la conexión: si los dos
 *   la piden a la vez, los dos siguen de acuerdo en quién es quién.
 *
 * Nearby no autentica nada aquí: el código de 6 cifras y la clave de emparejamiento lo hacen encima. Los mensajes van
 * como payloads de bytes, de [MAXIMO_BYTES] como mucho cada uno. Las llamadas que esperan (empezar, enviar) bloquean:
 * se hacen desde un hilo de fondo. Los avisos de Nearby y los reintentos van por el hilo principal.
 */
internal class ConexionNearby(
    private val cliente: ConnectionsClient,
    private val servicio: String,
    private val conectado: CompletableDeferred<ConexionEstablecida>,
    private val nombre: String = nombreAleatorio(),
    private val reintentoEmpezarMs: Long = REINTENTO_EMPEZAR_MS,
    private val alVerAlOtro: () -> Unit = {},
) : BusquedaDeMovil {
    private val principal = Handler(Looper.getMainLooper())
    private val azar = SecureRandom()

    /** Marca de los avisos programados de esta búsqueda en el hilo principal, para poder quitarlos todos. */
    private val turno = Any()

    /** Los móviles a la vista (identificador de Nearby → su nombre). */
    private val vistos = LinkedHashMap<String, String>()

    /** Reintentos ya hechos con cada móvil, para alargar la espera del siguiente. */
    private val intentos = HashMap<String, Int>()

    /** A quién se ha pedido la conexión y aún no ha contestado Nearby. */
    private var pidiendoA: String? = null

    /** El móvil con el que hay una conexión en marcha (desde que Nearby la anuncia) o hecha. */
    @Volatile
    private var endpoint: String? = null

    @Volatile
    private var canal: CanalEnCola? = null

    @Volatile
    private var rol: Rol? = null

    @Volatile
    private var terminada = false

    /** Si en esta búsqueda se ha llegado a ver algún móvil con la app (aunque luego no se pudiera conectar). */
    @Volatile
    override var seVioAlOtro = false
        private set

    /** El último código de Nearby al empezar, o al pedir o completar una conexión que falló; null si no ha fallado nada. */
    @Volatile
    override var ultimoCodigo: Int? = null
        private set

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) {
                // La app solo se pasa mensajes: un archivo no es suyo, y Nearby lo iría guardando en el móvil.
                cliente.cancelPayload(payload.id)
                return
            }
            if (id == endpoint) payload.asBytes()?.let { canal?.entregar(it) }
        }

        override fun onPayloadTransferUpdate(id: String, update: PayloadTransferUpdate) = Unit
    }

    private val ciclo = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            val aceptar = synchronized(this@ConexionNearby) {
                when {
                    // La misma conexión anunciada otra vez (los dos la pidieron a la vez): ya está aceptada, y
                    // rechazarla cortaría la buena, que tiene el mismo identificador.
                    endpoint == id -> return
                    terminada || conectado.isCompleted -> false
                    endpoint != null -> false
                    else -> {
                        endpoint = id
                        rol = rolFrente(info.endpointName, info.isIncomingConnection)
                        canal = CanalEnCola({ enviar(id, it) }, MAXIMO_BYTES, ESPERA_MS)
                        true
                    }
                }
            }
            if (!aceptar) {
                cliente.rejectConnection(id)
                return
            }
            visto()
            principal.removeCallbacksAndMessages(turno)
            cliente.acceptConnection(id, payloads).addOnFailureListener { e -> fallo(id, codigoDe(e)) }
            // Si la conexión no termina de hacerse (el otro móvil se apartó a medias), se corta y se vuelve a pedir.
            principal.postAtTime({ fallo(id, null, cortar = true) }, turno, ahora() + ESPERA_RESULTADO_MS)
        }

        override fun onConnectionResult(id: String, resolucion: ConnectionResolution) {
            if (id != endpoint) return
            val c = canal
            val r = rol
            if (resolucion.status.isSuccess && c != null && r != null) {
                principal.removeCallbacksAndMessages(turno)
                conectado.complete(ConexionEstablecida(c, r))
            } else {
                // El otro lado rechazó o falló: se vuelve a pedir mientras siga a la vista.
                fallo(id, resolucion.status.statusCode)
            }
        }

        override fun onDisconnected(id: String) {
            if (id != endpoint) return
            if (conectado.isCompleted) canal?.cerrar() else fallo(id, null)
        }
    }

    private val descubrimiento = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != servicio || info.endpointName == nombre) return
            synchronized(this@ConexionNearby) { vistos[id] = info.endpointName }
            visto()
            // Lo pide el de nombre menor; el otro espera un poco por si el primero no lo ha visto.
            programar(id, if (nombre < info.endpointName) 0L else ESPERA_SEGUNDO_MS)
        }

        override fun onEndpointLost(id: String) {
            synchronized(this@ConexionNearby) { vistos.remove(id) }
        }
    }

    /**
     * Empieza a anunciarse y a buscar. Lanza [NoEmpieza] con el código de Nearby si no puede (un permiso que falta, el
     * Bluetooth apagado o que no responde, la ubicación apagada en los móviles que la piden).
     *
     * La conexión es «no disruptiva»: Nearby no cambia la wifi del móvil para ir más rápido, así que nadie se queda sin
     * su wifi mientras se sincroniza; lo que se pasa cabe de sobra por Bluetooth.
     *
     * Un fallo de los que suelen irse solos al repetir (el 8 de los servicios de Google y otros [PASAJEROS]) se
     * reintenta. Si al final solo sale una de las dos cosas, se sigue con ella: basta con que un móvil se anuncie y el
     * otro busque.
     */
    override fun empezar() {
        for (intento in 1..INTENTOS_EMPEZAR) {
            val alAnunciar = anunciarse()
            val alBuscar = if (alAnunciar.pasajero) buscar() else alAnunciar
            val fallo = listOf(alAnunciar, alBuscar).firstOrNull { !it.bien } ?: return
            if (!alAnunciar.pasajero || !alBuscar.pasajero) throw NoEmpieza(listOf(alAnunciar, alBuscar).first { !it.pasajero }.codigo)
            if (intento == INTENTOS_EMPEZAR) {
                if (!alAnunciar.bien && !alBuscar.bien) throw NoEmpieza(fallo.codigo)
                if (ultimoCodigo == null) ultimoCodigo = fallo.codigo
                return
            }
            // Si ya se ha dado con el otro móvil solo con lo que sí ha empezado, no se toca nada.
            dormir(reintentoEmpezarMs * intento)
            if (seVioAlOtro) return
            if (terminada) throw NoEmpieza(fallo.codigo)
        }
    }

    /** Espera [ms], o menos si mientras tanto se cancela o aparece el otro móvil. */
    private fun dormir(ms: Long) {
        val hasta = System.nanoTime() + ms * 1_000_000
        while (!terminada && !seVioAlOtro && System.nanoTime() < hasta) Thread.sleep(50)
    }

    /** Cómo ha ido una de las dos cosas de [empezar]: [codigo] solo cuenta si no ha ido [bien]. */
    private class Comienzo(val bien: Boolean, val codigo: Int? = null) {
        /** Ha ido bien o ha fallado por algo que puede arreglarse solo al repetir. */
        val pasajero get() = bien || codigo == null || codigo in PASAJEROS
    }

    private fun anunciarse(): Comienzo {
        // Lo que pudiera quedar de una búsqueda anterior que no se cerró bien haría fallar esta.
        cliente.stopAdvertising()
        cliente.stopDiscovery()
        cliente.stopAllEndpoints()
        return empezarTarea(
            cliente.startAdvertising(
                nombre,
                servicio,
                ciclo,
                AdvertisingOptions.Builder()
                    .setStrategy(ESTRATEGIA)
                    .setConnectionType(ConnectionType.NON_DISRUPTIVE)
                    .setDisruptiveUpgrade(false)
                    .build(),
            ),
            ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING,
        )
    }

    private fun buscar(): Comienzo = empezarTarea(
        cliente.startDiscovery(servicio, descubrimiento, DiscoveryOptions.Builder().setStrategy(ESTRATEGIA).build()),
        ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING,
    )

    /** Espera a que Nearby empiece; si dice que ya estaba en marcha ([yaEnMarcha]), vale igual. */
    private fun empezarTarea(tarea: Task<Void>, yaEnMarcha: Int): Comienzo = try {
        Tasks.await(tarea, ESPERA_MS, TimeUnit.MILLISECONDS)
        Comienzo(bien = true)
    } catch (e: InterruptedException) {
        throw e
    } catch (e: Exception) {
        val codigo = codigoDe(e)
        Comienzo(bien = codigo == yaEnMarcha, codigo)
    }

    private fun visto() {
        if (seVioAlOtro) return
        seVioAlOtro = true
        alVerAlOtro()
    }

    /** Pide la conexión con [id] dentro de [espera] ms, si para entonces sigue haciendo falta. */
    private fun programar(id: String, espera: Long) {
        principal.postAtTime({ pedir(id) }, turno, ahora() + espera)
    }

    private fun pedir(id: String) {
        synchronized(this) {
            if (terminada || conectado.isCompleted || endpoint != null || pidiendoA != null || id !in vistos) return
            pidiendoA = id
        }
        val opciones = ConnectionOptions.Builder()
            .setConnectionType(ConnectionType.NON_DISRUPTIVE)
            .setDisruptiveUpgrade(false)
            .build()
        val tarea = try {
            cliente.requestConnection(nombre, id, ciclo, opciones)
        } catch (e: RuntimeException) {
            Tasks.forException(e)
        }
        tarea.addOnCompleteListener { t ->
            synchronized(this) { if (pidiendoA == id) pidiendoA = null }
            if (t.isSuccessful) return@addOnCompleteListener
            val codigo = codigoDe(t.exception ?: return@addOnCompleteListener)
            // «Ya conectados»: la conexión que pidió el otro va por buen camino; no hay que hacer nada.
            if (codigo == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) return@addOnCompleteListener
            fallo(id, codigo)
        }
    }

    /**
     * Algo no salió con [id]: se anota el código, se deja libre la conexión (cortándola si [cortar]) y, si el otro móvil
     * sigue a la vista, se vuelve a pedir tras una espera que crece con cada intento. Nearby puede haberle dado ya otro
     * identificador al mismo móvil (volvió a anunciarse): si [id] ya no se ve, se pide a quien se vea.
     */
    private fun fallo(id: String, codigo: Int?, cortar: Boolean = false) {
        val siguiente = synchronized(this) {
            if (terminada || conectado.isCompleted) return
            if (codigo != null) ultimoCodigo = codigo
            if (endpoint == id) {
                endpoint = null
                canal?.cerrar()
                canal = null
                rol = null
            }
            intentos[id] = (intentos[id] ?: 0) + 1
            val otro = if (id in vistos) id else vistos.keys.lastOrNull()
            otro?.let { Triple(it, maxOf(intentos[it] ?: 0, 1), nombre < vistos.getValue(it)) }
        }
        principal.removeCallbacksAndMessages(turno)
        if (cortar) cliente.disconnectFromEndpoint(id)
        siguiente?.let { (otro, n, soyMenor) -> programar(otro, esperaReintento(n, soyMenor)) }
    }

    /** Cuánto esperar antes del intento [n]: crece hasta un tope y lleva algo de azar para no chocar con el otro. */
    private fun esperaReintento(n: Int, soyMenor: Boolean): Long {
        val base = minOf(REINTENTO_MS * n, REINTENTO_MAXIMO_MS)
        // Quien no tiene el turno espera un poco más: así, lo normal es que la pida solo uno de los dos.
        return base + (if (soyMenor) 0L else REINTENTO_MS) + azar.nextInt(AZAR_MS.toInt())
    }

    private fun rolFrente(suNombre: String?, entrante: Boolean): Rol = when {
        suNombre.isNullOrEmpty() || suNombre == nombre -> if (entrante) Rol.RESPONDEDOR else Rol.INICIADOR
        nombre < suNombre -> Rol.INICIADOR
        else -> Rol.RESPONDEDOR
    }

    override fun dejarDeBuscar() {
        cliente.stopAdvertising()
        cliente.stopDiscovery()
    }

    override fun terminar() {
        synchronized(this) { terminada = true }
        principal.removeCallbacksAndMessages(turno)
        dejarDeBuscar()
        canal?.cerrar()
        cliente.stopAllEndpoints()
    }

    private fun enviar(id: String, datos: ByteArray) = esperar(cliente.sendPayload(id, Payload.fromBytes(datos)))

    private fun <T> esperar(tarea: Task<T>): T = try {
        Tasks.await(tarea, ESPERA_MS, TimeUnit.MILLISECONDS)
    } catch (e: Exception) {
        // Sin la causa: no hace falta y así no arrastra nada del transporte. De Nearby solo queda su código de estado.
        throw FalloNearby(codigoDe(e))
    }

    /**
     * Nearby no ha podido empezar a anunciarse o a buscar. [codigo] es el de `ConnectionsStatusCodes` (null si no lo
     * dio): dice qué falta, y la pantalla lo cuenta. No lleva nada del transporte ni de los datos.
     */
    class NoEmpieza(val codigo: Int?) : IOException("Nearby no ha podido empezar a buscar")

    companion object {
        /** Cuántas veces se intenta empezar si algo falla de forma pasajera, y la pausa tras la primera (la siguiente, el doble). */
        const val INTENTOS_EMPEZAR = 3
        const val REINTENTO_EMPEZAR_MS = 2_000L

        /** Fallos de dentro de los servicios de Google: 7, 8 (error interno), 13, 14 y 15. No son permisos ni ajustes. */
        val DE_GOOGLE = setOf(
            CommonStatusCodes.NETWORK_ERROR,
            CommonStatusCodes.INTERNAL_ERROR,
            CommonStatusCodes.ERROR,
            CommonStatusCodes.INTERRUPTED,
            CommonStatusCodes.TIMEOUT,
        )

        /**
         * Los que suelen irse al repetir: los de Google, la radio que no responde (8007: el Bluetooth recién encendido) y lo
         * que quede de una búsqueda anterior que aún se está cerrando (8008 y 8009).
         */
        private val PASAJEROS = DE_GOOGLE + setOf(
            ConnectionsStatusCodes.STATUS_RADIO_ERROR,
            ConnectionsStatusCodes.STATUS_ALREADY_HAVE_ACTIVE_STRATEGY,
            ConnectionsStatusCodes.STATUS_OUT_OF_ORDER_API_CALL,
        )

        /** El código de estado de Nearby de un fallo, si lo trae (directamente o como causa). */
        fun codigoDe(e: Throwable): Int? = generateSequence(e) { it.cause }.take(5)
            .filterIsInstance<ApiException>().firstOrNull()?.statusCode

        /**
         * Lo más que se pone en un payload de bytes. Nearby admite hasta 1 MB (`ConnectionsClient.MAX_BYTES_DATA_SIZE`),
         * pero los dos móviles tienen que usar el mismo tamaño, así que se queda el de siempre, 32 KiB.
         */
        const val MAXIMO_BYTES = 32 * 1024

        /** Mensaje máximo de la sincronización por Nearby: que la trama cifrada quepa en un payload. */
        const val MAXIMO_MENSAJE = MAXIMO_BYTES - Limites.SOBRECARGA_CIFRADO

        /** El paquete de la app que se publica (`applicationId`): sus servicios son los de siempre. */
        const val PAQUETE_PUBLICADO = "es.carteraconjunta.app"

        /** Los servicios de Nearby de la app que se publica ([servicio] con [PAQUETE_PUBLICADO]). */
        const val SERVICIO_EMPAREJAR = "$PAQUETE_PUBLICADO.emparejar"
        const val SERVICIO_SINCRONIZAR = "$PAQUETE_PUBLICADO.sincronizar"

        /**
         * El servicio de Nearby para emparejar ([emparejar]) o sincronizar de la app con el paquete [paquete]
         * (`context.packageName`). Cada paquete tiene el suyo: la versión de pruebas (`.prueba`) nunca encuentra a la de
         * verdad, así que no se empareja ni se sincroniza con ella. El de la que se publica es el de siempre.
         */
        fun servicio(paquete: String, emparejar: Boolean): String = "$paquete." + if (emparejar) "emparejar" else "sincronizar"

        /** Espera por defecto de cada mensaje y de cada operación de Nearby. */
        const val ESPERA_MS = 30_000L

        /** Lo que espera el de nombre mayor antes de pedir él la conexión, por si el otro no lo ha visto. */
        const val ESPERA_SEGUNDO_MS = 6_000L

        /** Lo más que se espera a que una conexión aceptada termine de hacerse antes de cortarla y pedirla de nuevo. */
        const val ESPERA_RESULTADO_MS = 20_000L

        /** Espera base entre reintentos de conexión, su tope y el azar que se añade. */
        const val REINTENTO_MS = 2_000L
        const val REINTENTO_MAXIMO_MS = 8_000L
        const val AZAR_MS = 1_500L

        private val ESTRATEGIA = Strategy.P2P_POINT_TO_POINT

        private fun ahora() = android.os.SystemClock.uptimeMillis()

        private fun nombreAleatorio(): String {
            val bytes = ByteArray(6).also { SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
        }
    }
}
