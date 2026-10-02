package es.carteraconjunta.core.cartera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsinTest {

    @Test
    fun aceptaIsinReales() {
        // ISIN públicos de ETF conocidos (iShares Core MSCI World, Vanguard FTSE All-World, iShares Core S&P 500).
        assertTrue(Isin.esValido("IE00B4L5Y983"))
        assertTrue(Isin.esValido("IE00B3RBWM25"))
        assertTrue(Isin.esValido("IE00B5BMR087"))
        // Ejemplos clásicos de la norma.
        assertTrue(Isin.esValido("US0378331005"))
        assertTrue(Isin.esValido("ES0113900J37"))
    }

    @Test
    fun normalizaEspaciosYMinusculas() {
        assertTrue(Isin.esValido(" ie00 b4l5 y983 "))
        assertEquals("IE00B4L5Y983", Isin.normalizar(" ie00 b4l5 y983 "))
    }

    @Test
    fun rechazaDigitoDeControlFormatoYLongitud() {
        assertFalse(Isin.esValido("IE00B4L5Y984"))
        assertFalse(Isin.esValido("US0378331006"))
        assertFalse(Isin.esValido("1E00B4L5Y983"))
        assertFalse(Isin.esValido("IE00B4L5Y98"))
        assertFalse(Isin.esValido("IE00B4L5Y98X"))
        assertFalse(Isin.esValido(""))
    }
}
