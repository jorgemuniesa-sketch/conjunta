package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Casa
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

private val NOMBRES = listOf("ALAMO", "BREZO", "CEDRO", "ENCINA", "FRESNO", "HAYA")

class DiaADiaTest {

    private val hoy = LocalDate.parse("2026-10-15")
    private val octubre = YearMonth.of(2026, 10)
    private val previos = listOf("2026-04", "2026-05", "2026-06", "2026-07", "2026-08", "2026-09")

    /** El alquiler, el día 1 de cada mes: un recibo de 800 €. */
    private val alquiler = Casa.cadaMes(Casa.CONJUNTA, previos + "2026-10", 1, -80_000, "ALQUILER PISO INVENTADO", Categoria.VIVIENDA)

    /**
     * En cada mes previo, una compra el día 5 (100, 120, 110, 90, 130 y 100 €) y otra el 20 (200, 210, 190, 220, 180 y
     * 200 €). A día 15, lo habitual es la mediana de las primeras: 105 €; en el mes entero, la de las sumas: 305 €. Cada
     * mes en un comercio distinto, para que ninguno parezca un recibo.
     */
    private val antes = previos.zip(listOf(10_000L to 20_000L, 12_000L to 21_000L, 11_000L to 19_000L, 9_000L to 22_000L, 13_000L to 18_000L, 10_000L to 20_000L))
        .flatMapIndexed { i, (mes, importes) ->
            listOf(
                Casa.mov(Casa.ANA, "$mes-05", -importes.first, "SUPER ${NOMBRES[i]}", Categoria.SUPERMERCADO),
                Casa.mov(Casa.ANA, "$mes-20", -importes.second, "RESTAURANTE ${NOMBRES[i]}", Categoria.RESTAURANTES),
            )
        }

    /** En octubre: 100 € el día 3 y 150 € el 12. */
    private val ahora = listOf(
        Casa.mov(Casa.ANA, "2026-10-03", -10_000, "SUPER ROBLE", Categoria.SUPERMERCADO),
        Casa.mov(Casa.ANA, "2026-10-12", -15_000, "RESTAURANTE OLMO", Categoria.RESTAURANTES),
    )

    private val todos = alquiler + antes + ahora

    private fun dia(movs: List<Movimiento> = todos, presupuestos: List<Presupuesto> = emptyList(), mes: YearMonth = octubre, dia: LocalDate = hoy) =
        DiaADia.calcular(movs, Casa.CUENTAS, Vista.TOTAL, mes, dia, ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, dia).recibos, emptySet(), presupuestos)

    @Test
    fun esElGastoDelMesSinLosRecibosFrenteALoHabitualAEstasAlturas() {
        val d = dia()
        assertEquals(Dinero(25_000), d.gastado)
        assertEquals(Dinero(80_000), d.recibos)
        assertEquals(1, d.cargosDeRecibos)
        assertEquals(Dinero(10_500), d.habitualHastaHoy)
        assertEquals(Dinero(30_500), d.habitualDelMes)
        assertEquals(6, d.mesesPrevios)
        assertEquals(Dinero(14_500), d.frenteALoHabitual)
        // Sin presupuesto se mide contra lo habitual en un mes: quedan 55 € para 17 días (hoy incluido), 3,23 € al día.
        assertFalse(d.conPresupuesto)
        assertEquals(Dinero(30_500), d.limite)
        assertEquals(Dinero(5_500), d.restante)
        assertEquals(17, d.diasRestantes)
        assertEquals(Dinero(323), d.ritmoDiario)
        assertEquals(81, d.porcentaje)
        assertEquals(EstadoPresupuesto.AMBAR, d.estado)
        // El gasto del mes según Totales es el del día a día más los recibos.
        assertEquals(Analisis.resumen(todos, Casa.CUENTAS, Vista.TOTAL, octubre).totales.gastos, d.gastado + d.recibos)
    }

    @Test
    fun conSuPresupuestoSeMideContraElPresupuesto() {
        val p = Presupuesto(Presupuestos.id(Vista.TOTAL, null, YearMonth.of(2026, 9), diaADia = true), Vista.TOTAL, null, Dinero(40_000), YearMonth.of(2026, 9), diaADia = true)
        val total = Presupuesto(Presupuestos.id(Vista.TOTAL, null, octubre), Vista.TOTAL, null, Dinero(150_000), octubre)
        val d = dia(presupuestos = listOf(p, total))
        assertTrue(d.conPresupuesto)
        assertEquals(p, d.presupuesto)
        assertEquals(Dinero(15_000), d.restante)
        // 150 € entre 17 días: 8,82 € al día.
        assertEquals(Dinero(882), d.ritmoDiario)
        assertEquals(62, d.porcentaje)
        assertEquals(EstadoPresupuesto.VERDE, d.estado)
        // Pasarse deja el ritmo en cero y la barra en rojo.
        val pasado = dia(presupuestos = listOf(p.copy(importe = Dinero(20_000))))
        assertTrue(pasado.pasado)
        assertEquals(Dinero(-5_000), pasado.restante)
        assertEquals(Dinero.CERO, pasado.ritmoDiario)
        assertEquals(EstadoPresupuesto.ROJO, pasado.estado)
    }

    @Test
    fun conMenosDeDosMesesPreviosNoHayLoHabitual() {
        val movs = alquiler.filter { it.fecha >= LocalDate.parse("2026-09-01") } +
            antes.filter { it.fecha >= LocalDate.parse("2026-09-01") } + ahora
        val d = dia(movs)
        assertNull(d.habitualHastaHoy)
        assertNull(d.habitualDelMes)
        assertNull(d.limite)
        assertNull(d.ritmoDiario)
        assertNull(d.estado)
        assertEquals(0, d.mesesPrevios)
        // El alquiler solo tiene dos cargos: aún no es un recibo y cuenta como gasto.
        assertEquals(Dinero(105_000), d.gastado)
    }

    @Test
    fun enUnMesCerradoLoHabitualEsElMesEntero() {
        val d = dia(mes = YearMonth.of(2026, 9))
        assertEquals(Dinero(30_000), d.gastado)
        assertEquals(0, d.diasRestantes)
        assertEquals(Dinero.CERO, d.ritmoDiario)
        // Abril a agosto: 300, 330, 300, 310 y 310 €. Mediana: 310 €, igual a estas alturas y en el mes entero.
        assertEquals(Dinero(31_000), d.habitualHastaHoy)
        assertEquals(Dinero(31_000), d.habitualDelMes)
        assertEquals(5, d.mesesPrevios)
    }

    @Test
    fun elDesgloseSumaExactamenteElGastoDelDiaADia() {
        val p = ProximosCargos.calcular(todos, Casa.CUENTAS, Vista.TOTAL, hoy)
        val desglose = DiaADia.desglose(todos, Casa.CUENTAS, Vista.TOTAL, octubre, p.recibos, emptySet())
        assertEquals(Dinero(25_000), desglose.totales.gastos)
        assertEquals(ahora.sortedByDescending { it.fecha }, desglose.movimientos(CifraDelMes.GASTOS))
        assertEquals(mapOf(Categoria.RESTAURANTES to Dinero(15_000), Categoria.SUPERMERCADO to Dinero(10_000)).toSortedMap(), desglose.totales.gastosPorCategoria.toSortedMap())
    }

    @Test
    fun elPresupuestoDelDiaADiaNoEsElDelTotalNiSaleEnElProgreso() {
        val sep = YearMonth.of(2026, 9)
        val total = Presupuesto(Presupuestos.id(Vista.TOTAL, null, sep), Vista.TOTAL, null, Dinero(150_000), sep)
        val diaADia = Presupuesto(Presupuestos.id(Vista.TOTAL, null, sep, diaADia = true), Vista.TOTAL, null, Dinero(40_000), sep, diaADia = true)
        val compra = Presupuesto(Presupuestos.id(Vista.TOTAL, Categoria.SUPERMERCADO, sep), Vista.TOTAL, Categoria.SUPERMERCADO, Dinero(30_000), sep)
        assertEquals("total:dia_a_dia:2026-09", diaADia.id)
        assertEquals("total:todos:2026-09", total.id)
        assertEquals(Presupuestos.DIA_A_DIA, diaADia.clave)
        // Los tres valen a la vez: el total, el del día a día y los de categoría, en ese orden.
        assertEquals(listOf(total, diaADia, compra), Presupuestos.vigentes(listOf(compra, diaADia, total), Vista.TOTAL, octubre))
        assertEquals(diaADia, Presupuestos.delDiaADia(listOf(compra, diaADia, total), Vista.TOTAL, octubre))
        // El progreso (destacados, avisos, «Este mes») no lo cuenta como gasto total.
        val resumen = Analisis.resumen(todos, Casa.CUENTAS, Vista.TOTAL, octubre)
        val progreso = Presupuestos.progreso(listOf(compra, diaADia, total), resumen, Vista.TOTAL, hoy)
        assertEquals(listOf(total, compra), progreso.map { it.presupuesto })
        assertEquals(Dinero(30_000), Presupuestos.sumaPorCategorias(listOf(compra, diaADia, total)))
    }
}
