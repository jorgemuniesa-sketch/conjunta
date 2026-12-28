package es.carteraconjunta.app.sincronizacion

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import es.carteraconjunta.core.sincronizacion.Canal
import es.carteraconjunta.core.sincronizacion.CanalDeFlujos
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.EscuchaLocal
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Lo que [ConexionPorWifi] necesita de la red de casa: abrir un puerto solo en ella, anunciarse, ver quién se anuncia y
 * llamar. En la app es la wifi con NSD ([RedDeCasaNsd]); en las pruebas, una red de mentira.
 */
internal interface RedDeCasa {
    /** Un puerto que elige el sistema, abierto solo en la dirección de este móvil en la wifi. */
    fun abrirPuerto(): ServerSocket

    /** Un socket sin conectar que sale por la wifi aunque haya otra red activa. */
    fun socket(): Socket

    /** Si se atiende a quien llama desde [direccion]: solo las de una red privada. */
    fun admite(direccion: InetAddress): Boolean

    /** Se anuncia con [nombre] y [puerto] hasta que se cierre lo que devuelve. */
    fun anunciar(nombre: String, puerto: Int): Closeable

    /**
     * Avisa de cada nombre anunciado en la red, con cómo saber su dirección (bloquea; null si no se puede), hasta que se
     * cierre lo que devuelve.
     */
    fun buscar(alVer: (nombre: String, direccion: () -> InetSocketAddress?) -> Unit): Closeable
}

/**
 * Emparejar por la wifi de casa, sin los servicios de Google. Se busca a la vez que por Bluetooth ([Encuentro]).
 *
 * Los dos móviles tocan el mismo botón. Cada uno abre un puerto en su dirección de la wifi, se anuncia con un nombre
 * aleatorio ([id]) que no dice nada de la persona ni del móvil, y busca al otro. Llama el de nombre menor; si en
 * [esperaSegundoMs] no lo ha hecho (a veces solo uno de los dos ve al otro), llama el otro. Quien llama dice su nombre y
 * quien contesta lo acepta si aún no habla con nadie. Llame quien llame, el iniciador es el de nombre menor.
 *
 * Aquí no se autentica nada, igual que en [ConexionNearby]: cualquiera de la wifi puede llamar mientras dura la búsqueda.
 * Lo que impide que se cuele otro es el código de 6 cifras que las dos personas comparan
 * ([Emparejamiento][es.carteraconjunta.core.sincronizacion.Emparejamiento]), y hasta entonces no se pasa ningún dato. El
 * puerto solo está abierto mientras se busca y se empareja, solo admite direcciones de la red local y, en cuanto hay con
 * quién hablar, no acepta a nadie más.
 */
internal class ConexionPorWifi(
    private val red: RedDeCasa,
    private val paquete: String,
    private val conectado: CompletableDeferred<ConexionEstablecida>,
    id: String = idAleatorio(),
    private val esperaSegundoMs: Long = ESPERA_SEGUNDO_MS,
    /** Los nombres con los que se ha anunciado este móvil: en la red puede quedar un rato el de un intento anterior. */
    private val propios: MutableSet<String> = PROPIOS,
    private val alVerAlOtro: () -> Unit = {},
) : BusquedaDeMovil {

    private val nombre = prefijo(paquete) + id

    /** Móviles a los que ya se está llamando o se va a llamar, por nombre. */
    private val vistos = HashSet<String>()

    /** Llamadas en marcha: si los dos se llaman a la vez, manda la del nombre menor. */
    private val llamando = HashSet<String>()

    /** Lo que hay que cerrar al dejar de buscar (el anuncio y la búsqueda) y lo que queda para el final. */
    private val deLaBusqueda = ArrayList<Closeable>()
    private val delFinal = ArrayList<Closeable>()

    private var elegido = false
    private var buscando = true
    private var terminada = false

    @Volatile
    override var seVioAlOtro = false
        private set

    override val ultimoCodigo: Int? get() = null

    override fun empezar() {
        propios += nombre
        val servidor = red.abrirPuerto()
        val escucha = EscuchaLocal(servidor, lecturaMs = LECTURA_MS)
        guardar(delFinal) { escucha.cerrar() }
        hilo {
            escucha.esperar(System.currentTimeMillis() + VIDA_MS, red::admite, ::atender)
        }
        guardar(deLaBusqueda, red.anunciar(nombre, servidor.localPort))
        guardar(deLaBusqueda, red.buscar(::ver))
    }

    /** Alguien ha llamado al puerto. Devuelve cuando se ha terminado de hablar con él: mientras, no se atiende a nadie más. */
    private fun atender(canal: Canal, conocido: () -> Unit) {
        val suNombre = canal.recibir().takeIf { it.size <= MAXIMO_SALUDO }?.toString(Charsets.US_ASCII).orEmpty()
        if (!esDeOtroMovil(suNombre)) throw IOException("no es un móvil emparejando")
        synchronized(this) {
            if (terminada || elegido || (suNombre in llamando && nombre < suNombre)) throw IOException("ocupado")
            elegido = true
        }
        val fin = CountDownLatch(1)
        try {
            conocido()
            canal.enviar(ACEPTADO)
        } catch (e: Exception) {
            synchronized(this) { elegido = false }
            throw e
        }
        visto()
        entregar(CanalDeSocket(canal) { fin.countDown() }, suNombre)
        fin.await()
    }

    /** En la red se ve [suNombre]: si es otro móvil emparejando, se le llama (cada nombre, una vez). */
    private fun ver(suNombre: String, direccion: () -> InetSocketAddress?) {
        if (!esDeOtroMovil(suNombre)) return
        synchronized(this) { if (terminada || !vistos.add(suNombre)) return }
        visto()
        hilo {
            if (nombre > suNombre) Thread.sleep(esperaSegundoMs)
            for (intento in 0 until INTENTOS) {
                if (intento > 0) Thread.sleep(ESPERA_ENTRE_INTENTOS_MS)
                synchronized(this) {
                    if (terminada || elegido) return@hilo
                    llamando += suNombre
                }
                val hecho = try {
                    llamar(suNombre, direccion)
                } finally {
                    synchronized(this) { llamando -= suNombre }
                }
                if (hecho) return@hilo
            }
        }
    }

    /** Llama a [suNombre] en [direccion] y, si acepta, entrega la conexión. False si no se ha podido: se puede repetir. */
    private fun llamar(suNombre: String, direccion: () -> InetSocketAddress?): Boolean {
        val destino = direccion() ?: return false
        val socket = red.socket()
        guardar(delFinal, socket)
        var entregado = false
        try {
            socket.connect(destino, CONEXION_MS)
            socket.soTimeout = SALUDO_MS
            val canal = CanalDeFlujos(socket.getInputStream(), socket.getOutputStream())
            canal.enviar(nombre.toByteArray(Charsets.US_ASCII))
            if (!canal.recibir().contentEquals(ACEPTADO)) return false
            synchronized(this) {
                if (terminada || elegido) return false
                elegido = true
            }
            socket.soTimeout = LECTURA_MS
            entregado = true
            entregar(CanalDeSocket(canal) { cerrarSinRuido(socket) }, suNombre)
            return true
        } catch (e: IOException) {
            return false
        } catch (e: ErrorSincronizacion) {
            return false
        } finally {
            if (!entregado) cerrarSinRuido(socket)
        }
    }

    private fun entregar(canal: CanalDeSocket, suNombre: String) {
        guardar(delFinal) { canal.cerrar() }
        conectado.complete(ConexionEstablecida(canal, if (nombre < suNombre) Rol.INICIADOR else Rol.RESPONDEDOR))
    }

    private fun visto() {
        synchronized(this) {
            if (seVioAlOtro) return
            seVioAlOtro = true
        }
        alVerAlOtro()
    }

    /** Un nombre de los que anuncia esta misma app (la publicada o la de pruebas, no la otra) en otro móvil. */
    private fun esDeOtroMovil(suNombre: String) =
        FORMA.matches(suNombre) && suNombre.startsWith(prefijo(paquete)) && suNombre !in propios

    override fun dejarDeBuscar() {
        val cierres = synchronized(this) {
            buscando = false
            deLaBusqueda.toList().also { deLaBusqueda.clear() }
        }
        cierres.forEach(::cerrarSinRuido)
    }

    override fun terminar() {
        dejarDeBuscar()
        val cierres = synchronized(this) {
            terminada = true
            delFinal.toList().also { delFinal.clear() }
        }
        cierres.forEach(::cerrarSinRuido)
    }

    /** Apunta [algo] para cerrarlo; si ya se había terminado mientras se abría, se cierra ahora. */
    private fun guardar(donde: MutableList<Closeable>, algo: Closeable) {
        val tarde = synchronized(this) {
            val pasado = if (donde === deLaBusqueda) !buscando else terminada
            if (!pasado) donde += algo
            pasado
        }
        if (tarde) cerrarSinRuido(algo)
    }

    private fun hilo(trabajo: () -> Unit) {
        val h = thread(isDaemon = true, name = "emparejar-wifi", start = false) {
            try {
                trabajo()
            } catch (e: InterruptedException) {
                // Se ha dejado de buscar.
            } catch (e: IOException) {
                // El puerto se ha cerrado: no hay nada más que hacer aquí.
            } catch (e: RuntimeException) {
                // La búsqueda de la red de Android puede negarse (sin permiso, demasiadas a la vez): por aquí no se puede,
                // pero no se cierra la app y queda el Bluetooth.
            }
        }
        guardar(delFinal) { h.interrupt() }
        h.start()
    }

    /**
     * La conexión ya hecha. Un socket dice enseguida si el otro corta, y lo último enviado llega aunque después se
     * cierre: por eso [esperaMs] no cambia nada (vale [LECTURA_MS]) y [esperarCierre] no hace falta. Si el otro se queda
     * callado antes de enseñar el código, corta [ControladorNearby].
     */
    private class CanalDeSocket(private val canal: Canal, private val alCerrar: () -> Unit) : CanalDeMovil, Canal by canal {
        override var esperaMs: Long = LECTURA_MS.toLong()
        override fun cerrar() = alCerrar()
        override fun esperarCierre(ms: Long) = Unit
    }

    companion object {
        private const val ESPERA_SEGUNDO_MS = 8_000L
        private const val ESPERA_ENTRE_INTENTOS_MS = 1_500L
        private const val INTENTOS = 8
        private const val CONEXION_MS = 5_000
        private const val SALUDO_MS = 5_000

        /** Más que lo que se espera a que las personas comparen el código ([ControladorNearby.DECISION_MS]). */
        private const val LECTURA_MS = 150_000

        /** Tope del puerto abierto si nadie lo cerrara antes; [ControladorNearby] deja de buscar mucho antes. */
        private const val VIDA_MS = 3 * 60_000L
        private const val MAXIMO_SALUDO = 64
        private val ACEPTADO = byteArrayOf(1)
        private val FORMA = Regex("ce-[0-9a-f]{4}-[0-9a-f]{16}")

        /** Los de este móvil desde que arrancó la app. */
        private val PROPIOS: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Cada paquete tiene su prefijo: la versión de pruebas nunca se empareja con la de verdad. */
        fun prefijo(paquete: String): String = "ce-%04x-".format(java.util.Locale.ROOT, paquete.hashCode() and 0xFFFF)

        /** 16 cifras al azar: el nombre con el que un móvil se presenta mientras busca, por la wifi y por Bluetooth. */
        fun idAleatorio(): String =
            ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

        private fun cerrarSinRuido(algo: Closeable) {
            try {
                algo.close()
            } catch (e: IOException) {
                // Ya no se usa.
            }
        }
    }
}

/** [RedDeCasa] sobre la wifi en la que está el móvil, con NSD (mDNS). No sale de la red local ni resuelve nombres. */
internal class RedDeCasaNsd private constructor(private val nsd: NsdManager, private val wifi: RedWifi) : RedDeCasa {

    override fun abrirPuerto() = ServerSocket(0, 1, wifi.direccion)

    override fun socket(): Socket = wifi.red.socketFactory.createSocket()

    override fun admite(direccion: InetAddress) = SincronizacionWifi.esLocal(direccion)

    override fun anunciar(nombre: String, puerto: Int): Closeable {
        val info = NsdServiceInfo().apply {
            serviceName = nombre
            serviceType = SincronizacionWifi.TIPO_SERVICIO
            port = puerto
            if (Build.VERSION.SDK_INT >= 33) network = wifi.red
            wifi.direccion.hostAddress?.let { setAttribute(SincronizacionWifi.ATRIBUTO_DIRECCION, it) }
        }
        val registro = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registro)
        return Closeable { sinRegistrar { nsd.unregisterService(registro) } }
    }

    override fun buscar(alVer: (String, () -> InetSocketAddress?) -> Unit): Closeable {
        val busqueda = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                alVer(SincronizacionWifi.sinSufijo(info.serviceName.orEmpty())) { resolver(info) }
            }

            override fun onDiscoveryStarted(tipo: String) = Unit
            override fun onDiscoveryStopped(tipo: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStartDiscoveryFailed(tipo: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(tipo: String, error: Int) = Unit
        }
        val tipo = SincronizacionWifi.TIPO_SERVICIO
        if (Build.VERSION.SDK_INT >= 33) {
            nsd.discoverServices(tipo, NsdManager.PROTOCOL_DNS_SD, wifi.red, AL_MOMENTO, busqueda)
        } else {
            nsd.discoverServices(tipo, NsdManager.PROTOCOL_DNS_SD, busqueda)
        }
        return Closeable { sinRegistrar { nsd.stopServiceDiscovery(busqueda) } }
    }

    private fun resolver(servicio: NsdServiceInfo): InetSocketAddress? {
        val resuelto = CompletableFuture<InetSocketAddress?>()
        @Suppress("DEPRECATION")
        nsd.resolveService(
            servicio,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) {
                    resuelto.complete(null)
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val direcciones = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses else listOfNotNull(info.host)
                    val elegida = SincronizacionWifi.elegirDireccion(direcciones, info.attributes[SincronizacionWifi.ATRIBUTO_DIRECCION])
                    resuelto.complete(elegida?.takeIf(SincronizacionWifi::esLocal)?.let { InetSocketAddress(it, info.port) })
                }
            },
        )
        return try {
            resuelto.get(RESOLVER_MS, TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            null
        }
    }

    /** NSD lanza si lo que se retira no llegó a registrarse: da igual. */
    private fun sinRegistrar(retirar: () -> Unit) {
        try {
            retirar()
        } catch (e: IllegalArgumentException) {
            // No llegó a empezar.
        }
    }

    companion object {
        private const val RESOLVER_MS = 5_000L

        /** En el hilo del sistema que trae el aviso, y sin apagarlo nunca: ver [SincronizacionWifi]. */
        private val AL_MOMENTO = Executor { it.run() }

        /** La wifi en la que está este móvil, o null si no está en ninguna. */
        fun actual(context: Context): RedDeCasa? {
            val nsd = context.getSystemService(NsdManager::class.java) ?: return null
            return RedDeCasaNsd(nsd, RedWifi.actual(context) ?: return null)
        }
    }
}
