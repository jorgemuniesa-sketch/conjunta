package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.euros
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** Cifras inventadas y hechas a mano. */
class CosteAnualTest {

    private val otro = "LU0000000001"
    private val ter = mapOf(WORLD to BigDecimal("0.20"), SP500 to BigDecimal("0.07"))

    @Test
    fun unEtfCuestaSuTerPorLoQueValeLaPosicion() {
        // 10.000 € al 0,20 % son 20 € al año.
        assertEquals(euros("20.00"), CosteAnual.deEtf(euros("10000"), BigDecimal("0.20")))
        // 16.580,43 € × 0,20 % = 33,16086 €.
        assertEquals(euros("33.16"), CosteAnual.deEtf(euros("16580.43"), BigDecimal("0.20")))
        assertEquals(Dinero.CERO, CosteAnual.deEtf(euros("5000"), BigDecimal.ZERO))
    }

    @Test
    fun laMitadDeUnCentimoSeRedondeaHaciaArribaComoElDinero() {
        // 100 € al 0,125 % son 0,125 €.
        assertEquals(euros("0.13"), CosteAnual.deEtf(euros("100"), BigDecimal("0.125")))
        // 12.078,60 € × 0,07 % = 8,45502 €.
        assertEquals(euros("8.46"), CosteAnual.deEtf(euros("12078.60"), BigDecimal("0.07")))
    }

    @Test
    fun sinTerNoHayCosteQueDar() {
        assertNull(CosteAnual.deEtf(euros("10000"), null))
    }

    @Test
    fun laCarteraSumaLosEtfYaRedondeadosYPonderaElTerPorElValor() {
        val coste = CosteAnual.deCartera(listOf(WORLD to euros("16580.43"), SP500 to euros("12078.60"))) { ter[it] }
        assertEquals(
            listOf(
                CosteEtf(WORLD, euros("16580.43"), BigDecimal("0.20"), euros("33.16")),
                CosteEtf(SP500, euros("12078.60"), BigDecimal("0.07"), euros("8.46")),
            ),
            coste.etfs,
        )
        // 33,16 + 8,46: la suma de las filas, no el total redondeado de nuevo (41,61588 daría lo mismo aquí).
        assertEquals(euros("41.62"), coste.alAno)
        // (16.580,43 × 0,20 + 12.078,60 × 0,07) / 28.659,03 = 0,14521 %.
        assertEquals(BigDecimal("0.15"), coste.terMedio)
        assertEquals(emptyList<String>(), coste.sinTer)
    }

    @Test
    fun elTotalCuadraConLasFilasAunqueElRedondeoDeCadaUnaSeAcumule() {
        // Tres posiciones de 12,50 € al 0,20 %: 0,025 € cada una, que son 0,03 €. Juntas serían 0,075 € (0,08 €).
        val coste = CosteAnual.deCartera(listOf("A" to euros("12.50"), "B" to euros("12.50"), "C" to euros("12.50"))) { BigDecimal("0.20") }
        assertEquals(listOf("0.03", "0.03", "0.03").map { euros(it) }, coste.etfs.map { it.alAno })
        assertEquals(euros("0.09"), coste.alAno)
        assertEquals(BigDecimal("0.20"), coste.terMedio)
    }

    @Test
    fun unEtfSinTerNoCuentaNiEnElCosteNiEnLaMedia() {
        val coste = CosteAnual.deCartera(listOf(WORLD to euros("10000"), otro to euros("90000"))) { ter[it] }
        assertEquals(euros("20.00"), coste.alAno)
        assertEquals(BigDecimal("0.20"), coste.terMedio)
        assertEquals(listOf(otro), coste.sinTer)
        assertNull(coste.etfs.single { it.isin == otro }.alAno)
    }

    @Test
    fun lasPosicionesQueNoValenNadaNoSalen() {
        val coste = CosteAnual.deCartera(listOf(WORLD to Dinero.CERO, SP500 to euros("1000"))) { ter[it] }
        assertEquals(listOf(SP500), coste.etfs.map { it.isin })
        assertEquals(euros("0.70"), coste.alAno)
        assertEquals(BigDecimal("0.07"), coste.terMedio)
    }

    @Test
    fun sinNingunTerNoHayMedia() {
        val coste = CosteAnual.deCartera(listOf(otro to euros("1000"))) { null }
        assertEquals(Dinero.CERO, coste.alAno)
        assertNull(coste.terMedio)
        assertEquals(listOf(otro), coste.sinTer)
        val vacia = CosteAnual.deCartera(emptyList()) { null }
        assertEquals(Dinero.CERO, vacia.alAno)
        assertNull(vacia.terMedio)
    }
}
