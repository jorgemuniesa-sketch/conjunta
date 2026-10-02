package es.carteraconjunta.app.sincronizacion

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.sincronizacion.CanalDeFlujos
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.util.concurrent.Executors

/**
 * Sincronización automática en la wifi de casa, sin servidor: el móvil de id mayor escucha en un puerto efímero
 * solo de la wifi y se anuncia con NSD (mDNS); el de id menor lo busca y se conecta. El rol es fijo para que no se
 * conecten los dos a la vez. La [SesionCifrada][es.carteraconjunta.core.sincronizacion.SesionCifrada] autentica: solo
 * habla con el móvil emparejado. Si en [ventanaMs] no aparece el otro, termina sin error.
 *
 * El nombre anunciado es un HMAC del id con la clave de emparejamiento y el turno: en la red no se ve ni el id ni de
 * quién es, y cambia en cada turno.
 */
internal class SincronizacionWifi(private val app: AppConjunta, private val ventanaMs: Long = VENTANA_MS) {

    /** Devuelve si llegó a sincronizar. Nunca escucha fuera de esta llamada. */
    suspend fun intentar(): Boolean = withContext(Dispatchers.IO) {
        val sincronizador = app.sincronizador
        val idOtro = sincronizador.emparejados.idOtro()
        if (idOtro == null || !sincronizador.emparejados.emparejado || !permisoRedLocal(app)) return@withContext false
        val wifi = RedWifi.actual(app) ?: return@withContext false
        val clave = sincronizador.emparejados.claveDe(idOtro)?.aBase64() ?: return@withContext false
        val idPropio = app.preferencias.origen
        if (idPropio < idOtro) conectar(wifi, idOtro, clave) else escuchar(wifi, idPropio, clave)
    }

    private suspend fun escuchar(wifi: RedWifi, idPropio: String, clave: String): Boolean {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return false
        // Solo en la dirección de la wifi, puerto elegido por el sistema y una conexión en cola.
        val servidor = ServerSocket(0, 1, wifi.direccion)
        val alCancelar = currentCoroutineContext().job.invokeOnCompletion { servidor.close() }
        val info = NsdServiceInfo().apply {
            serviceName = nombreServicio(idPropio, clave, turnoActual())
            serviceType = TIPO_SERVICIO
            port = servidor.localPort
            if (Build.VERSION.SDK_INT >= 33) network = wifi.red
        }
        val registro = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registro)
        try {
            val fin = System.currentTimeMillis() + ventanaMs
            // Hasta que acabe la ventana: una conexión ajena (un escáner de red, alguien que abre y cierra) no
            // corta la espera del móvil emparejado.
            while (System.currentTimeMillis() < fin) {
                val queda = fin - System.currentTimeMillis()
                if (queda <= 0) break
                servidor.soTimeout = queda.toInt()
                val socket = try {
                    servidor.accept()
                } catch (e: SocketTimeoutException) {
                    return false
                }
                socket.use {
                    if (!esLocal(it.inetAddress)) return@use
                    it.soTimeout = LECTURA_MS
                    try {
                        app.sincronizador.sincronizar(CanalDeFlujos(it.getInputStream(), it.getOutputStream()), Rol.RESPONDEDOR, Via.WIFI)
                        return true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // No era el móvil emparejado, habló otro protocolo, cortó o se quedó callado: se sigue
                        // esperando al bueno. Ni el error ni lo recibido se guardan.
                    }
                }
            }
            return false
        } finally {
            try {
                nsd.unregisterService(registro)
            } catch (e: IllegalArgumentException) {
                // No llegó a registrarse.
            }
            alCancelar.dispose()
            servidor.close()
        }
    }

    private suspend fun conectar(wifi: RedWifi, idOtro: String, clave: String): Boolean {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return false
        // El turno vecino también vale, por si los relojes de los dos móviles no coinciden al segundo.
        val turno = turnoActual()
        val buscados = (turno - 1..turno + 1).map { nombreServicio(idOtro, clave, it) }.toSet()
        val encontrado = CompletableDeferred<InetSocketAddress>()
        val hilo = Executors.newSingleThreadExecutor()
        val busqueda = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName !in buscados || encontrado.isCompleted) return
                resolver(nsd, info) { direccion -> encontrado.complete(direccion) }
            }

            override fun onDiscoveryStarted(tipo: String) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(tipo: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(tipo: String, error: Int) = Unit
        }
        if (Build.VERSION.SDK_INT >= 33) {
            nsd.discoverServices(TIPO_SERVICIO, NsdManager.PROTOCOL_DNS_SD, wifi.red, hilo, busqueda)
        } else {
            nsd.discoverServices(TIPO_SERVICIO, NsdManager.PROTOCOL_DNS_SD, busqueda)
        }
        val destino = try {
            withTimeoutOrNull(ventanaMs) { encontrado.await() }
        } finally {
            try {
                nsd.stopServiceDiscovery(busqueda)
            } catch (e: IllegalArgumentException) {
                // La búsqueda no llegó a empezar.
            }
            hilo.shutdown()
        }
        if (destino == null || !esLocal(destino.address)) return false
        // El socket sale por la wifi aunque haya otra red activa.
        val socket: Socket = wifi.red.socketFactory.createSocket()
        val alCancelar = currentCoroutineContext().job.invokeOnCompletion { socket.close() }
        try {
            socket.connect(destino, CONEXION_MS)
            socket.soTimeout = LECTURA_MS
            app.sincronizador.sincronizar(CanalDeFlujos(socket.getInputStream(), socket.getOutputStream()), Rol.INICIADOR, Via.WIFI)
            return true
        } finally {
            alCancelar.dispose()
            socket.close()
        }
    }

    private fun resolver(nsd: NsdManager, info: NsdServiceInfo, alResolver: (InetSocketAddress) -> Unit) {
        @Suppress("DEPRECATION")
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = Unit

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val direccion = direcciones(info).firstOrNull { it is Inet4Address && esLocal(it) }
                        ?: direcciones(info).firstOrNull(::esLocal)
                        ?: return
                    alResolver(InetSocketAddress(direccion, info.port))
                }
            },
        )
    }

    private fun direcciones(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(@Suppress("DEPRECATION") info.host)

    companion object {
        /** Cuánto espera cada móvil al otro en cada turno. */
        const val VENTANA_MS = 4 * 60_000L
        const val TIPO_SERVICIO = "_cconjunta._tcp"
        private const val CONEXION_MS = 5_000
        private const val LECTURA_MS = 20_000

        /** Turno de sincronización en curso: el mismo número en los dos móviles durante cada periodo de la tarea. */
        fun turnoActual(ahora: Long = System.currentTimeMillis()): Long = ahora / TrabajoWifi.PERIODO_MS

        /**
         * Nombre NSD de un móvil en un turno: HMAC con la clave de emparejamiento. Solo el móvil emparejado lo sabe
         * calcular, no revela el id y cambia en cada turno, así que no sirve para seguir al móvil de red en red.
         */
        fun nombreServicio(idMovil: String, claveBase64: String, turno: Long): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(Base64.getDecoder().decode(claveBase64), "HmacSHA256"))
            val resumen = mac.doFinal("cartera-conjunta nsd v2|$idMovil|$turno".toByteArray())
            return "cc-" + resumen.take(8).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        }

        /** Solo direcciones de una red privada o de enlace: nunca de internet. */
        fun esLocal(a: InetAddress?): Boolean = a != null && (a.isSiteLocalAddress || a.isLinkLocalAddress)

        /**
         * Desde Android 17, con targetSdk 37, hablar con la red local exige ACCESS_LOCAL_NETWORK. Se pide al tocar
         * Emparejar o Sincronizar ahora; sin él, la tarea automática no hace nada.
         */
        fun permisoRedLocal(context: Context): Boolean =
            Build.VERSION.SDK_INT < 37 ||
                ContextCompat.checkSelfPermission(context, PERMISO_RED_LOCAL) == PackageManager.PERMISSION_GRANTED

        const val PERMISO_RED_LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}

/** La wifi activa y la dirección IPv4 privada de este móvil en ella. null si la red activa no es una wifi. */
internal class RedWifi(val red: Network, val direccion: InetAddress) {
    companion object {
        fun actual(context: Context): RedWifi? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val red = cm.activeNetwork ?: return null
            val capacidades = cm.getNetworkCapabilities(red) ?: return null
            if (!capacidades.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capacidades.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                return null
            }
            val enlace = cm.getLinkProperties(red) ?: return null
            val direccion = enlace.linkAddresses.map { it.address }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
                ?: return null
            return RedWifi(red, direccion)
        }
    }
}
