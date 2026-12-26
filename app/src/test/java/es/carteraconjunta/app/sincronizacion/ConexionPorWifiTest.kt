package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.CanalDeFlujos
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Una wifi de casa de mentira: los anuncios van en memoria y las conexiones son sockets de verdad dentro del ordenador.
 * [ve] dice si un móvil ve los anuncios de otro (en las redes de verdad, a veces solo uno ve al otro).
 */
internal class RedDeMentira(private val ve: (quien: Int, otro: Int) -> Boolean = { _, _ -> true }) {
    private class Anuncio(val de: Int, val nombre: String, val puerto: Int)
    private class Busqueda(val de: Int, val alVer: (String, () -> InetSocketAddress?) -> Unit)

    private val anuncios = CopyOnWriteArrayList<Anuncio>()
    private val busquedas = CopyOnWriteArrayList<Busqueda>()
    private var moviles = 0

    /** Los puertos que se han abierto en la red. */
    val puertos = CopyOnWriteArrayList<ServerSocket>()

    /** Los nombres que se ven ahora en la red. */
    val nombres: List<String> get() = anuncios.map { it.nombre }

    fun movil(): RedDeCasa = object : RedDeCasa {
        private val yo = moviles++
        private val local = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

        override fun abrirPuerto() = ServerSocket(0, 1, local).also { puertos += it }
        override fun socket() = Socket()
        override fun admite(direccion: InetAddress) = direccion.isLoopbackAddress

        override fun anunciar(nombre: String, puerto: Int): Closeable {
            val a = Anuncio(yo, nombre, puerto)
            anuncios += a
            busquedas.forEach { avisar(it, a) }
            return Closeable { anuncios -= a }
        }

        override fun buscar(alVer: (String, () -> InetSocketAddress?) -> Unit): Closeable {
            val b = Busqueda(yo, alVer)
            busquedas += b
            anuncios.forEach { avisar(b, it) }
            return Closeable { busquedas -= b }
        }

        private fun avisar(b: Busqueda, a: Anuncio) {
            // También se ve el anuncio propio, como en NSD.
            if (a.de == b.de || ve(b.de, a.de)) b.alVer(a.nombre) { InetSocketAddress(local, a.puerto) }
        }
    }
}

class ConexionPorWifiTest {
    private val paquete = ConexionNearby.PAQUETE_PUBLICADO
    private val abiertas = CopyOnWriteArrayList<ConexionPorWifi>()

    @After
    fun cerrar() = abiertas.forEach { it.terminar() }

    private fun tocar(red: RedDeCasa, paquete: String = this.paquete): CompletableDeferred<ConexionEstablecida> {
        val conectado = CompletableDeferred<ConexionEstablecida>()
        ConexionPorWifi(red, paquete, conectado, esperaSegundoMs = 200, propios = mutableSetOf()).also { abiertas += it }.empezar()
        return conectado
    }

    private fun esperar(c: CompletableDeferred<ConexionEstablecida>) = runBlocking { withTimeout(10_000) { c.await() } }

    private fun seHablan(a: ConexionEstablecida, b: ConexionEstablecida) {
        assertEquals(setOf(Rol.INICIADOR, Rol.RESPONDEDOR), setOf(a.rol, b.rol))
        a.canal.enviar("hola".toByteArray())
        assertArrayEquals("hola".toByteArray(), b.canal.recibir())
        b.canal.enviar("qué tal".toByteArray())
        assertArrayEquals("qué tal".toByteArray(), a.canal.recibir())
    }

    @Test
    fun losDosSeEncuentranYSeHablanCadaVez() {
        // Muchas veces: los nombres son al azar, así que unas llama uno y otras el otro, y a veces casi a la vez.
        repeat(40) {
            val casa = RedDeMentira()
            val a = tocar(casa.movil())
            val b = tocar(casa.movil())
            seHablan(esperar(a), esperar(b))
            abiertas.forEach { it.terminar() }
            abiertas.clear()
            assertTrue("queda un puerto abierto", casa.puertos.all { it.isClosed })
            assertTrue("queda un anuncio", casa.nombres.isEmpty())
        }
    }

    @Test
    fun bastaConQueUnoVeaAlOtro() {
        for (quienVe in 0..1) repeat(6) {
            val casa = RedDeMentira { quien, _ -> quien == quienVe }
            val a = tocar(casa.movil())
            val b = tocar(casa.movil())
            seHablan(esperar(a), esperar(b))
        }
    }

    @Test
    fun soloSeEncuentraASiMismoOALaVersionDePruebasYNoConecta() {
        val casa = RedDeMentira()
        val a = tocar(casa.movil())
        val pruebas = tocar(casa.movil(), "$paquete.prueba")
        Thread.sleep(700)
        assertFalse(a.isCompleted)
        assertFalse(pruebas.isCompleted)
        assertTrue(abiertas.none { it.seVioAlOtro })
        assertNotEquals(ConexionPorWifi.prefijo(paquete), ConexionPorWifi.prefijo("$paquete.prueba"))
    }

    @Test
    fun unDesconocidoQueLlamaAlPuertoNoEstorba() {
        val casa = RedDeMentira()
        val a = tocar(casa.movil())
        val puerto = casa.puertos.single().localPort
        Socket(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), puerto).use { s ->
            val canal = CanalDeFlujos(s.getInputStream(), s.getOutputStream())
            canal.enviar("GET / HTTP/1.1".toByteArray())
            assertTrue(runCatching { canal.recibir() }.exceptionOrNull() is IOException)
        }
        assertFalse(a.isCompleted)
        val b = tocar(casa.movil())
        seHablan(esperar(a), esperar(b))
    }

    @Test
    fun alCortarUnoElOtroSeEnteraEnseguida() {
        val casa = RedDeMentira()
        val a = tocar(casa.movil())
        val b = tocar(casa.movil())
        val (ca, cb) = esperar(a) to esperar(b)
        var fallo: Throwable? = null
        val hilo = thread { fallo = runCatching { cb.canal.recibir() }.exceptionOrNull() }
        ca.canal.cerrar()
        hilo.join(5_000)
        assertTrue(fallo is IOException)
    }
}
