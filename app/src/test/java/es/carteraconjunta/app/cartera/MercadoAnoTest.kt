package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Mercado
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Del 1 al 4 de enero el último cierre de la bolsa aún es del 30 de diciembre: el periodo «Este año» es el año que acaba
 * de cerrarse y tiene que llamarse por su número. Precios inventados.
 */
class MercadoAnoTest {

    private val isin = "IE00B4L5Y983"
    private fun d(texto: String) = LocalDate.parse(texto)

    private val precios = HistoricoPrecios(
        listOf("2025-12-30" to "100", "2026-06-30" to "104", "2026-12-30" to "110", "2027-01-04" to "111")
            .map { (dia, p) -> Precio(isin, d(dia), BigDecimal(p), FuentePrecio.EODHD) },
    )
    private val partida = listOf(Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("90"), d("2025-12-30"), OrigenParticipaciones.MANUAL))

    private fun ano(hasta: String) =
        Mercado.calcular(PeriodoMercado.ANO_EN_CURSO, setOf(Persona.P1), partida, emptyList(), emptyList(), precios, d(hasta))!!

    @Test
    fun hastaElPrimerCierreDeEneroElAnoEsElPasadoYSeDice() {
        val dos = ano("2026-12-30")
        assertEquals(d("2025-12-30"), dos.desde)
        assertEquals(BigDecimal("10.00"), dos.rentabilidad)
        for (hoy in listOf("2027-01-01", "2027-01-02", "2027-01-04")) assertEquals(hoy, 2026, TextosMercado.anoPasado(dos.hasta, d(hoy)))
        // El 31 de diciembre la bolsa ya no abre, pero sigue siendo este año.
        assertNull(TextosMercado.anoPasado(dos.hasta, d("2026-12-31")))
    }

    @Test
    fun conElPrimerCierreDeEneroVuelveASerEsteAno() {
        val cuatro = ano("2027-01-04")
        assertEquals(d("2026-12-30"), cuatro.desde)
        assertEquals(BigDecimal("0.91"), cuatro.rentabilidad)
        assertNull(TextosMercado.anoPasado(cuatro.hasta, d("2027-01-04")))
    }
}
