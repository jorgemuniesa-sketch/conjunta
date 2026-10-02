package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Datos de prueba inventados. */
class RecurrentesTest {

    private val hoy = LocalDate.parse("2026-09-20")

    @Test
    fun detectaUnaSuscripcionMensualConProximoCobroYCosteAnual() {
        val gastos = listOf(
            D.mov("2026-06-15", -1_299, Categoria.SUSCRIPCIONES, "STREAMFLIX.COM 1111"),
            D.mov("2026-07-15", -1_299, Categoria.SUSCRIPCIONES, "STREAMFLIX.COM 2222"),
            D.mov("2026-08-16", -1_399, Categoria.SUSCRIPCIONES, "STREAMFLIX.COM 3333"),
            D.mov("2026-09-15", -1_399, Categoria.SUSCRIPCIONES, "STREAMFLIX.COM 4444"),
            // Compra suelta del mismo comercio con otro importe: no es parte de la serie.
            D.mov("2026-08-02", -4_500, Categoria.COMPRAS, "STREAMFLIX.COM 5555"),
        )
        val r = Recurrentes.detectar(gastos, hoy).single()
        assertEquals("streamflix", r.clave)
        assertEquals(Dinero(1_399), r.importe)
        assertEquals(4, r.cobros)
        assertEquals(LocalDate.parse("2026-09-15"), r.ultimoCobro)
        assertEquals(LocalDate.parse("2026-10-15"), r.proximoCobro)
        assertEquals(Dinero(16_788), r.costeAnual)
        assertEquals(Categoria.SUSCRIPCIONES, r.categoria)
        assertTrue(r.cadaDias in 29..32)
    }

    @Test
    fun noEsRecurrenteConMenosDeTresMesesNiConImportesDispares() {
        val dosMeses = listOf(
            D.mov("2026-08-01", -999, texto = "Gimnasio Inventado"),
            D.mov("2026-09-01", -999, texto = "Gimnasio Inventado"),
        )
        val dispares = listOf(
            D.mov("2026-06-03", -2_000, texto = "Super Inventado"),
            D.mov("2026-07-03", -6_000, texto = "Super Inventado"),
            D.mov("2026-08-03", -12_000, texto = "Super Inventado"),
            D.mov("2026-09-03", -3_500, texto = "Super Inventado"),
        )
        assertTrue(Recurrentes.detectar(dosMeses + dispares, hoy).isEmpty())
    }

    @Test
    fun noEsRecurrenteSiSeCobraCadaSemanaOSiYaNoSeCobra() {
        val semanal = (0L..10L).map { D.mov(LocalDate.parse("2026-07-06").plusWeeks(it).toString(), -500, texto = "Cafeteria Inventada") }
        val cancelada = listOf(
            D.mov("2026-03-10", -799, texto = "Musica Inventada"),
            D.mov("2026-04-10", -799, texto = "Musica Inventada"),
            D.mov("2026-05-10", -799, texto = "Musica Inventada"),
        )
        assertTrue(Recurrentes.detectar(semanal + cancelada, hoy).isEmpty())
    }

    @Test
    fun toleraUnMesSinCobroYSeparaPorCuenta() {
        val gastos = listOf(
            D.mov("2026-03-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-04-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-05-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-06-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-08-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-09-05", -3_000, texto = "Seguro Inventado"),
            D.mov("2026-07-05", -3_000, texto = "Seguro Inventado", cuenta = D.P1),
        )
        val r = Recurrentes.detectar(gastos, hoy).single()
        assertEquals(D.CONJUNTA.id, r.cuentaId)
        assertEquals(6, r.cobros)
        assertEquals(LocalDate.parse("2026-10-05"), r.proximoCobro)
    }

    @Test
    fun proximoCobroSaltaLosMesesYaPasadosYRespetaFinDeMes() {
        assertEquals(LocalDate.parse("2026-09-30"), Recurrentes.proximo(LocalDate.parse("2026-07-31"), hoy))
        assertEquals(LocalDate.parse("2026-09-20"), Recurrentes.proximo(LocalDate.parse("2026-08-20"), hoy))
    }
}
