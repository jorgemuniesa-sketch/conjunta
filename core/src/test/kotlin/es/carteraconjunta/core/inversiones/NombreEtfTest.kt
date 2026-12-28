package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los nombres que pone Trade Republic frente a los de los ETF, que son públicos. */
class NombreEtfTest {

    private fun etf(isin: String, nombre: String) = Fondo(isin, "X", nombre, Indice.OTRO, null)

    private val sp = etf("IE00B5BMR087", "iShares Core S&P 500 UCITS ETF USD (Acc)")
    private val world = etf("IE000BI8OT95", "Amundi Core MSCI World UCITS ETF Acc")
    private val small = etf("IE00BF4RFH31", "iShares MSCI World Small Cap UCITS ETF USD (Acc)")
    private val sri = etf("IE00BYX2JD69", "iShares MSCI World SRI UCITS ETF EUR (Acc)")
    private val europa = etf("LU0908500753", "Amundi Core STOXX Europe 600 UCITS ETF Acc")
    private val em = etf("IE00BKM4GZ66", "iShares Core MSCI EM IMI UCITS ETF USD (Acc)")
    private val uno = listOf(sp, world, small)
    private val otra = listOf(sri, europa, em)

    private fun leer(nombre: String, suyos: List<Fondo>): String? = ConceptoInversion.etf(
        mov("m", "2027-01-04", "-25.00", descripcion = "Plan de inversión · $nombre"), uno + otra, suyos,
    )?.isin

    @Test
    fun cadaNombreDeTradeRepublicVaASuEtf() {
        assertEquals(sp.isin, leer("Core S&P 500 USD (Acc)", uno))
        // La clave: el nombre de Amundi no dice la moneda y Trade Republic sí.
        assertEquals(world.isin, leer("Core MSCI World USD (Acc)", uno))
        assertEquals(small.isin, leer("MSCI World Small Cap USD (Acc)", uno))
        assertEquals(sri.isin, leer("MSCI World SRI EUR (Acc)", otra))
        assertEquals(europa.isin, leer("Core Stoxx Europe 600 EUR (Acc)", otra))
        assertEquals(europa.isin, leer("STOXX Europe 600", otra))
        assertEquals(em.isin, leer("Core MSCI EM IMI USD (Acc)", otra))
        assertEquals(em.isin, leer("Core MSCI Emerging Markets IMI", otra))
    }

    @Test
    fun loQueCambiaElEtfNoSeConfunde() {
        // «MSCI World» a secas no es el de empresas pequeñas aunque sea el único World de la persona.
        assertNull(leer("MSCI World USD (Acc)", listOf(small)))
        // Uno acumula y el otro reparte, o van en monedas distintas.
        assertNull(leer("Core S&P 500 USD (Dist)", listOf(sp)))
        assertNull(leer("MSCI World SRI USD (Acc)", listOf(sri)))
        // Otra gestora.
        assertNull(leer("Vanguard S&P 500 USD (Acc)", listOf(sp)))
        // Un índice que nadie tiene.
        assertNull(leer("FTSE All-World USD (Acc)", uno))
    }

    @Test
    fun unEtfDeLaOtraPersonaValeSiElNombreEsElSuyo() {
        // Quien no lo tenía empieza uno que ya está en Cartera: se reconoce si no sobra nada en el nombre.
        assertEquals(em.isin, leer("Core MSCI EM IMI USD (Acc)", uno))
        // Con dudas no: «MSCI World» no es el SRI de la otra.
        assertNull(leer("MSCI World EUR (Acc)", listOf(sp)))
    }

    @Test
    fun otroMercadoSoloSiEsClaro() {
        fun otro(nombre: String, fondo: Fondo) = NombreEtf.esOtroMercado(listOf(NombreEtf.palabras(nombre)), fondo)
        assertTrue(otro("Core MSCI EM IMI USD (Acc)", world))
        assertTrue(otro("MSCI World Small Cap USD (Acc)", world))
        assertTrue(otro("FTSE All-World USD (Acc)", world))
        assertFalse(otro("Core MSCI World USD (Acc)", world))
        // Un nombre que no dice el mercado no contradice a nadie.
        assertFalse(otro("Global Clean Energy", world))
        assertFalse(otro("Core MSCI World", etf("IE00B4L5Y983", "El de siempre")))
    }
}
