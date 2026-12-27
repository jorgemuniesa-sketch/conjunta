package es.carteraconjunta.app.ui

import es.carteraconjunta.app.ui.componentes.anchosDeTira
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que mide cada trozo de una `Tira`: su parte del total, pero nunca menos de lo que pide su nombre. */
class AnchosDeTiraTest {

    @Test
    fun siCabenLosNombresCadaTrozoEsSuParte() {
        assertEquals(listOf(500, 300, 200), anchosDeTira(listOf(0.5f, 0.3f, 0.2f), listOf(100, 100, 100), 1000))
    }

    @Test
    fun unTrozoPequenoSeEnsanchaParaSuNombreYLoPonenLosDemas() {
        val anchos = anchosDeTira(listOf(0.6f, 0.3f, 0.1f), listOf(80, 80, 190), 1000)
        assertEquals(190, anchos[2])
        // Lo que queda se reparte como antes: el doble el primero que el segundo.
        assertEquals(540, anchos[0])
        assertEquals(270, anchos[1])
    }

    @Test
    fun ensancharUnoPuedeDejarCortoAOtro() {
        val anchos = anchosDeTira(listOf(0.5f, 0.21f, 0.2f, 0.09f), listOf(100, 200, 200, 300), 1000)
        assertEquals(1000, anchos.sum())
        listOf(100, 200, 200, 300).forEachIndexed { i, minimo -> assertTrue("$i: ${anchos[i]}", anchos[i] >= minimo) }
    }

    @Test
    fun siNiLosNombresCabenSeRepartenSegunLoQuePidenYSumanElTotal() {
        val anchos = anchosDeTira(listOf(0.9f, 0.05f, 0.05f), listOf(400, 400, 800), 1000)
        assertEquals(listOf(250, 250, 500), anchos)
        assertEquals(1000, anchosDeTira(listOf(0f, 0f), listOf(10, 10), 1000).sum())
    }
}
