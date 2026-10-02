package es.carteraconjunta.core.sincronizacion

import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Timer
import java.util.TimerTask

/**
 * Atiende lo que llega a un puerto de la red local hasta dar con el móvil emparejado. Quien se conecta es un
 * desconocido hasta que termina el saludo ([Saludo]), así que hasta entonces se le da lo mínimo:
 *
 * - Las conexiones se atienden de una en una: nunca hay más de una sin autenticar.
 * - El saludo entero tiene un tope de [saludoMs], lleguen los bytes como lleguen: pasado ese tiempo la conexión se
 *   cierra aunque siga goteando algo. Una vez autenticada, cada lectura espera [lecturaMs].
 * - Un saludo que no vale cierra la conexión en el acto y se sigue esperando al móvil emparejado.
 * - Tras [maximoAjenas] conexiones que no se autentican se deja de escuchar: alguien está ocupando el puerto.
 *
 * No cambia nada de lo que viaja: el protocolo es el de siempre. El [servidor] lo abre y lo cierra quien llama.
 */
class EscuchaLocal(
    private val servidor: ServerSocket,
    private val saludoMs: Long = SALUDO_MS,
    private val lecturaMs: Int = LECTURA_MS,
    private val maximoAjenas: Int = MAXIMO_AJENAS,
    private val maximoTrama: Int = Limites.MAXIMO_TRAMA,
    private val reloj: () -> Long = System::currentTimeMillis,
) {
    init {
        require(saludoMs in 1..Int.MAX_VALUE && lecturaMs > 0 && maximoAjenas > 0) { "Tiempos de espera no válidos" }
    }

    @Volatile
    private var actual: Socket? = null

    @Volatile
    private var cerrada = false

    /** Conexiones que no llegaron a autenticarse en la última llamada a [esperar]. */
    @Volatile
    var ajenas = 0
        private set

    /**
     * Espera conexiones hasta la hora [hasta] (del [reloj]). Cada una que venga de una dirección [admitida] se pasa a
     * [atender] con su canal y con `autenticada`, que [atender] llama en cuanto el otro lado demuestra ser el móvil
     * emparejado. Devuelve lo que devuelva [atender] la primera vez que termine bien, o null si se acaba el tiempo, se
     * llega a [maximoAjenas] o se llama a [cerrar].
     *
     * Si [atender] falla, la conexión se cierra y se sigue esperando: ni el error ni lo recibido salen de aquí.
     */
    fun <T : Any> esperar(
        hasta: Long,
        admitida: (InetAddress) -> Boolean = { true },
        atender: (canal: Canal, autenticada: () -> Unit) -> T,
    ): T? {
        ajenas = 0
        val guardia = Timer("escucha-local", true)
        try {
            while (!cerrada && ajenas < maximoAjenas) {
                val queda = hasta - reloj()
                if (queda <= 0) return null
                val socket = try {
                    servidor.soTimeout = minOf(queda, Int.MAX_VALUE.toLong()).toInt()
                    servidor.accept()
                } catch (e: SocketTimeoutException) {
                    return null
                } catch (e: IOException) {
                    // Se cerró el puerto desde fuera ([cerrar] o quien lo abrió): no hay nada más que esperar.
                    if (cerrada || servidor.isClosed) return null
                    throw e
                }
                val conexion = Conexion(socket)
                actual = socket
                val tope = object : TimerTask() {
                    override fun run() = conexion.cortarSiEsDesconocida()
                }
                try {
                    if (cerrada || !admitida(socket.inetAddress)) {
                        ajenas++
                        continue
                    }
                    guardia.schedule(tope, saludoMs)
                    socket.soTimeout = saludoMs.toInt()
                    val canal = CanalDeFlujos(socket.getInputStream(), socket.getOutputStream(), maximoTrama)
                    return atender(canal, conexion::autenticar)
                } catch (e: Exception) {
                    // No era el móvil emparejado, habló otro protocolo, cortó, se quedó callado o falló a medias.
                    if (!conexion.autenticada) ajenas++
                } finally {
                    tope.cancel()
                    actual = null
                    cerrarSinRuido(socket)
                }
            }
            return null
        } finally {
            guardia.cancel()
        }
    }

    /** Deja de escuchar: cierra el puerto y la conexión que haya en marcha. [esperar] termina enseguida. */
    fun cerrar() {
        cerrada = true
        try {
            servidor.close()
        } catch (e: IOException) {
            // Ya estaba cerrado.
        }
        actual?.let(::cerrarSinRuido)
    }

    /** Una conexión aceptada: desconocida hasta que [autenticar]. Las dos decisiones se toman con el mismo candado. */
    private inner class Conexion(private val socket: Socket) {
        private var conocida = false

        val autenticada: Boolean
            @Synchronized get() = conocida

        /** El otro lado ya es el móvil emparejado: el tope del saludo deja de contar y vale la espera normal. */
        @Synchronized
        fun autenticar() {
            if (socket.isClosed) return
            try {
                socket.soTimeout = lecturaMs
            } catch (e: IOException) {
                return
            }
            conocida = true
        }

        @Synchronized
        fun cortarSiEsDesconocida() {
            if (!conocida) cerrarSinRuido(socket)
        }
    }

    private fun cerrarSinRuido(socket: Socket) {
        try {
            socket.close()
        } catch (e: IOException) {
            // Da igual: ya no se usa.
        }
    }

    override fun toString() = "EscuchaLocal(puerto=${servidor.localPort})"

    companion object {
        /** Lo más que dura un saludo entero. En la red de casa tarda centésimas; esto deja margen a un móvil lento. */
        const val SALUDO_MS = 5_000L

        /** Espera de cada lectura con el móvil ya autenticado. */
        const val LECTURA_MS = 20_000

        /** Conexiones sin autenticar que se aguantan en una espera antes de cerrar el puerto. */
        const val MAXIMO_AJENAS = 20
    }
}
