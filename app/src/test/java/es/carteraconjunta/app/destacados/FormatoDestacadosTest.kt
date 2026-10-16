package es.carteraconjunta.app.destacados

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class FormatoDestacadosTest {

    @Test
    fun elConceptoSeLeeYSinConceptoNoHayNombre() {
        assertEquals("Electrica Inventada Recibo Luz", FormatoDestacados.concepto("ELECTRICA INVENTADA RECIBO LUZ"))
        assertEquals("Muebles Inventados", FormatoDestacados.concepto("COMPRA TARJ. 1111 MUEBLES INVENTADOS"))
        assertNull(FormatoDestacados.concepto(""))
        assertNull(FormatoDestacados.concepto("  0915 "))
    }

    @Test
    fun losPorcentajesSeDicenEnterosYSinSigno() {
        assertEquals(36, FormatoDestacados.enteros(BigDecimal("36.1")))
        assertEquals(22, FormatoDestacados.enteros(BigDecimal("-21.6")))
        assertEquals(13, FormatoDestacados.enteros(BigDecimal("12.5")))
        assertEquals(0, FormatoDestacados.enteros(BigDecimal("0.4")))
    }

    @Test
    fun importesConYSinSigno() {
        assertEquals(Dinero(12_040), FormatoDestacados.sinSigno(Dinero(-12_040)))
        assertEquals(Dinero(12_040), FormatoDestacados.sinSigno(Dinero(12_040)))
        assertEquals("+850,00\u00A0€", FormatoDestacados.conSigno(Dinero(85_000)))
        assertEquals("-200,00\u00A0€", FormatoDestacados.conSigno(Dinero(-20_000)))
        assertEquals("0,00\u00A0€", FormatoDestacados.conSigno(Dinero.CERO))
    }

    @Test
    fun mesesYDias() {
        assertEquals("Septiembre", FormatoDestacados.mes(YearMonth.of(2026, 9)))
        // El 3 de octubre de 2026 es sábado.
        assertEquals("sáb", FormatoDestacados.diaCorto(LocalDate.of(2026, 10, 3)))
        assertEquals("miércoles", FormatoDestacados.diaDeLaSemana(LocalDate.of(2026, 10, 7)))
    }

    @Test
    fun laCuentaSeLlamaPorSuAliasSuNombreOSuBanco() {
        fun cuenta(alias: String?, nombre: String, banco: String) = Cuenta(
            "c", banco, "ES", nombre, null, "EUR", Titular.CONJUNTA, Persona.P1, alias, null, null, null, EstadoCuenta.ACTIVA, null, "hash",
        )
        assertEquals("La de casa", FormatoDestacados.cuenta(cuenta("La de casa", "Cuenta inventada", "Banco Inventado")))
        assertEquals("Cuenta inventada", FormatoDestacados.cuenta(cuenta(" ", "Cuenta inventada", "Banco Inventado")))
        assertEquals("Banco Inventado", FormatoDestacados.cuenta(cuenta(null, "", "Banco Inventado")))
        assertNull(FormatoDestacados.cuenta(null))
    }
}
