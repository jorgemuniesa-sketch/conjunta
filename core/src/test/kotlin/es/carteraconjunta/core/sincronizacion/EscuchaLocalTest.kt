package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * La escucha de la wifi con sockets de verdad, en la propia máquina y sin salir a ninguna red. El móvil B escucha y el
 * A se conecta; los «desconocidos» son conexiones que no saben la clave. Datos inventados.
 */
class EscuchaLocalTest {

    private val idA = "movil-a"
    private val idB = "movil-b"
    private val clave = ClaveEmparejamiento.de(ByteArray(32) { (it * 7).toByte() })
    private val otraClave = ClaveEmparejamiento.de(ByteArray(32) { (it * 11 + 3).toByte() })
    private val a = DatosEnMemoria()
    private val b = DatosEnMemoria()
    private val servidor = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val hilos = Executors.newCachedThreadPool()
    private val abiertos = mutableListOf<Socket>()

    @After
    fun cerrar() {
        abiertos.forEach { it.close() }
        servidor.close()
        hilos.shutdownNow()
    }

    private fun plan(clave: String, t: Long) = Registro("plans", clave, t, idA, false, buildJsonObject { put("valor", "50 EUR") })

    /** B atiende el puerto durante [ms] como en la app: una sincronización como respondedor por cada conexión. */
    private fun escuchar(escucha: EscuchaLocal, ms: Long = 15_000, datos: DatosSincronizacion = b): Future<ResultadoSincronizacion?> =
        hilos.submit(
            Callable {
                escucha.esperar(System.currentTimeMillis() + ms) { canal, autenticada ->
                    Sincronizacion(datos, idB, alAutenticar = autenticada).comoRespondedor(canal) { if (it == idA) clave else null }
                }
            },
        )

    private fun conectar(): Socket =
        Socket(servidor.inetAddress, servidor.localPort).also {
            it.soTimeout = 10_000
            abiertos += it
        }

    /** A se conecta y sincroniza como en la app. */
    private fun sincronizarA(id: String = idA, conClave: ClaveEmparejamiento = clave): ResultadoSincronizacion {
        val s = conectar()
        return Sincronizacion(a, id).comoIniciador(CanalDeFlujos(s.getInputStream(), s.getOutputStream())) { conClave }
    }

    /** Milisegundos hasta que el otro lado corta la conexión de [s]; -1 si en 10 segundos no la ha cortado. */
    private fun hastaElCorte(s: Socket): Long {
        val inicio = System.currentTimeMillis()
        try {
            while (true) if (s.getInputStream().read() < 0) break
        } catch (e: SocketTimeoutException) {
            return -1
        } catch (e: IOException) {
            // Cortada de golpe: también vale.
        }
        return System.currentTimeMillis() - inicio
    }

    private fun mensaje(s: Socket, datos: ByteArray) {
        val salida = DataOutputStream(s.getOutputStream())
        salida.writeInt(datos.size)
        salida.write(datos)
        salida.flush()
    }

    @Test
    fun elMovilEmparejadoSincronizaPorElPuerto() {
        a.poner(plan("p1", 100))
        val escucha = EscuchaLocal(servidor)
        val enB = escuchar(escucha)
        val enA = sincronizarA()
        val resultado = enB.get(15, TimeUnit.SECONDS)
        assertNotNull(resultado)
        assertEquals(1, enA.enviados)
        assertEquals(1, resultado!!.recibidos)
        assertEquals(a.registros, b.registros)
        assertEquals(0, escucha.ajenas)
    }

    @Test
    fun unDesconocidoCalladoSeCortaAlAcabarElSaludoYElEmparejadoEntraDespues() {
        a.poner(plan("p1", 100))
        val escucha = EscuchaLocal(servidor, saludoMs = 1_500)
        val enB = escuchar(escucha)
        // Se conecta y no dice nada: ocupa la escucha lo que dura el tope del saludo, no más.
        val tardo = hastaElCorte(conectar())
        assertTrue("Tardó $tardo ms en cortarse", tardo in 1_000..6_000)
        // El móvil emparejado, que llega después, entra.
        sincronizarA()
        assertNotNull(enB.get(15, TimeUnit.SECONDS))
        assertEquals(a.registros, b.registros)
        assertEquals(1, escucha.ajenas)
    }

    @Test
    fun quienVaGoteandoBytesNoAlargaElSaludo() {
        val escucha = EscuchaLocal(servidor, saludoMs = 1_200)
        val enB = escuchar(escucha)
        val lento = conectar()
        // Anuncia un mensaje de 2.000 bytes y manda uno cada 100 ms: cada lectura recibe algo, pero el saludo no acaba.
        val goteo = hilos.submit {
            try {
                val salida = DataOutputStream(lento.getOutputStream())
                salida.writeInt(2_000)
                salida.flush()
                repeat(200) {
                    salida.write('{'.code)
                    salida.flush()
                    Thread.sleep(100)
                }
            } catch (e: IOException) {
                // Lo esperado: el otro lado cortó.
            } catch (e: InterruptedException) {
                // Fin de la prueba.
            }
        }
        val tardo = hastaElCorte(lento)
        assertTrue("Tardó $tardo ms en cortarse", tardo in 800..6_000)
        goteo.get(10, TimeUnit.SECONDS)
        escucha.cerrar()
        assertNull(enB.get(5, TimeUnit.SECONDS))
        assertEquals(1, escucha.ajenas)
        assertTrue(b.registros.isEmpty())
    }

    @Test
    fun unSaludoQueNoValeSeCierraEnElActoYSeSigueEsperandoAlEmparejado() {
        a.poner(plan("p1", 100))
        val escucha = EscuchaLocal(servidor)
        val enB = escuchar(escucha)

        // Algo que no es el protocolo.
        val basura = conectar()
        mensaje(basura, "GET / HTTP/1.1".toByteArray())
        // Un mensaje que anuncia un tamaño imposible.
        val gigante = conectar()
        DataOutputStream(gigante.getOutputStream()).apply { writeInt(Int.MAX_VALUE); flush() }
        for (s in listOf(basura, gigante)) {
            val tardo = hastaElCorte(s)
            assertTrue("Tardó $tardo ms en cortarse", tardo in 0 until EscuchaLocal.SALUDO_MS)
        }
        // Otro móvil con la app, que no es el emparejado, y uno que dice ser el emparejado pero no tiene la clave.
        assertTrue(runCatching { sincronizarA(id = "movil-c") }.exceptionOrNull() is ErrorSincronizacion.OtroMovilDesconocido)
        assertTrue(runCatching { sincronizarA(conClave = otraClave) }.exceptionOrNull() is ErrorSincronizacion.AutenticacionFallida)
        assertTrue(b.registros.isEmpty())

        // El emparejado entra después de todos ellos.
        sincronizarA()
        assertNotNull(enB.get(15, TimeUnit.SECONDS))
        assertEquals(a.registros, b.registros)
        assertEquals(4, escucha.ajenas)
    }

    @Test
    fun trasDemasiadasConexionesAjenasDejaDeEscuchar() {
        val escucha = EscuchaLocal(servidor, maximoAjenas = 3)
        val inicio = System.currentTimeMillis()
        val enB = escuchar(escucha, ms = 60_000)
        repeat(3) { mensaje(conectar(), "no es un saludo".toByteArray()) }
        assertNull(enB.get(15, TimeUnit.SECONDS))
        assertTrue(System.currentTimeMillis() - inicio < 15_000)
        assertEquals(3, escucha.ajenas)
    }

    @Test
    fun unaDireccionQueNoEsDeLaRedLocalSeCierraSinLeerNada() {
        val atendidas = AtomicInteger()
        val escucha = EscuchaLocal(servidor, maximoAjenas = 1)
        val enB = hilos.submit(
            Callable {
                escucha.esperar(System.currentTimeMillis() + 15_000, admitida = { false }) { _, _ -> atendidas.incrementAndGet() }
            },
        )
        val tardo = hastaElCorte(conectar())
        assertTrue("Tardó $tardo ms en cortarse", tardo in 0 until EscuchaLocal.SALUDO_MS)
        assertNull(enB.get(5, TimeUnit.SECONDS))
        assertEquals(0, atendidas.get())
    }

    @Test
    fun unaSincronizacionLargaNoSeCortaPorElTopeDelSaludo() {
        a.poner(plan("p1", 100))
        // Ya autenticado, B tarda más que el tope del saludo en preparar lo suyo.
        val lento = object : DatosSincronizacion by b {
            override fun marcaDeAgua(idOtro: String): MarcaDeAgua {
                Thread.sleep(2_500)
                return b.marcaDeAgua(idOtro)
            }
        }
        val escucha = EscuchaLocal(servidor, saludoMs = 1_500)
        val enB = escuchar(escucha, datos = lento)
        sincronizarA()
        assertNotNull(enB.get(15, TimeUnit.SECONDS))
        assertEquals(a.registros, b.registros)
        assertEquals(0, escucha.ajenas)
    }

    @Test
    fun sinNadieTerminaAlAcabarLaVentanaYCerrarCortaLaEspera() {
        val inicio = System.currentTimeMillis()
        assertNull(escuchar(EscuchaLocal(servidor), ms = 300).get(5, TimeUnit.SECONDS))
        assertTrue(System.currentTimeMillis() - inicio in 250..4_000)
        // Una ventana ya pasada no llega a aceptar nada.
        assertNull(escuchar(EscuchaLocal(servidor), ms = -1).get(5, TimeUnit.SECONDS))

        val escucha = EscuchaLocal(servidor)
        val enB = escuchar(escucha, ms = 60_000)
        Thread.sleep(200)
        escucha.cerrar()
        assertNull(enB.get(5, TimeUnit.SECONDS))
        assertTrue(servidor.isClosed)
        assertFalse(escucha.toString().contains(idB))
    }
}
