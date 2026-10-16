package es.carteraconjunta.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class DecimalesTest {

    private fun p(t: String) = Decimales.parsear(t)

    @Test
    fun formatoEspanol() {
        assertEquals(BigDecimal("1234.56"), p("1.234,56"))
        assertEquals(BigDecimal("12.5"), p("12,5"))
        assertEquals(BigDecimal("1234567"), p("1.234.567"))
        assertEquals(BigDecimal("-0.05"), p("-0,05"))
        assertEquals(BigDecimal("50"), p(" 50\u00A0€ "))
        assertEquals(BigDecimal("0.07"), p("0,07%"))
    }

    @Test
    fun puntoDecimal() {
        assertEquals(BigDecimal("12.5"), p("12.5"))
        assertEquals(BigDecimal("1.234"), p("1.234"))
        assertEquals(BigDecimal("0.123456"), p("0.123456"))
    }

    @Test
    fun rechazaLoQueNoEsUnNumero() {
        assertNull(p(""))
        assertNull(p("abc"))
        assertNull(p("1,2,3"))
        assertNull(p("12.34,5.6"))
        assertNull(p("1.23,45"))
        assertNull(p("1.2.3"))
    }

    @Test
    fun aceptaLoQueSeCopiaDeLaApp() {
        // La app pone un espacio que no se parte entre la cifra y el € o el % (U+00A0); se lee igual que uno normal.
        assertEquals(BigDecimal("15794.70"), p(Dinero(1_579_470).formatear()))
        assertEquals(BigDecimal("-0.05"), p(Dinero(-5).formatear()))
        assertEquals(BigDecimal("15794.70"), p("15.794,70\u0020€"))
        assertEquals(BigDecimal("15794.70"), p("15.794,70\u202F€"))
        assertEquals(BigDecimal("12.5"), p("12,5\u00A0%"))
        assertEquals(BigDecimal("1234.56"), p("\u00A01.234,56\u00A0"))
    }

    @Test
    fun formatea() {
        assertEquals("1.234,5", Decimales.formatear(BigDecimal("1234.50")))
        assertEquals("1.000", Decimales.formatear(BigDecimal("1E+3")))
        assertEquals("-0,123456", Decimales.formatear(BigDecimal("-0.123456")))
        assertEquals("12", Decimales.formatear(BigDecimal("12.000")))
    }
}
