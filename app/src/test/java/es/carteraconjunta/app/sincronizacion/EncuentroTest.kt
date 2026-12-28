package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * Los dos móviles se buscan por Bluetooth y por la wifi a la vez, y las conexiones llegan en cualquier orden y en cada uno
 * cuando quieren: siempre acaban hablando por el mismo sitio, y basta con que vaya uno de los dos.
 */
class EncuentroTest {
    private val ambito = CoroutineScope(Dispatchers.Default)

    @After
    fun cerrar() = ambito.cancel()

    /** Un camino de mentira: al cabo de [ms], entrega el extremo [canal]; o falla al empezar, si no hay canal. */
    private class Busqueda(
        private val canal: CanalEnCola?,
        private val rol: Rol,
        private val ms: Long,
        private val conectado: CompletableDeferred<ConexionEstablecida>,
    ) : BusquedaDeMovil {
        @Volatile private var terminada = false
        override var seVioAlOtro = false
        override val ultimoCodigo: Int? = null

        override fun empezar() {
            if (canal == null) throw IOException("no se puede")
            thread {
                Thread.sleep(ms)
                if (terminada) return@thread
                seVioAlOtro = true
                conectado.complete(ConexionEstablecida(canal, rol))
            }
        }

        override fun dejarDeBuscar() = Unit
        override fun terminar() {
            terminada = true
            canal?.cerrar()
        }
    }

    private fun Encuentro.por(via: Via, canal: CanalEnCola?, rol: Rol, ms: Long, alNoPoder: () -> Unit = {}) {
        val conectado = CompletableDeferred<ConexionEstablecida>()
        buscarPor(via, Busqueda(canal, rol, ms, conectado), conectado) { alNoPoder() }
    }

    private fun esperar(e: Encuentro): Encontrado? = runBlocking { withTimeout(10_000) { e.elegida.await() } }

    @Test
    fun siempreAcabanHablandoPorElMismoSitio() {
        val azar = Random(7)
        repeat(60) {
            val (aBluetooth, bBluetooth) = CanalEnCola.par(1_000)
            val (aWifi, bWifi) = CanalEnCola.par(1_000)
            val manda = Encuentro(ambito)
            val responde = Encuentro(ambito)
            manda.por(Via.NEARBY, aBluetooth, Rol.INICIADOR, azar.nextLong(30))
            manda.por(Via.WIFI, aWifi, Rol.INICIADOR, azar.nextLong(30))
            responde.por(Via.NEARBY, bBluetooth, Rol.RESPONDEDOR, azar.nextLong(30))
            responde.por(Via.WIFI, bWifi, Rol.RESPONDEDOR, azar.nextLong(30))
            manda.yaEstan()
            responde.yaEstan()

            val a = esperar(manda)!!
            manda.quedarseCon(a.via)
            a.conexion.canal.enviar("hola".toByteArray())
            val b = esperar(responde)!!
            responde.quedarseCon(b.via)
            assertEquals(a.via, b.via)
            // El primer mensaje, el que ha servido para saber por dónde, no se pierde.
            assertArrayEquals("hola".toByteArray(), b.conexion.canal.recibir())
            b.conexion.canal.enviar("qué tal".toByteArray())
            assertArrayEquals("qué tal".toByteArray(), a.conexion.canal.recibir())
            manda.terminar()
            responde.terminar()
        }
    }

    @Test
    fun siUnCaminoNoVaSeUsaElOtroYSeDice() {
        val (a, _) = CanalEnCola.par(1_000)
        var noPudo = 0
        val e = Encuentro(ambito)
        e.por(Via.NEARBY, null, Rol.INICIADOR, 0) { noPudo++ }
        e.por(Via.WIFI, a, Rol.INICIADOR, 50)
        e.yaEstan()
        assertEquals(Via.WIFI, esperar(e)!!.via)
        assertEquals(1, noPudo)
    }

    /** Los servicios de Google pueden no contestar en minutos: dejarlo no espera a que lo hagan. */
    @Test
    fun dejarloNoEsperaAQueNearbyConteste() {
        val mudo = object : BusquedaDeMovil {
            override val seVioAlOtro = false
            override val ultimoCodigo: Int? = null
            override fun empezar() = Thread.sleep(60_000)
            override fun dejarDeBuscar() = Unit
            override fun terminar() = Unit
        }
        val trabajo = ambito.launch { coroutineScope { Encuentro(this).buscarPor(Via.NEARBY, mudo, CompletableDeferred()) { } } }
        Thread.sleep(200)
        runBlocking { withTimeout(5_000) { trabajo.cancelAndJoin() } }
    }

    @Test
    fun sinNingunCaminoNoSeEsperaMas() {
        val e = Encuentro(ambito)
        e.por(Via.NEARBY, null, Rol.INICIADOR, 0)
        e.yaEstan()
        assertNull(esperar(e))
        assertNull(esperar(Encuentro(ambito).also { it.yaEstan() }))
    }
}
