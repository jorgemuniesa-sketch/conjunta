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
        assertEquals(BigDecimal("50"), p(" 50 € "))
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
    fun formatea() {
        assertEquals("1.234,5", Decimales.formatear(BigDecimal("1234.50")))
        assertEquals("1.000", Decimales.formatear(BigDecimal("1E+3")))
        assertEquals("-0,123456", Decimales.formatear(BigDecimal("-0.123456")))
        assertEquals("12", Decimales.formatear(BigDecimal("12.000")))
    }
}
