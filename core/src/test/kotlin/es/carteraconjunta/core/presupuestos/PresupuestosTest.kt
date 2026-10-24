package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.D
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class PresupuestosTest {

    private val septiembre = YearMonth.of(2026, 9)

    private fun presupuesto(categoria: Categoria?, euros: Long, desde: YearMonth = septiembre, vista: Vista = Vista.CONJUNTA) =
        Presupuesto(Presupuestos.id(vista, categoria, desde), vista, categoria, Dinero(euros * 100), desde)

    private fun totales(mes: YearMonth, gastos: Map<Categoria, Long>) = TotalesMes(
        mes = mes,
        ingresos = Dinero.CERO,
        gastos = Dinero(gastos.values.sum()),
        invertido = Dinero.CERO,
        ingresosPorCategoria = emptyMap(),
        gastosPorCategoria = gastos.mapValues { Dinero(it.value) },
    )

    @Test
    fun cienPorCienSoloJustoEnElLimite() {
        // Por debajo, hacia abajo: 99,9 % no dice que se ha llegado.
        assertEquals(99, Presupuestos.porcentaje(Dinero(148_500), Dinero(148_595)))
        assertEquals(100, Presupuestos.porcentaje(Dinero(148_595), Dinero(148_595)))
        // Pasado por 12,08 € (100,8 %): no puede decir «100 %» junto a «Os habéis pasado».
        assertEquals(101, Presupuestos.porcentaje(Dinero(149_803), Dinero(148_595)))
        // Un céntimo de más ya es pasarse.
        assertEquals(101, Presupuestos.porcentaje(Dinero(148_596), Dinero(148_595)))
        assertEquals(101, Presupuestos.porcentaje(Dinero(265_126), Dinero(260_000)))
        assertEquals(123, Presupuestos.porcentaje(Dinero(12_345), Dinero(10_000)))
    }

    @Test
    fun calculaGastadoRestanteYPorcentaje() {
        // 10 de septiembre (30 días): 150 € de 400 € gastados.
        val p = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, LocalDate.of(2026, 9, 10), null)
        assertEquals(Dinero(25_000), p.restante)
        assertEquals(37, p.porcentaje)
        assertEquals(EstadoPresupuesto.VERDE, p.estado)
        assertEquals(21, p.diasRestantes)
        // 250 € entre 21 días: 11,90 € al día (redondeo hacia abajo, para no pasarse).
        assertEquals(Dinero(1_190), p.ritmoDiario)
        // Sin meses previos, la previsión sigue el ritmo del mes: 150 € en 10 días son 450 € en 30. Se va a pasar.
        assertEquals(Dinero(45_000), p.proyeccion)
        assertTrue(p.seVaAPasar)
        assertFalse(p.pasado)
    }

    @Test
    fun conMesesPreviosLaPrevisionSumaLaMediaDeLosDiasQueFaltan() {
        val dia10 = LocalDate.of(2026, 9, 10)
        // 150 € gastados y una media de 300 € al mes: 150 + 300 × 20/30 = 350 €. No se pasa de 400 €.
        val p = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, dia10, Dinero(30_000))
        assertEquals(Dinero(35_000), p.proyeccion)
        assertFalse(p.seVaAPasar)
        // Con una media de 450 € al mes serían 150 + 300 = 450 €: sí se pasa.
        val alta = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, dia10, Dinero(45_000))
        assertEquals(Dinero(45_000), alta.proyeccion)
        assertTrue(alta.seVaAPasar)
        // Una media de cero no es histórico: vuelve al ritmo del mes.
        val cero = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, dia10, Dinero.CERO)
        assertEquals(Dinero(45_000), cero.proyeccion)
        // El último día del mes ya no queda nada por prever.
        val ultimo = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, LocalDate.of(2026, 9, 30), Dinero(30_000))
        assertEquals(Dinero(15_000), ultimo.proyeccion)
        assertEquals(1, ultimo.diasRestantes)
    }

    @Test
    fun laPrevisionEsLaMismaQueLaDelAnalisisDelMes() {
        // Agosto: 600 € de gasto, 450 de supermercado. Septiembre, a día 10: 100 €, 60 de supermercado y 40 de restaurantes.
        val movimientos = listOf(
            D.mov("2026-08-03", -45_000, Categoria.SUPERMERCADO),
            D.mov("2026-08-20", -15_000, Categoria.HOGAR),
            D.mov("2026-09-01", -6_000, Categoria.SUPERMERCADO),
            D.mov("2026-09-05", -4_000, Categoria.RESTAURANTES),
        )
        val hoy = LocalDate.of(2026, 9, 10)
        val analisis = Analisis.calcular(movimientos, D.CUENTAS, Vista.TOTAL, septiembre, hoy)
        val lista = listOf(
            presupuesto(null, 400, vista = Vista.TOTAL),
            presupuesto(Categoria.SUPERMERCADO, 300, vista = Vista.TOTAL),
            presupuesto(Categoria.RESTAURANTES, 50, vista = Vista.TOTAL),
            presupuesto(Categoria.SALUD, 20, vista = Vista.TOTAL),
        )
        val (total, supermercado, restaurantes, salud) = Presupuestos.progreso(lista, analisis.resumen, Vista.TOTAL, hoy)

        // Gasto total: 100 € + 600 € × 20/30 = 500 €, la cifra que enseña el análisis. Al ritmo del mes serían 300 €.
        assertEquals(Dinero(10_000), total.gastado)
        assertEquals(Dinero(50_000), total.proyeccion)
        assertEquals(analisis.acumulado.proyeccion!!.estimada, total.proyeccion)
        assertTrue(total.seVaAPasar)
        // Supermercado, con su propia media: 60 € + 450 € × 20/30 = 360 €.
        assertEquals(Dinero(36_000), supermercado.proyeccion)
        assertTrue(supermercado.seVaAPasar)
        // Restaurantes no tuvo gasto en agosto: sin media, al ritmo del mes (40 € en 10 días son 120 €).
        assertEquals(Dinero(12_000), restaurantes.proyeccion)
        assertTrue(restaurantes.seVaAPasar)
        assertEquals(Dinero.CERO, salud.proyeccion)
        assertFalse(salud.seVaAPasar)

        // El resumen solo, como lo piden los presupuestos, es el mismo del análisis.
        assertEquals(analisis.resumen, Analisis.resumen(movimientos, D.CUENTAS, Vista.TOTAL, septiembre))
    }

    @Test
    fun losColoresCambianEn75Y100PorCiento() {
        val limite = Dinero(10_000)
        assertEquals(EstadoPresupuesto.VERDE, Presupuestos.estado(Dinero(7_499), limite))
        assertEquals(EstadoPresupuesto.AMBAR, Presupuestos.estado(Dinero(7_500), limite))
        assertEquals(EstadoPresupuesto.AMBAR, Presupuestos.estado(Dinero(10_000), limite))
        assertEquals(EstadoPresupuesto.ROJO, Presupuestos.estado(Dinero(10_001), limite))
        assertEquals(EstadoPresupuesto.VERDE, Presupuestos.estado(Dinero.CERO, Dinero.CERO))
        assertEquals(EstadoPresupuesto.ROJO, Presupuestos.estado(Dinero(1), Dinero.CERO))
    }

    @Test
    fun alPasarseElRestanteEsNegativoYNoQuedaRitmo() {
        val p = Presupuestos.calcular(presupuesto(Categoria.RESTAURANTES, 100), Dinero(12_345), septiembre, LocalDate.of(2026, 9, 20), null)
        assertEquals(Dinero(-2_345), p.restante)
        assertEquals(123, p.porcentaje)
        assertEquals(Dinero.CERO, p.ritmoDiario)
        assertTrue(p.pasado)
        assertFalse(p.seVaAPasar)
        assertEquals(EstadoPresupuesto.ROJO, p.estado)
    }

    @Test
    fun unMesPasadoEstaCerradoYUnoFuturoTieneTodosSusDias() {
        val pasado = Presupuestos.calcular(presupuesto(Categoria.OTROS_GASTOS, 300), Dinero(10_000), septiembre, LocalDate.of(2026, 10, 2), Dinero(90_000))
        assertEquals(0, pasado.diasRestantes)
        assertEquals(Dinero(10_000), pasado.proyeccion)
        assertEquals(Dinero.CERO, pasado.ritmoDiario)
        assertFalse(pasado.seVaAPasar)

        val futuro = Presupuestos.calcular(presupuesto(Categoria.OTROS_GASTOS, 300), Dinero.CERO, septiembre, LocalDate.of(2026, 8, 15), Dinero(90_000))
        assertEquals(30, futuro.diasRestantes)
        assertEquals(Dinero(1_000), futuro.ritmoDiario)
        // De un mes que no ha empezado no hay previsión: vale lo gastado.
        assertEquals(Dinero.CERO, futuro.proyeccion)
        assertFalse(futuro.seVaAPasar)
    }

    @Test
    fun valeElTramoMasRecienteQueNoSeaPosterior() {
        val agosto = YearMonth.of(2026, 8)
        val octubre = YearMonth.of(2026, 10)
        val lista = listOf(
            presupuesto(Categoria.SUPERMERCADO, 300, agosto),
            presupuesto(Categoria.SUPERMERCADO, 350, septiembre),
            presupuesto(Categoria.SUPERMERCADO, 400, octubre),
            presupuesto(Categoria.SUPERMERCADO, 999, agosto, Vista.P1),
            presupuesto(null, 1_500, agosto),
        )
        val vigentes = Presupuestos.vigentes(lista, Vista.CONJUNTA, septiembre)
        assertEquals(listOf(null, Categoria.SUPERMERCADO), vigentes.map { it.categoria })
        assertEquals(Dinero(35_000), vigentes[1].importe)
        assertTrue(Presupuestos.vigentes(lista, Vista.CONJUNTA, YearMonth.of(2026, 7)).isEmpty())
    }

    @Test
    fun elProgresoUsaLosGastosDeLaCategoriaYElTotal() {
        val lista = listOf(presupuesto(null, 1_000), presupuesto(Categoria.SUPERMERCADO, 400), presupuesto(Categoria.SALUD, 50))
        val t = totales(septiembre, mapOf(Categoria.SUPERMERCADO to 30_000L, Categoria.HOGAR to 50_000L))
        val resumen = Analisis.resumen(mapOf(septiembre to t), septiembre, septiembre)
        val progreso = Presupuestos.progreso(lista, resumen, Vista.CONJUNTA, LocalDate.of(2026, 9, 30))
        assertEquals(listOf(Dinero(80_000), Dinero(30_000), Dinero.CERO), progreso.map { it.gastado })
        assertEquals(listOf(EstadoPresupuesto.AMBAR, EstadoPresupuesto.AMBAR, EstadoPresupuesto.VERDE), progreso.map { it.estado })
        assertEquals(Dinero(45_000), Presupuestos.sumaPorCategorias(lista))
    }

    @Test
    fun soloSePresupuestanGastosYElIdEsDeterminista() {
        assertFalse(Categoria.NOMINA in Presupuestos.CATEGORIAS_DE_GASTO)
        assertFalse(Categoria.TRASPASO in Presupuestos.CATEGORIAS_DE_GASTO)
        assertFalse(Categoria.INVERSION in Presupuestos.CATEGORIAS_DE_GASTO)
        assertTrue(Categoria.SUPERMERCADO in Presupuestos.CATEGORIAS_DE_GASTO)
        assertEquals("p1:todos:2026-09", Presupuestos.id(Vista.P1, null, septiembre))
        assertEquals("total:salud:2026-09", Presupuestos.id(Vista.TOTAL, Categoria.SALUD, septiembre))
    }
}
