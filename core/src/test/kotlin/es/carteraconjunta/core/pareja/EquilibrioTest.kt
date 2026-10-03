package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EquilibrioTest {

    private fun equilibrio(p1: Long, p2: Long, porcentajeP1: Int = 50) =
        Equilibrio.calcular(mapOf(Persona.P1 to Dinero(p1), Persona.P2 to Dinero(p2)), Reparto(porcentajeP1))

    // ---- Reparto ----

    @Test
    fun elRepartoVaDeDiezEnDiezEntreDiezYNoventa() {
        assertEquals(50, Reparto.A_PARTES_IGUALES.de(Persona.P1))
        assertEquals(50, Reparto.A_PARTES_IGUALES.de(Persona.P2))
        assertTrue(Reparto.A_PARTES_IGUALES.aPartesIguales)
        assertEquals(70, Reparto(70).de(Persona.P1))
        assertEquals(30, Reparto(70).de(Persona.P2))
        assertFalse(Reparto(70).aPartesIguales)
        listOf(0, 5, 55, 100, -10).forEach { malo ->
            assertThrows(IllegalArgumentException::class.java) { Reparto(malo) }
        }
    }

    @Test
    fun elRepartoSubeYBajaUnPasoYSeParaEnLosTopes() {
        assertEquals(Reparto(60), Reparto(50).mas(Persona.P1))
        assertEquals(Reparto(40), Reparto(50).mas(Persona.P2))
        assertEquals(Reparto(90), Reparto(80).mas(Persona.P1))
        assertNull(Reparto(90).mas(Persona.P1))
        assertNull(Reparto(10).mas(Persona.P2))
    }

    @Test
    fun unRepartoGuardadoQueNoValeEsAPartesIguales() {
        assertEquals(Reparto(30), Reparto.deGuardado(30))
        assertEquals(Reparto.A_PARTES_IGUALES, Reparto.deGuardado(null))
        assertEquals(Reparto.A_PARTES_IGUALES, Reparto.deGuardado(33))
        assertEquals(Reparto.A_PARTES_IGUALES, Reparto.deGuardado(100))
    }

    // ---- A partes iguales ----

    @Test
    fun aPartesIgualesLaDiferenciaEsLoQueSobraYLoQueFalta() {
        val e = equilibrio(85_000, 80_000)
        assertEquals(Persona.P1, e.delante)
        assertEquals(Persona.P2, e.detras)
        assertEquals(Dinero(5_000), e.deMas)
        assertEquals(Dinero(5_000), e.falta)
        assertEquals(Dinero(5_000), e.de(Persona.P1))
        assertEquals(Dinero(-5_000), e.de(Persona.P2))
        assertFalse(e.aLaPar)

        val alReves = equilibrio(10_000, 22_001)
        assertEquals(Persona.P2, alReves.delante)
        assertEquals(Dinero(12_001), alReves.deMas)
        assertEquals(Dinero(12_001), alReves.falta)
    }

    @Test
    fun conLoMismoVanALaPar() {
        val e = equilibrio(80_000, 80_000)
        assertTrue(e.aLaPar)
        assertNull(e.delante)
        assertNull(e.detras)
        assertEquals(Dinero.CERO, e.deMas)
        assertEquals(Dinero.CERO, e.falta)
        assertEquals(Dinero.CERO, e.de(Persona.P1))
        assertEquals(Dinero.CERO, e.de(Persona.P2))
    }

    @Test
    fun sinAportacionesVanALaPar() {
        assertTrue(equilibrio(0, 0).aLaPar)
        assertTrue(Equilibrio.calcular(emptyMap(), Reparto(70)).aLaPar)
    }

    @Test
    fun siSoloPoneUnaPersonaALaOtraLeFaltaTodo() {
        val e = equilibrio(0, 60_000)
        assertEquals(Persona.P2, e.delante)
        assertEquals(Dinero(60_000), e.deMas)
        assertEquals(Dinero(60_000), e.falta)
    }

    @Test
    fun unCentimoDeDiferenciaYaNoEsIrALaPar() {
        val e = equilibrio(80_001, 80_000)
        assertEquals(Persona.P1, e.delante)
        assertEquals(Dinero(1), e.deMas)
    }

    // ---- Reparto 70/30 ----

    @Test
    fun conSetentaTreintaVanALaParEnEsaProporcion() {
        assertTrue(equilibrio(70_000, 30_000, 70).aLaPar)
        assertTrue(equilibrio(30_000, 70_000, 30).aLaPar)
        assertTrue(equilibrio(7, 3, 70).aLaPar)
    }

    @Test
    fun conSetentaTreintaLoQueSobraYLoQueFaltaSonCifrasDistintas() {
        // Ana pone el 70 %. Con 850 € suyos a Luis le tocan 364,29 €; con los 300 € de Luis, a Ana le tocaban 700 €.
        val e = equilibrio(85_000, 30_000, 70)
        assertEquals(Persona.P1, e.delante)
        assertEquals(Dinero(15_000), e.deMas)
        assertEquals(Dinero(6_429), e.falta)
        assertEquals(Dinero(15_000), e.de(Persona.P1))
        assertEquals(Dinero(-6_429), e.de(Persona.P2))

        // Y al revés: con 400 € de Luis a Ana le tocan 933,33 €; con los 700 € de Ana, a Luis le tocaban 300 €.
        val luisDelante = equilibrio(70_000, 40_000, 70)
        assertEquals(Persona.P2, luisDelante.delante)
        assertEquals(Dinero(10_000), luisDelante.deMas)
        assertEquals(Dinero(23_333), luisDelante.falta)
    }

    @Test
    fun ponerLoMismoNoEsIrALaParConSetentaTreinta() {
        val e = equilibrio(50_000, 50_000, 70)
        assertEquals(Persona.P2, e.delante)
        // Con 500 € de Ana a Luis le tocaban 214,29 €; con 500 € de Luis a Ana le tocan 1.166,67 €.
        assertEquals(Dinero(28_571), e.deMas)
        assertEquals(Dinero(66_667), e.falta)
    }

    @Test
    fun loQueNoLlegaAUnCentimoEsIrALaPar() {
        // 1.000,00 € y 428,57 €: la proporción exacta de 70/30 sería 428,571… €.
        assertTrue(equilibrio(100_000, 42_857, 70).aLaPar)
        // Con un céntimo más de Luis, a Ana le faltan dos; con uno menos, a Luis le falta uno.
        val unoMas = equilibrio(100_000, 42_858, 70)
        assertEquals(Persona.P2, unoMas.delante)
        assertEquals(Dinero(2), unoMas.falta)
        val unoMenos = equilibrio(100_000, 42_856, 70)
        assertEquals(Persona.P1, unoMenos.delante)
        assertEquals(Dinero(1), unoMenos.falta)
    }

    @Test
    fun conUnRepartoMuyDesigualUnosCentimosQueNoMuevenLaOtraCifraSonIrALaPar() {
        // Ana pone el 10 %: con 1,01 € suyos a Luis le tocan 9,09 €. Luis lleva 9,08 €: le falta un céntimo, pero a
        // Ana no le sobra ninguno (con 9,08 € de Luis le tocaba 1,01 €).
        assertTrue(equilibrio(101, 908, 10).aLaPar)
        val e = equilibrio(101, 904, 10)
        assertEquals(Persona.P1, e.delante)
        assertEquals(Dinero(1), e.deMas)
        assertEquals(Dinero(5), e.falta)
    }

    @Test
    fun aguantaImportesGrandes() {
        assertTrue(equilibrio(90_000_000_000, 10_000_000_000, 90).aLaPar)
        val grande = equilibrio(90_000_000_001, 10_000_000_000, 10)
        assertEquals(Persona.P1, grande.delante)
        // A Luis le toca nueve veces lo de Ana.
        assertEquals(Dinero(800_000_000_009), grande.falta)
    }
}
