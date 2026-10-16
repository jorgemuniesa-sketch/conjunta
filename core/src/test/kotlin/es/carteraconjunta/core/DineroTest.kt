package es.carteraconjunta.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class DineroTest {

    @Test
    fun formateaEnEspanol() {
        assertEquals("0,00\u00A0€", Dinero(0).formatear())
        assertEquals("0,05\u00A0€", Dinero(5).formatear())
        assertEquals("-0,05\u00A0€", Dinero(-5).formatear())
        assertEquals("999,99\u00A0€", Dinero(99_999).formatear())
        assertEquals("1.234,56\u00A0€", Dinero(123_456).formatear())
        assertEquals("-1.234.567,89\u00A0€", Dinero(-123_456_789).formatear())
    }

    @Test
    fun elEuroNuncaQuedaSoloEnUnaLinea() {
        // «hacen falta 15.794,70 €.»: con un espacio normal, el € puede bajar solo a la línea siguiente.
        val texto = Dinero(1_579_470).formatear()
        assertEquals("15.794,70\u00A0€", texto)
        assertEquals(false, ' ' in texto)
    }

    @Test
    fun convierteDesdeEurosRedondeandoMitadHaciaArriba() {
        assertEquals(Dinero(1235), Dinero.deEuros("12.345"))
        assertEquals(Dinero(1234), Dinero.deEuros("12.344"))
        assertEquals(Dinero(-1235), Dinero.deEuros("-12.345"))
        assertEquals(Dinero(100), Dinero.deEuros(BigDecimal.ONE))
        assertEquals(BigDecimal("12.34"), Dinero(1234).aEuros())
    }

    @Test
    fun sumaYRestaSinPerderCentimos() {
        val importes = List(10) { Dinero.deEuros("0.10") }
        assertEquals(Dinero(100), importes.suma())
        assertEquals(Dinero(-50), Dinero(50) - Dinero(100))
        assertEquals(Dinero(-50), -Dinero(50))
    }

    @Test
    fun desbordamientoFallaEnVezDeDarCifrasFalsas() {
        assertThrows(ArithmeticException::class.java) { Dinero(Long.MAX_VALUE) + Dinero(1) }
    }
}
