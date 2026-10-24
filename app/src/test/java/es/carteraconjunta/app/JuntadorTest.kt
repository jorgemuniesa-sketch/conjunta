package es.carteraconjunta.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El juntador de `AppConjunta.alCambiarMovimientos`: las peticiones seguidas hacen una sola pasada, la que llega durante
 * una pasada tiene la suya después, nunca hay dos a la vez y un fallo no para las siguientes. Con tiempo virtual.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JuntadorTest {

    @Test
    fun dosPeticionesSeguidasHacenUnaSolaPasada() = runTest {
        var pasadas = 0
        val juntador = Juntador(this, ESPERA) { pasadas++ }

        val una = juntador.pedir()
        advanceTimeBy(ESPERA / 2)
        val otra = juntador.pedir()
        assertSame(una, otra)
        advanceUntilIdle()

        assertEquals(1, pasadas)
        assertTrue(una.isCompleted)
        assertNull(una.getCompletionExceptionOrNull())
    }

    @Test
    fun laQueLlegaDuranteUnaPasadaNoSePierde() = runTest {
        val leido = mutableListOf<Int>()
        var datos = 1
        val soltar = CompletableDeferred<Unit>()
        val juntador = Juntador(this, ESPERA) {
            leido += datos
            if (leido.size == 1) soltar.await()
        }

        val primera = juntador.pedir()
        advanceTimeBy(ESPERA + 1)
        runCurrent()
        // La primera pasada ya ha leído y sigue en marcha: lo que cambia ahora no lo ha visto.
        assertEquals(listOf(1), leido)
        datos = 2
        val segunda = juntador.pedir()
        assertNotSame(primera, segunda)
        soltar.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(1, 2), leido)
        assertTrue(primera.isCompleted && segunda.isCompleted)
    }

    @Test
    fun nuncaHayDosPasadasALaVez() = runTest {
        var enCurso = 0
        var maximo = 0
        var pasadas = 0
        val juntador = Juntador(this, ESPERA) {
            enCurso++
            pasadas++
            maximo = maxOf(maximo, enCurso)
            delay(1_000)
            enCurso--
        }
        // Una petición cada 250 ms durante 2,5 s: con pasadas de 1 s, se juntan en unas pocas.
        repeat(10) {
            juntador.pedir()
            advanceTimeBy(250)
        }
        advanceUntilIdle()
        assertEquals(1, maximo)
        assertTrue("Hubo $pasadas pasadas", pasadas in 2..3)
    }

    @Test
    fun unFalloLlegaAQuienLaPidioYLaSiguienteSeHaceIgual() = runTest {
        var pasadas = 0
        val juntador = Juntador(this, ESPERA) {
            pasadas++
            if (pasadas == 1) throw IllegalStateException("fallo inventado")
        }

        val fallida = juntador.pedir()
        advanceUntilIdle()
        assertTrue(fallida.getCompletionExceptionOrNull() is IllegalStateException)

        val buena = juntador.pedir()
        advanceUntilIdle()
        assertEquals(2, pasadas)
        assertTrue(buena.isCompleted)
        assertNull(buena.getCompletionExceptionOrNull())
    }

    @Test
    fun estaQuietoSinNadaPedidoNiTrabajando() = runTest {
        val soltar = CompletableDeferred<Unit>()
        val juntador = Juntador(this, ESPERA) { soltar.await() }
        assertTrue(juntador.quieto())
        juntador.pedir()
        assertTrue(!juntador.quieto())
        advanceTimeBy(ESPERA + 1)
        runCurrent()
        // Trabajando.
        assertTrue(!juntador.quieto())
        soltar.complete(Unit)
        runCurrent()
        // Ya no trabaja aunque el bucle siga en su última espera.
        assertTrue(juntador.quieto())
        advanceUntilIdle()
        assertTrue(juntador.quieto())
    }

    private companion object {
        const val ESPERA = 300L
    }
}
