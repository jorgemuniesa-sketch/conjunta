package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** El saldo de cada día reconstruido hacia atrás, y lo que entra y sale de una cuenta en un mes. Datos inventados. */
class SaldoReconstruidoTest {

    private val hoy = LocalDate.parse("2026-10-03")

    private var n = 0

    private fun mov(fecha: String, centimos: Long) =
        Movimiento("cuenta", "m${n++}", LocalDate.parse(fecha), Dinero(centimos), "Inventado", null, OrigenMovimiento.BANCO, null, null, null)

    private fun SerieSaldo.el(fecha: String) = saldoEl(LocalDate.parse(fecha))

    /** Un historial que empieza mucho antes del periodo, para que la serie salga entera. */
    private val antiguo = mov("2026-01-15", 300_000)

    @Test
    fun elSaldoDeUnDiaEsElDeHoyMenosLoMovidoDespues() {
        val movimientos = listOf(
            antiguo,
            mov("2026-09-01", 100_000),
            mov("2026-09-28", -3_000),
            mov("2026-10-01", 20_000),
            mov("2026-10-03", -5_000),
        )
        val serie = SaldoReconstruido.serie(Dinero(100_000), hoy, movimientos, hoy)

        // Hoy, el saldo que da el banco: ya cuenta lo de hoy.
        assertEquals(Dinero(100_000), serie.el("2026-10-03"))
        // Ayer aún no habían salido los 50 € de hoy.
        assertEquals(Dinero(105_000), serie.el("2026-10-02"))
        // El día 1 ya había entrado lo del día 1; el 30 de septiembre, todavía no.
        assertEquals(Dinero(105_000), serie.el("2026-10-01"))
        assertEquals(Dinero(85_000), serie.el("2026-09-30"))
        assertEquals(Dinero(85_000), serie.el("2026-09-28"))
        assertEquals(Dinero(88_000), serie.el("2026-09-27"))
        assertEquals(Dinero(88_000), serie.el("2026-09-01"))
        assertEquals(Dinero(-12_000), serie.el("2026-08-31"))
    }

    @Test
    fun haceNoventaDiasUnPuntoPorDiaYLosDiasSinMovimientosRepitenElSaldo() {
        val movimientos = listOf(antiguo, mov("2026-08-10", -10_000), mov("2026-09-20", 4_000))
        val serie = SaldoReconstruido.serie(Dinero(50_000), hoy, movimientos, hoy)

        assertTrue(serie.completa)
        assertEquals(91, serie.dias.size)
        assertEquals(LocalDate.parse("2026-07-05"), serie.dias.first().fecha)
        assertEquals(hoy, serie.dias.last().fecha)
        // Sin huecos: cada punto es el día siguiente al anterior.
        serie.dias.zipWithNext().forEach { (a, b) -> assertEquals(a.fecha.plusDays(1), b.fecha) }
        // Entre un movimiento y el siguiente el saldo no cambia.
        assertEquals(setOf(Dinero(56_000)), serie.dias.filter { it.fecha < LocalDate.parse("2026-08-10") }.map { it.saldo }.toSet())
        assertEquals(setOf(Dinero(46_000)), serie.dias.filter { it.fecha >= LocalDate.parse("2026-08-10") && it.fecha < LocalDate.parse("2026-09-20") }.map { it.saldo }.toSet())
        assertEquals(setOf(Dinero(50_000)), serie.dias.filter { it.fecha >= LocalDate.parse("2026-09-20") }.map { it.saldo }.toSet())
    }

    @Test
    fun loQueCambiaElSaldoDeUnDiaAlSiguienteEsLoMovidoEseDia() {
        val movimientos = listOf(
            antiguo, mov("2026-07-06", -1_234), mov("2026-07-06", -66), mov("2026-08-01", 250_000), mov("2026-08-01", -80_000),
            mov("2026-09-15", -4_990), mov("2026-10-02", -1_050), mov("2026-10-03", 99),
        )
        val serie = SaldoReconstruido.serie(Dinero(321_000), hoy, movimientos, hoy)
        val porDia = movimientos.groupBy { it.fecha }.mapValues { (_, del) -> del.sumOf { it.importe.centimos } }

        serie.dias.zipWithNext().forEach { (ayer, dia) ->
            assertEquals("El ${dia.fecha}", porDia[dia.fecha] ?: 0L, dia.saldo.centimos - ayer.saldo.centimos)
        }
    }

    @Test
    fun unSaldoSinFechaODeUnaFechaQueNoHaLlegadoValeComoDeHoy() {
        val movimientos = listOf(antiguo, mov("2026-10-02", -2_500))
        val conFecha = SaldoReconstruido.serie(Dinero(10_000), hoy, movimientos, hoy)

        assertEquals(conFecha, SaldoReconstruido.serie(Dinero(10_000), null, movimientos, hoy))
        assertEquals(conFecha, SaldoReconstruido.serie(Dinero(10_000), hoy.plusDays(2), movimientos, hoy))
        assertEquals(Dinero(12_500), conFecha.el("2026-10-01"))
    }

    @Test
    fun siElSaldoEsDeUnDiaAnteriorLosDiasSiguientesSumanLoMovidoDespues() {
        val movimientos = listOf(antiguo, mov("2026-09-30", 20_000), mov("2026-10-02", -10_000))
        // El saldo guardado es del 30 de septiembre: no cuenta la salida del 2 de octubre.
        val serie = SaldoReconstruido.serie(Dinero(100_000), LocalDate.parse("2026-09-30"), movimientos, hoy)

        assertEquals(Dinero(80_000), serie.el("2026-09-29"))
        assertEquals(Dinero(100_000), serie.el("2026-09-30"))
        assertEquals(Dinero(100_000), serie.el("2026-10-01"))
        assertEquals(Dinero(90_000), serie.el("2026-10-02"))
        assertEquals(Dinero(90_000), serie.el("2026-10-03"))
        assertEquals(hoy, serie.dias.last().fecha)
    }

    @Test
    fun unSaldoAnteriorAlPeriodoSeLlevaHastaSuPrimerDiaConLoMovidoDesdeEntonces() {
        val movimientos = listOf(antiguo, mov("2026-04-01", 5_000), mov("2026-06-10", -1_000), mov("2026-07-05", 300), mov("2026-09-01", -2_000))
        // Saldo del 1 de mayo: después entran y salen 1.000, 300 y 2.000 céntimos; lo de abril ya estaba contado.
        val serie = SaldoReconstruido.serie(Dinero(40_000), LocalDate.parse("2026-05-01"), movimientos, hoy)

        assertTrue(serie.completa)
        assertEquals(Dinero(39_300), serie.el("2026-07-05"))
        assertEquals(Dinero(39_300), serie.el("2026-08-31"))
        assertEquals(Dinero(37_300), serie.el("2026-09-01"))
        assertEquals(Dinero(37_300), serie.el("2026-10-03"))
    }

    @Test
    fun siElHistorialGuardadoEmpiezaDespuesLaSerieEmpiezaEnSuPrimerMovimiento() {
        val movimientos = listOf(mov("2026-09-13", 150_000), mov("2026-09-20", -20_000))
        val serie = SaldoReconstruido.serie(Dinero(130_000), hoy, movimientos, hoy)

        // De antes del 13 de septiembre no hay nada guardado: no se pinta un saldo plano que no se conoce.
        assertFalse(serie.completa)
        assertEquals(LocalDate.parse("2026-09-13"), serie.dias.first().fecha)
        assertEquals(21, serie.dias.size)
        // El primer día ya cuenta su movimiento.
        assertEquals(Dinero(150_000), serie.el("2026-09-13"))
        assertEquals(Dinero(130_000), serie.el("2026-09-20"))
        assertNull(serie.el("2026-09-12"))
        assertNull(serie.el("2026-10-04"))
    }

    @Test
    fun conSoloLosMovimientosDelPeriodoBastaDecirCuandoEmpiezaElHistorial() {
        val delPeriodo = listOf(mov("2026-09-20", -20_000))
        val serie = SaldoReconstruido.serie(Dinero(130_000), hoy, delPeriodo, hoy, primerMovimiento = LocalDate.parse("2025-11-02"))

        assertTrue(serie.completa)
        assertEquals(91, serie.dias.size)
        assertEquals(Dinero(150_000), serie.dias.first().saldo)
    }

    @Test
    fun sinMovimientosGuardadosSoloSeConoceElSaldoDeHoy() {
        val serie = SaldoReconstruido.serie(Dinero(75_000), hoy.minusDays(1), emptyList(), hoy)

        assertEquals(listOf(SaldoDia(hoy, Dinero(75_000))), serie.dias)
        assertFalse(serie.completa)
    }

    @Test
    fun sinSaldoNoHaySerie() {
        val serie = SaldoReconstruido.serie(null, null, listOf(antiguo, mov("2026-10-01", -100)), hoy)

        assertTrue(serie.dias.isEmpty())
        assertNull(serie.el("2026-10-01"))
    }

    @Test
    fun unMovimientoConFechaPosteriorAHoyNoCuenta() {
        val movimientos = listOf(antiguo, mov("2026-10-02", -1_000), mov("2026-10-05", -99_999))
        val serie = SaldoReconstruido.serie(Dinero(10_000), hoy, movimientos, hoy)

        assertEquals(hoy, serie.dias.last().fecha)
        assertEquals(Dinero(10_000), serie.el("2026-10-03"))
        assertEquals(Dinero(11_000), serie.el("2026-10-01"))
    }

    @Test
    fun unSaldoNegativoTambienSeReconstruye() {
        val movimientos = listOf(antiguo, mov("2026-10-01", -30_000))
        val serie = SaldoReconstruido.serie(Dinero(-5_000), hoy, movimientos, hoy)

        assertEquals(Dinero(-5_000), serie.el("2026-10-01"))
        assertEquals(Dinero(25_000), serie.el("2026-09-30"))
    }

    @Test
    fun elPeriodoSePuedeAcortar() {
        val movimientos = listOf(antiguo, mov("2026-09-28", -3_000))
        val semana = SaldoReconstruido.serie(Dinero(10_000), hoy, movimientos, hoy, dias = 7)
        val soloHoy = SaldoReconstruido.serie(Dinero(10_000), hoy, movimientos, hoy, dias = 0)

        assertEquals(8, semana.dias.size)
        assertEquals(Dinero(13_000), semana.dias.first().saldo)
        assertEquals(listOf(SaldoDia(hoy, Dinero(10_000))), soloHoy.dias)
    }

    // ---- Lo que entra y sale en un mes ----

    @Test
    fun entradasYSalidasDelMesCuentanTodoLoQueSeMueveEnLaCuenta() {
        val movimientos = listOf(
            mov("2026-09-30", 999_999),
            mov("2026-10-01", 185_000),
            mov("2026-10-01", -85_000),
            mov("2026-10-02", -4_925),
            mov("2026-10-03", 289),
            mov("2026-11-01", -777),
        )
        val octubre = EntradasYSalidas.delMes(movimientos, YearMonth.of(2026, 10))

        assertEquals(Dinero(185_289), octubre.entradas)
        assertEquals(Dinero(89_925), octubre.salidas)
        assertEquals(Dinero(95_364), octubre.diferencia)
    }

    @Test
    fun laDiferenciaDelMesEsLoQueHaCambiadoElSaldo() {
        val movimientos = listOf(antiguo, mov("2026-09-12", -40_000), mov("2026-09-25", 150_000), mov("2026-09-30", -1_500), mov("2026-10-02", -9_000))
        val serie = SaldoReconstruido.serie(Dinero(200_000), hoy, movimientos, hoy)
        val septiembre = EntradasYSalidas.delMes(movimientos, YearMonth.of(2026, 9))

        assertEquals(serie.el("2026-09-30")!! - serie.el("2026-08-31")!!, septiembre.diferencia)
    }

    @Test
    fun unMesSinMovimientosNoTieneEntradasNiSalidas() {
        assertEquals(EntradasYSalidas(Dinero.CERO, Dinero.CERO), EntradasYSalidas.delMes(listOf(antiguo), YearMonth.of(2026, 10)))
    }
}
