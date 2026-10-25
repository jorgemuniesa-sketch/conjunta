package es.carteraconjunta.app.ui.graficos

import es.carteraconjunta.app.bancos.EnlaceBanco
import es.carteraconjunta.app.ui.componentes.textoVariacion
import es.carteraconjunta.app.ui.componentes.textoConCentimos
import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class FormatoTest {

    @Test
    fun `un eje estrecho no repite la misma marca`() {
        // De 4.500 € a 4.600 € de 25 en 25: «4,5 mil €» saldría tres veces.
        assertEquals(
            listOf("4.500 €", "4.525 €", "4.550 €", "4.575 €", "4.600 €"),
            Formato.eje(listOf(450_000L, 452_500L, 455_000L, 457_500L, 460_000L)),
        )
        // Si las cortas ya se distinguen, se quedan.
        assertEquals(listOf("0 €", "2 mil €", "4 mil €"), Formato.eje(listOf(0L, 200_000L, 400_000L)))
    }

    @Test
    fun `importes cortos de los ejes`() {
        assertEquals("0\u00A0€", Formato.compacto(Dinero.CERO))
        assertEquals("850\u00A0€", Formato.compacto(Dinero(85_000)))
        assertEquals("1\u00A0€", Formato.compacto(Dinero(50)))
        assertEquals("1\u00A0mil\u00A0€", Formato.compacto(Dinero(99_960)))
        assertEquals("1,2\u00A0mil\u00A0€", Formato.compacto(Dinero(123_456)))
        assertEquals("3\u00A0mil\u00A0€", Formato.compacto(Dinero(300_000)))
        assertEquals("10\u00A0mil\u00A0€", Formato.compacto(Dinero(999_999)))
        assertEquals("45,1\u00A0mil\u00A0€", Formato.compacto(Dinero(4_512_345)))
        assertEquals("42,5\u00A0mil\u00A0€", Formato.compacto(Dinero(4_250_000)))
        assertEquals("45\u00A0mil\u00A0€", Formato.compacto(Dinero(4_500_000)))
        assertEquals("1\u00A0M€", Formato.compacto(Dinero(99_999_000)))
        assertEquals("1\u00A0M€", Formato.compacto(Dinero(99_999_999)))
        assertEquals("1,25\u00A0M€", Formato.compacto(Dinero(125_000_000)))
        assertEquals("-1,5\u00A0mil\u00A0€", Formato.compacto(Dinero(-150_000)))
    }

    @Test
    fun `porcentajes, meses y fechas a la espanola`() {
        assertEquals("12,5\u00A0%", Formato.porcentaje(BigDecimal("12.46")))
        assertEquals("5,0\u00A0%", Formato.porcentaje(BigDecimal("5.00")))
        assertEquals("-0,3\u00A0%", Formato.porcentaje(BigDecimal("-0.25")))
        assertEquals("sept", Formato.mesCorto(YearMonth.of(2026, 9)))
        assertEquals("octubre de 2026", Formato.mesLargo(YearMonth.of(2026, 10)))
        assertEquals("2\u00A0oct 2026", Formato.fecha(LocalDate.of(2026, 10, 2)))
        assertEquals("2\u00A0oct", Formato.fechaCorta(LocalDate.of(2026, 10, 2)))
        assertEquals("Viernes, 2 de octubre", Formato.dia(LocalDate.of(2026, 10, 2)))
    }

    @Test
    fun `sin el ano solo si es de este ano`() {
        val hoy = LocalDate.of(2026, 10, 16)
        assertEquals("2\u00A0oct", Formato.fecha(LocalDate.of(2026, 10, 2), hoy))
        assertEquals("9\u00A0oct 2025", Formato.fecha(LocalDate.of(2025, 10, 9), hoy))
    }

    @Test
    fun `ninguna unidad queda separada de su cifra`() {
        // Con un espacio normal, «hacen falta 15.794,70 €.» deja el € solo en la línea siguiente con la letra grande.
        val textos = listOf(
            Dinero(1_579_470).formatear(), Formato.porcentaje(BigDecimal("12.5")), Formato.compacto(Dinero(123_456)),
            Formato.compacto(Dinero(125_000_000)), Formato.compacto(Dinero(85_000)),
        )
        textos.forEach { assertFalse(it, ' ' in it) }
    }

    @Test
    fun `los centimos de un importe con el espacio que no se parte siguen yendo pequenos`() {
        val texto = textoConCentimos(Dinero(1_579_470).formatear())
        assertEquals("15.794,70\u00A0€", texto.text)
        assertEquals(1, texto.spanStyles.size)
        assertEquals(",70\u00A0€", texto.text.substring(texto.spanStyles[0].start, texto.spanStyles[0].end))
    }

    @Test
    fun `variacion con signo explicito`() {
        assertEquals("+1.234,56\u00A0€ · +5,2\u00A0%", textoVariacion(Dinero(123_456), BigDecimal("5.23")))
        assertEquals("-12,00\u00A0€ · -1,0\u00A0%", textoVariacion(Dinero(-1_200), BigDecimal("-1.00")))
        assertEquals("0,00\u00A0€", textoVariacion(Dinero.CERO, null))
    }

    @Test
    fun `solo se abren enlaces https con servidor`() {
        assertTrue(EnlaceBanco.esSeguro("https://tilisy.enablebanking.com/ais/start?sessionid=abc"))
        assertTrue(EnlaceBanco.esSeguro("  HTTPS://banco.example/auth  "))
        assertFalse(EnlaceBanco.esSeguro("http://banco.example/auth"))
        assertFalse(EnlaceBanco.esSeguro("intent://algo#Intent;scheme=x;end"))
        assertFalse(EnlaceBanco.esSeguro("javascript:alert(1)"))
        assertFalse(EnlaceBanco.esSeguro("file:///sdcard/x.html"))
        assertFalse(EnlaceBanco.esSeguro("https:///sin-servidor"))
        assertFalse(EnlaceBanco.esSeguro("no es una url"))
    }
}
