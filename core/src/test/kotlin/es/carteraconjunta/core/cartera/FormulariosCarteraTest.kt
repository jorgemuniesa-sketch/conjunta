package es.carteraconjunta.core.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class FormulariosCarteraTest {

    @Test
    fun fondoValidoNormalizado() {
        val r = FormularioFondo.validar(" ie00b4l5y983 ", "eunl.xetra", " iShares Core MSCI World ", Indice.WORLD, "0,20")
        val f = (r as Resultado.Valido).valor
        assertEquals("IE00B4L5Y983", f.isin)
        assertEquals("EUNL", f.ticker)
        assertEquals("iShares Core MSCI World", f.nombre)
        assertEquals(BigDecimal("0.20"), f.ter)
    }

    @Test
    fun fondoConErroresPorCampo() {
        val r = FormularioFondo.validar("IE00B4L5Y984", "EU NL", "", Indice.OTRO, "abc") as Resultado.Errores
        assertEquals(setOf("isin", "ticker", "nombre", "ter"), r.porCampo.keys)
    }

    @Test
    fun terVacioEsNull() {
        val r = FormularioFondo.validar("IE00B4L5Y983", "EUNL", "World", Indice.WORLD, "") as Resultado.Valido
        assertNull(r.valor.ter)
    }

    @Test
    fun planValido() {
        val r = FormularioPlan.validar("p", Persona.P1, "IE00B4L5Y983", "25,50", 2, "1/10/2026", "") as Resultado.Valido
        assertEquals(Dinero(2550), r.valor.importe)
        assertEquals(LocalDate.of(2026, 10, 1), r.valor.inicio)
        assertNull(r.valor.fin)
    }

    @Test
    fun planConErrores() {
        val r = FormularioPlan.validar("p", Persona.P1, null, "0", 8, "31/02/2026", "1/1/2020") as Resultado.Errores
        assertEquals(setOf("isin", "importe", "dia", "inicio"), r.porCampo.keys)
        val r2 = FormularioPlan.validar("p", Persona.P1, "X", "10,123", 1, "2/10/2026", "1/10/2026") as Resultado.Errores
        assertEquals(setOf("importe", "fin"), r2.porCampo.keys)
    }

    @Test
    fun planDeCualquierDia() {
        val r = FormularioPlan.validar("p", Persona.P1, "IE00B4L5Y983", "30", 0, "1/10/2026", "") as Resultado.Valido
        assertEquals(0, r.valor.diaSemana)
        assertEquals(8, FormularioPlan.OPCIONES_DIA.size)
        assertEquals(7, FormularioPlan.indiceDia(0))
        assertEquals(0, FormularioPlan.diaDeIndice(7))
        assertEquals(2, FormularioPlan.diaDeIndice(FormularioPlan.indiceDia(2)))
        assertEquals("cualquier día", FormularioPlan.nombreDia(0))
        assertEquals("martes", FormularioPlan.nombreDia(2))
        assertEquals("los martes", FormularioPlan.cuando(2))
        assertEquals("una vez por semana", FormularioPlan.cuando(0))
        assertTrue(FormularioPlan.validar("p", Persona.P1, "IE00B4L5Y983", "30", -1, "1/10/2026", "") is Resultado.Errores)
    }

    @Test
    fun participacionesValidas() {
        val r = FormularioParticipaciones.validar(Persona.P2, "IE00B4L5Y983", "12,345678", "98,76", "30/09/2026")
        val p = (r as Resultado.Valido).valor
        assertEquals(BigDecimal("12.345678"), p.participaciones)
        assertEquals(BigDecimal("98.76"), p.precioMedio)
        assertTrue(r.valor.persona == Persona.P2)
    }

    @Test
    fun fechasEscritas() {
        assertEquals(LocalDate.of(2026, 10, 2), Fechas.parsearCorta("2/10/2026"))
        assertEquals(LocalDate.of(2026, 10, 2), Fechas.parsearCorta("02-10-2026"))
        assertNull(Fechas.parsearCorta("2026-10-02"))
        assertNull(Fechas.parsearCorta("30/02/2026"))
    }
}
