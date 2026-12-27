package es.carteraconjunta.app.sincronizacion

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.sincronizacion.CanalDeFlujos
import es.carteraconjunta.core.sincronizacion.EscuchaLocal
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Sincronización directa en la wifi de casa, sin servidor. Es el único camino automático entre los dos móviles, también
 * para las claves y las sesiones de los bancos. Los dos móviles tienen que estar buscándose a
 * la vez: en el turno de [TrabajoWifi] o con la app abierta en los dos ([WifiAlAbrir]).
 *
 * El móvil de id menor anuncia su presencia con NSD (mDNS), busca al otro y se conecta. El de id mayor no abre nada
 * hasta ver esa presencia en la red; entonces escucha en un puerto efímero solo de la wifi y se anuncia. Así, en una
 * wifi donde no está el otro móvil no llega a haber ningún puerto abierto. El rol es fijo para que no se conecten los
 * dos a la vez. La [SesionCifrada][es.carteraconjunta.core.sincronizacion.SesionCifrada] autentica: solo habla con el
 * móvil emparejado, y quien llama a la puerta sin serlo se despacha con [EscuchaLocal].
 *
 * Los nombres anunciados son un HMAC del id con la clave de emparejamiento y el turno: en la red no se ve ni el id ni
 * de quién es, solo el otro móvil los sabe calcular y cambian en cada turno.
 */
internal class SincronizacionWifi(private val app: AppConjunta, private val ventanaMs: Long = VENTANA_MS) {

    /** Si ya hay una conexión autenticada con el otro móvil pasando cambios: son unos segundos y es mejor no cortarla. */
    @Volatile
    var sincronizando = false
        private set

    /**
     * Busca al otro móvil hasta la hora [hasta] y, si lo encuentra, sincroniza. Devuelve si llegó a sincronizar. Nunca
     * anuncia ni escucha fuera de esta llamada, y solo hay un intento a la vez en toda la app.
     */
    suspend fun intentar(hasta: Long = System.currentTimeMillis() + ventanaMs): Boolean = withContext(Dispatchers.IO) {
        val sincronizador = app.sincronizador
        val idOtro = sincronizador.emparejados.idOtro()
        if (idOtro == null || !sincronizador.emparejados.emparejado || !permisoRedLocal(app)) return@withContext false
        val wifi = RedWifi.actual(app) ?: return@withContext false
        val clave = sincronizador.emparejados.claveDe(idOtro)?.aBase64() ?: return@withContext false
        val idPropio = app.preferencias.origen
        // El turno en segundo plano y el intento al abrir la app no se pisan: anunciarían lo mismo dos veces.
        if (!EN_MARCHA.compareAndSet(false, true)) return@withContext false
        try {
            if (idPropio < idOtro) conectar(wifi, idPropio, idOtro, clave, hasta) else escuchar(wifi, idPropio, idOtro, clave, hasta)
        } finally {
            sincronizando = false
            EN_MARCHA.set(false)
        }
    }

    /**
     * El móvil de id mayor. Mientras no vea en la red la presencia del otro (un nombre que solo él sabe anunciar) solo
     * mira; al verla abre el puerto, se anuncia y atiende hasta [hasta].
     */
    private suspend fun escuchar(wifi: RedWifi, idPropio: String, idOtro: String, clave: String, hasta: Long): Boolean {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return false
        // El turno vecino también vale, por si los relojes de los dos móviles no coinciden al segundo.
        val turno = turnoActual()
        val presencias = (turno - 1..turno + 1).map { nombrePresencia(idOtro, clave, it, app.packageName) }.toSet()
        descubrir(nsd, wifi, presencias, hasta - System.currentTimeMillis()) ?: return false

        // Solo en la dirección de la wifi, puerto elegido por el sistema y una conexión en cola.
        val servidor = ServerSocket(0, 1, wifi.direccion)
        val escucha = EscuchaLocal(servidor)
        return cerrandoAlCancelar(escucha::cerrar) {
            val anuncio = anunciar(nsd, wifi, nombreServicio(idPropio, clave, turno, app.packageName), servidor.localPort, wifi.direccion)
            try {
                val resultado = escucha.esperar(hasta, ::esLocal) { canal, autenticada ->
                    app.sincronizador.sincronizar(
                        canal, Rol.RESPONDEDOR, Via.WIFI,
                        alAutenticar = {
                            sincronizando = true
                            autenticada()
                        },
                        // Quien no llega a autenticarse es cualquiera de la red, no el otro móvil: no cuenta como fallo.
                        anotarSinAutenticar = false,
                    )
                }
                resultado != null
            } finally {
                retirar(nsd, anuncio)
            }
        }
    }

    /**
     * El móvil de id menor. Anuncia su presencia (solo un nombre: detrás no hay ningún puerto abierto), busca el
     * servicio del otro y se conecta a él.
     */
    private suspend fun conectar(wifi: RedWifi, idPropio: String, idOtro: String, clave: String, hasta: Long): Boolean {
        val nsd = app.getSystemService(NsdManager::class.java) ?: return false
        val turno = turnoActual()
        val buscados = (turno - 1..turno + 1).map { nombreServicio(idOtro, clave, it, app.packageName) }.toSet()
        val presencia = anunciar(nsd, wifi, nombrePresencia(idPropio, clave, turno, app.packageName), PUERTO_PRESENCIA, null)
        try {
            val servicio = descubrir(nsd, wifi, buscados, hasta - System.currentTimeMillis()) ?: return false
            val destino = withTimeoutOrNull(RESOLVER_MS) { resolver(nsd, servicio) } ?: return false
            if (!esLocal(destino.address)) return false
            return conectarCon(wifi, destino)
        } finally {
            retirar(nsd, presencia)
        }
    }

    /**
     * Conecta con el otro móvil y sincroniza. Si la conexión no entra o se corta antes de autenticarse (el otro estaba
     * atendiendo a alguien, o en mitad de otra sincronización), lo vuelve a intentar unas pocas veces. Una vez
     * autenticado, un corte es un fallo de verdad: queda anotado y no se repite en este intento.
     */
    private suspend fun conectarCon(wifi: RedWifi, destino: InetSocketAddress): Boolean {
        var ultimo: Exception = IOException("sin conexión")
        repeat(INTENTOS_CONEXION) { intento ->
            if (intento > 0) delay(ESPERA_ENTRE_INTENTOS_MS)
            // El socket sale por la wifi aunque haya otra red activa.
            val socket: Socket = wifi.red.socketFactory.createSocket()
            var autenticado = false
            try {
                cerrandoAlCancelar(socket::close) {
                    socket.connect(destino, CONEXION_MS)
                    socket.soTimeout = EscuchaLocal.LECTURA_MS
                    app.sincronizador.sincronizar(
                        CanalDeFlujos(socket.getInputStream(), socket.getOutputStream()), Rol.INICIADOR, Via.WIFI,
                        alAutenticar = {
                            autenticado = true
                            sincronizando = true
                        },
                        anotarSinAutenticar = false,
                    )
                }
                return true
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                val reintentable = !autenticado && (e is IOException || e is SincronizacionOcupada)
                if (!reintentable) throw e
                ultimo = e
            }
        }
        // Se ha visto al otro móvil en la wifi y no ha habido forma de conectar: queda dicho en Ajustes (la conexión). Lo
        // que falla ya conectados lo apunta la propia sincronización, con su motivo (la versión, la hora…).
        if (ultimo !is SincronizacionOcupada) app.sincronizador.anotarFallo(Via.WIFI, ultimo)
        throw ultimo
    }

    /**
     * Busca en la wifi, como mucho [esperaMs], un servicio anunciado con uno de los nombres [buscados]. Solo mira: no
     * anuncia nada ni abre ningún puerto.
     */
    private suspend fun descubrir(nsd: NsdManager, wifi: RedWifi, buscados: Set<String>, esperaMs: Long): NsdServiceInfo? {
        if (esperaMs <= 0) return null
        val encontrado = CompletableDeferred<NsdServiceInfo>()
        val busqueda = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                if (sinSufijo(info.serviceName) in buscados) encontrado.complete(info)
            }

            override fun onDiscoveryStarted(tipo: String) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(tipo: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(tipo: String, error: Int) = Unit
        }
        if (Build.VERSION.SDK_INT >= 33) {
            nsd.discoverServices(TIPO_SERVICIO, NsdManager.PROTOCOL_DNS_SD, wifi.red, AL_MOMENTO, busqueda)
        } else {
            nsd.discoverServices(TIPO_SERVICIO, NsdManager.PROTOCOL_DNS_SD, busqueda)
        }
        try {
            return withTimeoutOrNull(esperaMs) { encontrado.await() }
        } finally {
            try {
                nsd.stopServiceDiscovery(busqueda)
            } catch (e: IllegalArgumentException) {
                // La búsqueda no llegó a empezar.
            }
        }
    }

    /**
     * Anuncia en la wifi un servicio con [nombre] y [puerto] y devuelve con qué retirarlo. Con [direccion], el
     * anuncio lleva además esa dirección IPv4 escrita, por si quien lo resuelve solo recibe la IPv6 del móvil y el
     * puerto solo escucha en la IPv4. Es la dirección que la red ya ve: no añade nada que no se sepa.
     */
    private fun anunciar(nsd: NsdManager, wifi: RedWifi, nombre: String, puerto: Int, direccion: InetAddress?): NsdManager.RegistrationListener {
        val info = NsdServiceInfo().apply {
            serviceName = nombre
            serviceType = TIPO_SERVICIO
            port = puerto
            if (Build.VERSION.SDK_INT >= 33) network = wifi.red
            direccion?.hostAddress?.let { setAttribute(ATRIBUTO_DIRECCION, it) }
        }
        val registro = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registro)
        return registro
    }

    private fun retirar(nsd: NsdManager, registro: NsdManager.RegistrationListener) {
        try {
            nsd.unregisterService(registro)
        } catch (e: IllegalArgumentException) {
            // No llegó a registrarse.
        }
    }

    /** La dirección y el puerto del servicio encontrado, o null si no se puede resolver a una dirección de la red local. */
    private suspend fun resolver(nsd: NsdManager, servicio: NsdServiceInfo): InetSocketAddress? {
        val resuelto = CompletableDeferred<InetSocketAddress?>()
        @Suppress("DEPRECATION")
        nsd.resolveService(
            servicio,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    resuelto.complete(null)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val direccion = elegirDireccion(direcciones(info), info.attributes[ATRIBUTO_DIRECCION])
                    resuelto.complete(direccion?.let { InetSocketAddress(it, info.port) })
                }
            },
        )
        return resuelto.await()
    }

    private fun direcciones(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(@Suppress("DEPRECATION") info.host)

    companion object {
        /** Cuánto espera cada móvil al otro en un turno o con la app abierta. */
        const val VENTANA_MS = 4 * 60_000L
        const val TIPO_SERVICIO = "_cconjunta._tcp"

        /** Nombre del atributo del anuncio con la dirección IPv4 de quien escucha. */
        const val ATRIBUTO_DIRECCION = "a"

        /**
         * Puerto que figura en el anuncio de presencia. NSD exige alguno, pero ahí no escucha nadie: es el puerto
         * «discard», que no se usa para nada.
         */
        private const val PUERTO_PRESENCIA = 9
        private const val CONEXION_MS = 5_000
        private const val RESOLVER_MS = 10_000L
        private const val INTENTOS_CONEXION = 3
        private const val ESPERA_ENTRE_INTENTOS_MS = 2_000L

        /**
         * Dónde corren los avisos de la búsqueda: en el mismo hilo del sistema que los trae, porque solo completan un
         * `CompletableDeferred`. Nunca se apaga: Android sigue mandando avisos (el de «búsqueda parada», uno que ya venía
         * de camino) después de `stopServiceDiscovery`, y con un ejecutor ya apagado los rechazaba en su propio hilo y
         * cerraba la app (`RejectedExecutionException` en `NsdManager$ServiceHandler`, 12/10/2026).
         */
        private val AL_MOMENTO = Executor { it.run() }

        /** Un solo intento a la vez en todo el proceso. */
        private val EN_MARCHA = AtomicBoolean(false)

        /** Turno de sincronización en curso: el mismo número en los dos móviles durante cada periodo de la tarea. */
        fun turnoActual(ahora: Long = System.currentTimeMillis()): Long = ahora / TrabajoWifi.PERIODO_MS

        /**
         * Nombre NSD del servicio de un móvil en un turno: HMAC con la clave de emparejamiento. Solo el móvil emparejado
         * lo sabe calcular, no revela el id y cambia en cada turno, así que no sirve para seguir al móvil de red en red.
         * Con otro [paquete] (la versión de pruebas) el nombre es otro: no encuentra a la de verdad en la wifi. El de la
         * que se publica es el de siempre.
         */
        fun nombreServicio(idMovil: String, claveBase64: String, turno: Long, paquete: String = ConexionNearby.PAQUETE_PUBLICADO): String =
            nombre(dominio("cartera-conjunta nsd v2", paquete), idMovil, claveBase64, turno)

        /**
         * Nombre NSD con el que un móvil dice «estoy en esta red» sin ofrecer ningún servicio. Es otro HMAC, distinto
         * del de [nombreServicio]: ver uno no ayuda a calcular el otro.
         */
        fun nombrePresencia(idMovil: String, claveBase64: String, turno: Long, paquete: String = ConexionNearby.PAQUETE_PUBLICADO): String =
            nombre(dominio("cartera-conjunta nsd presencia v1", paquete), idMovil, claveBase64, turno)

        /** El dominio del HMAC: el de siempre para la app que se publica; con el paquete detrás para cualquier otra. */
        private fun dominio(base: String, paquete: String): String =
            if (paquete == ConexionNearby.PAQUETE_PUBLICADO) base else "$base|$paquete"

        private fun nombre(dominio: String, idMovil: String, claveBase64: String, turno: Long): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(Base64.getDecoder().decode(claveBase64), "HmacSHA256"))
            val resumen = mac.doFinal("$dominio|$idMovil|$turno".toByteArray())
            return "cc-" + resumen.take(8).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        }

        private val SUFIJO_REPETIDO = Regex(""" \(\d+\)$""")

        /**
         * El nombre tal como se anunció. Si en la red queda un anuncio anterior con el mismo nombre (el móvil salió y
         * volvió a entrar en el mismo turno), Android anuncia el nuevo con « (2)» detrás.
         */
        fun sinSufijo(nombre: String): String = nombre.replace(SUFIJO_REPETIDO, "")

        /** Solo direcciones de una red privada o de enlace: nunca de internet. */
        fun esLocal(a: InetAddress?): Boolean = a != null && (a.isSiteLocalAddress || a.isLinkLocalAddress)

        /**
         * A qué dirección conectarse de las que da la red al resolver el servicio ([resueltas]): una IPv4 privada si
         * la hay; si no, la que el otro móvil escribió en su anuncio ([pista]); si tampoco, cualquier otra local.
         * La conexión se autentica después: una dirección falsa solo consigue que no se conecte.
         */
        fun elegirDireccion(resueltas: List<InetAddress>, pista: ByteArray?): InetAddress? =
            resueltas.firstOrNull { it is Inet4Address && esLocal(it) }
                ?: direccionEscrita(pista)
                ?: resueltas.firstOrNull(::esLocal)

        /** Una IPv4 privada escrita con números (`192.168.1.20`). Nunca un nombre: no se resuelve nada. */
        fun direccionEscrita(pista: ByteArray?): InetAddress? {
            if (pista == null || pista.size !in 7..15) return null
            val partes = String(pista, Charsets.US_ASCII).split('.')
            if (partes.size != 4) return null
            val bytes = ByteArray(4)
            for ((i, parte) in partes.withIndex()) {
                if (parte.isEmpty() || parte.length > 3 || !parte.all { it in '0'..'9' }) return null
                val n = parte.toInt()
                if (n > 255) return null
                bytes[i] = n.toByte()
            }
            return InetAddress.getByAddress(bytes).takeIf { it.isSiteLocalAddress }
        }

        /**
         * Desde Android 17, con targetSdk 37, hablar con la red local exige ACCESS_LOCAL_NETWORK. Se pide al tocar
         * Emparejar o Sincronizar ahora; sin él, la sincronización automática no hace nada.
         */
        fun permisoRedLocal(context: Context): Boolean =
            Build.VERSION.SDK_INT < 37 ||
                ContextCompat.checkSelfPermission(context, PERMISO_RED_LOCAL) == PackageManager.PERMISSION_GRANTED

        const val PERMISO_RED_LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}

/**
 * El intento por la wifi con la app abierta. Las tareas en segundo plano de dos móviles casi nunca coinciden; con la
 * app abierta en los dos a la vez, en la misma wifi, se encuentran en unos segundos. Se lanza al entrar en la app y
 * dura como mucho [SincronizacionWifi.VENTANA_MS]; al salir de la app deja de buscar, para no seguir anunciándose ni
 * escuchando con la app cerrada.
 */
internal class WifiAlAbrir(private val app: AppConjunta) : Application.ActivityLifecycleCallbacks {

    private var visibles = 0
    private var actual: SincronizacionWifi? = null
    private var intento: Job? = null

    /** Hasta cuándo busca el intento en marcha. */
    private var hasta = 0L

    /**
     * Lanza un intento si el móvil está emparejado y no hay otro en marcha. Con [minimoMs] (al tocar *Sincronizar ahora*),
     * uno al que le quede menos que eso empieza de nuevo: el que se lanzó al abrir la app se acabaría mientras la pantalla
     * sigue diciendo que busca.
     */
    @Synchronized
    fun intentar(minimoMs: Long = 0) {
        if (!app.preferencias.configurada) return
        val anterior = intento
        if (anterior?.isActive == true) {
            if (actual?.sincronizando == true || hasta - System.currentTimeMillis() >= minimoMs) return
            anterior.cancel()
        }
        val wifi = SincronizacionWifi(app)
        actual = wifi
        val fin = System.currentTimeMillis() + SincronizacionWifi.VENTANA_MS
        hasta = fin
        intento = app.ambito.launch {
            // Solo hay uno a la vez: el que se acaba de parar (al salir de la app y volver) termina antes de cerrar lo suyo.
            anterior?.join()
            try {
                if (app.emparejado()) wifi.intentar(fin)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Si llegó a ver al otro móvil, el fallo ya queda anotado con su motivo; si no, no hay nada que contar.
            }
        }
    }

    /** Deja de buscar al otro móvil. Si ya está pasando cambios con él, se deja terminar. */
    @Synchronized
    fun dejarDeBuscar() {
        if (actual?.sincronizando != true) intento?.cancel()
    }

    override fun onActivityStarted(activity: Activity) {
        visibles++
        if (visibles == 1) intentar()
    }

    override fun onActivityStopped(activity: Activity) {
        visibles = (visibles - 1).coerceAtLeast(0)
        if (visibles == 0) dejarDeBuscar()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/**
 * Hace [trabajo], que espera en un socket sin enterarse de que se cancela, y cierra con [cerrar] en cuanto se cancele (así deja
 * de esperar en el acto) o al terminar.
 */
internal suspend fun <T> cerrandoAlCancelar(cerrar: () -> Unit, trabajo: suspend () -> T): T = coroutineScope {
    val guardia = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            cerrar()
        }
    }
    try {
        trabajo()
    } finally {
        guardia.cancel()
    }
}

internal val AppConjunta.wifiAlAbrir: WifiAlAbrir
    get() = servicio("sincronizacion.wifi.alabrir") { WifiAlAbrir(this) }

/** La wifi a la que está conectado el móvil y su dirección IPv4 privada en ella. */
internal class RedWifi(val red: Network, val direccion: InetAddress) {
    companion object {
        /**
         * La wifi en la que está el móvil, o null si no está en ninguna o va por una VPN (que no deja pasar lo de la red de
         * casa). Vale también una wifi sin internet con los datos móviles encendidos: Android sale entonces por los datos y la
         * wifi no es la red activa, pero los dos móviles se ven igual por ella.
         */
        fun actual(context: Context): RedWifi? {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val activa = cm.activeNetwork
            if (activa != null && cm.getNetworkCapabilities(activa)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return null
            // Preguntar por las redes de una en una sería esperar a sus avisos; esto las da ya, que es lo que hace falta.
            @Suppress("DEPRECATION")
            return (listOfNotNull(activa) + cm.allNetworks).firstNotNullOfOrNull { deWifi(cm, it) }
        }

        private fun deWifi(cm: ConnectivityManager, red: Network): RedWifi? {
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
