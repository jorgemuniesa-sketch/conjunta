package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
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
    fun calculaGastadoRestanteYPorcentaje() {
        // 10 de septiembre (30 días): 150 € de 400 € gastados.
        val p = Presupuestos.calcular(presupuesto(Categoria.SUPERMERCADO, 400), Dinero(15_000), septiembre, LocalDate.of(2026, 9, 10))
        assertEquals(Dinero(25_000), p.restante)
        assertEquals(37, p.porcentaje)
        assertEquals(EstadoPresupuesto.VERDE, p.estado)
        assertEquals(21, p.diasRestantes)
        // 250 € entre 21 días: 11,90 € al día (redondeo hacia abajo, para no pasarse).
        assertEquals(Dinero(1_190), p.ritmoDiario)
        // 150 € en 10 días son 450 € en 30: se va a pasar.
        assertEquals(Dinero(45_000), p.proyeccion)
        assertTrue(p.seVaAPasar)
        assertFalse(p.pasado)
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
        val p = Presupuestos.calcular(presupuesto(Categoria.RESTAURANTES, 100), Dinero(12_345), septiembre, LocalDate.of(2026, 9, 20))
        assertEquals(Dinero(-2_345), p.restante)
        assertEquals(123, p.porcentaje)
        assertEquals(Dinero.CERO, p.ritmoDiario)
        assertTrue(p.pasado)
        assertFalse(p.seVaAPasar)
        assertEquals(EstadoPresupuesto.ROJO, p.estado)
    }

    @Test
    fun unMesPasadoEstaCerradoYUnoFuturoTieneTodosSusDias() {
        val pasado = Presupuestos.calcular(presupuesto(Categoria.OTROS_GASTOS, 300), Dinero(10_000), septiembre, LocalDate.of(2026, 10, 2))
        assertEquals(0, pasado.diasRestantes)
        assertEquals(Dinero(10_000), pasado.proyeccion)
        assertEquals(Dinero.CERO, pasado.ritmoDiario)
        assertFalse(pasado.seVaAPasar)

        val futuro = Presupuestos.calcular(presupuesto(Categoria.OTROS_GASTOS, 300), Dinero.CERO, septiembre, LocalDate.of(2026, 8, 15))
        assertEquals(30, futuro.diasRestantes)
        assertEquals(Dinero(1_000), futuro.ritmoDiario)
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
        val progreso = Presupuestos.progreso(lista, t, Vista.CONJUNTA, LocalDate.of(2026, 9, 30))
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
