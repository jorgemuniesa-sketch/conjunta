package es.carteraconjunta.core.seguridad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliticaBloqueoTest {

    private val minuto = 60_000L

    @Test
    fun empiezaBloqueada() {
        assertTrue(PoliticaBloqueo().bloqueada)
    }

    @Test
    fun volverAntesDeCincoMinutosNoBloquea() {
        val p = PoliticaBloqueo().apply { alDesbloquear() }
        p.alSalir(10 * minuto)
        p.alVolver(14 * minuto)
        assertFalse(p.bloqueada)
    }

    @Test
    fun volverDespuesDeCincoMinutosBloquea() {
        val p = PoliticaBloqueo().apply { alDesbloquear() }
        p.alSalir(10 * minuto)
        p.alVolver(15 * minuto + 1)
        assertTrue(p.bloqueada)
    }

    @Test
    fun unRelojQueRetrocedeBloquea() {
        val p = PoliticaBloqueo().apply { alDesbloquear() }
        p.alSalir(10 * minuto)
        p.alVolver(1 * minuto)
        assertTrue(p.bloqueada)
    }

    @Test
    fun salirSinHaberDesbloqueadoNoDesbloquea() {
        val p = PoliticaBloqueo()
        p.alSalir(0)
        p.alVolver(1)
        assertTrue(p.bloqueada)
    }
}
