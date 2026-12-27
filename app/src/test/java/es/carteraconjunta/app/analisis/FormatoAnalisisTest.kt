package es.carteraconjunta.app.analisis

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.YearMonth

class FormatoAnalisisTest {

    @Test
    fun mesYEurosEnEspanol() {
        assertEquals("Septiembre 2026", FormatoAnalisis.mes(YearMonth.of(2026, 9)))
        assertEquals("1.235\u00A0€", FormatoAnalisis.eurosRedondos(Dinero(123_450)))
        assertEquals("-12\u00A0€", FormatoAnalisis.eurosRedondos(Dinero(-1_150)))
        assertEquals("0\u00A0€", FormatoAnalisis.eurosRedondos(Dinero.CERO))
        // Lo que redondearía a cero va al céntimo: «Lleváis gastados 0 €» no sería verdad.
        assertEquals("0,30\u00A0€", FormatoAnalisis.eurosRedondos(Dinero(30)))
        assertEquals("-0,49\u00A0€", FormatoAnalisis.eurosRedondos(Dinero(-49)))
        assertEquals("1\u00A0€", FormatoAnalisis.eurosRedondos(Dinero(50)))
    }

    @Test
    fun loQueEntraYSaleLlevaSuSigno() {
        // Como «Este mes»: los ingresos del resumen con «+» (antes «1.053 €» en verde, sin signo).
        assertEquals("+1.053\u00A0€", FormatoAnalisis.eurosRedondosConSigno(Dinero(105_289)))
        assertEquals("-2.486\u00A0€", FormatoAnalisis.eurosRedondosConSigno(Dinero(-248_567)))
        // Lo que redondea a cero ni entra ni sale: sin signo.
        assertEquals("0\u00A0€", FormatoAnalisis.eurosRedondosConSigno(Dinero(40)))
        assertEquals("0\u00A0€", FormatoAnalisis.eurosRedondosConSigno(Dinero.CERO))
    }

    @Test
    fun porcentajesYDiferenciasConSigno() {
        assertEquals("+12,5\u00A0%", FormatoAnalisis.porcentajeConSigno(BigDecimal("12.5")))
        assertEquals("-3,0\u00A0%", FormatoAnalisis.porcentajeConSigno(BigDecimal("-3.0")))
        assertEquals("0,0\u00A0%", FormatoAnalisis.porcentajeConSigno(BigDecimal("0.0")))
        assertEquals("+12,30\u00A0€", FormatoAnalisis.conSigno(Dinero(1_230)))
        assertEquals("-5,00\u00A0€", FormatoAnalisis.conSigno(Dinero(-500)))
    }

    @Test
    fun tonoYFraccion() {
        // Gastar más es peor; ahorrar más es mejor.
        assertEquals(-1, FormatoAnalisis.tono(Dinero(100), masEsMejor = false))
        assertEquals(1, FormatoAnalisis.tono(Dinero(-100), masEsMejor = false))
        assertEquals(1, FormatoAnalisis.tono(Dinero(100), masEsMejor = true))
        assertEquals(0, FormatoAnalisis.tono(Dinero.CERO, masEsMejor = true))
        assertEquals(0.5f, FormatoAnalisis.fraccion(Dinero(50), Dinero(100)), 0.0001f)
        assertEquals(0f, FormatoAnalisis.fraccion(Dinero(50), Dinero.CERO), 0.0001f)
        assertEquals(1f, FormatoAnalisis.fraccion(Dinero(500), Dinero(100)), 0.0001f)
    }
}
