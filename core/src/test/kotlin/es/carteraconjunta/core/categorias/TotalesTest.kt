package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.TR_P2
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.categorias.Datos.plan
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class TotalesTest {

    private val septiembre = YearMonth.of(2026, 9)
    private val octubre = YearMonth.of(2026, 10)

    /** Un mes inventado en las tres cuentas, categorizado con las reglas reales. */
    private val movimientos = Categorizador.aplicar(
        listOf(
            mov("c1", IBERCAJA, "2026-09-01", 300_000, "NOMINA EMPRESA INVENTADA"),
            mov("c2", IBERCAJA, "2026-09-03", -8_000, "MERCADONA"),
            mov("c3", IBERCAJA, "2026-09-05", -2_500, "UBER EATS"),
            mov("c4", IBERCAJA, "2026-09-10", -50_000, "TRANSFERENCIA A TR"),
            mov("c5", IBERCAJA, "2026-10-02", -1_200, "SPOTIFY"),
            mov("p1-t", TR_P1, "2026-09-11", 50_000),
            mov("p1-i", TR_P1, "2026-09-14", -10_000),
            mov("p1-g", TR_P1, "2026-09-15", -3_000),
            mov("p1-in", TR_P1, "2026-09-30", 150, "INTERESES"),
            mov("p2-i", TR_P2, "2026-09-14", -5_000),
            mov("p2-b", TR_P2, "2026-09-20", 2_000, "BIZUM DE ALGUIEN"),
            mov("p2-g", TR_P2, "2026-09-21", -4_500, "FARMACIA"),
        ),
        CUENTAS,
        listOf(plan("plan-p1", Persona.P1, 10_000), plan("plan-p2", Persona.P2, 5_000)),
        ReglasIniciales.reglas,
    )

    private fun deSeptiembre(vista: Vista) = Totales.delMes(movimientos, CUENTAS, vista, septiembre)

    @Test
    fun persona1() {
        val t = deSeptiembre(Vista.P1)
        assertEquals(Dinero(150), t.ingresos)
        assertEquals(Dinero(3_000), t.gastos)
        assertEquals(Dinero(10_000), t.invertido)
        assertEquals(Dinero(-2_850), t.ahorro)
        assertEquals(mapOf(Categoria.INTERESES to Dinero(150)), t.ingresosPorCategoria)
        assertEquals(mapOf(Categoria.OTROS_GASTOS to Dinero(3_000)), t.gastosPorCategoria)
    }

    @Test
    fun persona2() {
        val t = deSeptiembre(Vista.P2)
        // El Bizum que entra es una devolución de Bizum: sin nada mandado por Bizum, todo sobra y es ingreso de Bizum. La
        // farmacia no se toca.
        assertEquals(Dinero(2_000), t.ingresos)
        assertEquals(mapOf(Categoria.BIZUM to Dinero(2_000)), t.ingresosPorCategoria)
        assertEquals(Dinero(4_500), t.gastos)
        assertEquals(Dinero(5_000), t.invertido)
        assertEquals(Dinero(-2_500), t.ahorro)
        assertEquals(mapOf(Categoria.SALUD to Dinero(4_500)), t.gastosPorCategoria)
    }

    @Test
    fun conjuntaEntera() {
        val t = deSeptiembre(Vista.CONJUNTA)
        assertEquals(Dinero(300_000), t.ingresos)
        assertEquals(Dinero(10_500), t.gastos)
        assertEquals(Dinero.CERO, t.invertido)
        assertEquals(Dinero(289_500), t.ahorro)
        assertEquals(
            listOf(Categoria.SUPERMERCADO to Dinero(8_000), Categoria.RESTAURANTES to Dinero(2_500)),
            t.gastosPorCategoria.toList(),
        )
    }

    @Test
    fun totalSinContarElTraspasoEntrePersonalYConjunta() {
        val t = deSeptiembre(Vista.TOTAL)
        assertEquals(Dinero(302_150), t.ingresos)
        assertEquals(Dinero(18_000), t.gastos)
        assertEquals(Dinero(15_000), t.invertido)
        assertEquals(Dinero(284_150), t.ahorro)
        assertEquals(
            listOf(
                Categoria.NOMINA to Dinero(300_000),
                Categoria.INTERESES to Dinero(150),
                Categoria.BIZUM to Dinero(2_000),
            ),
            t.ingresosPorCategoria.toList(),
        )
        assertEquals(t.gastos, t.gastosPorCategoria.values.fold(Dinero.CERO) { a, b -> a + b })
    }

    @Test
    fun lasCuatroVistasSumanElTotal() {
        val partes = listOf(Vista.P1, Vista.P2, Vista.CONJUNTA).map { deSeptiembre(it) }
        val total = deSeptiembre(Vista.TOTAL)
        assertEquals(total.ingresos, partes.map { it.ingresos }.fold(Dinero.CERO, Dinero::plus))
        assertEquals(total.gastos, partes.map { it.gastos }.fold(Dinero.CERO, Dinero::plus))
        assertEquals(total.invertido, partes.map { it.invertido }.fold(Dinero.CERO, Dinero::plus))
    }

    @Test
    fun porMesSoloLosMesesConMovimientosEnOrden() {
        assertEquals(listOf(septiembre), Totales.porMes(movimientos, CUENTAS, Vista.P1).map { it.mes })
        val total = Totales.porMes(movimientos, CUENTAS, Vista.TOTAL)
        assertEquals(listOf(septiembre, octubre), total.map { it.mes })
        assertEquals(Dinero(1_200), total[1].gastos)
        assertEquals(mapOf(Categoria.SUSCRIPCIONES to Dinero(1_200)), total[1].gastosPorCategoria)
    }

    @Test
    fun unMesSinMovimientosDaCero() {
        val t = Totales.delMes(movimientos, CUENTAS, Vista.P1, octubre)
        assertEquals(Dinero.CERO, t.ingresos)
        assertEquals(Dinero.CERO, t.gastos)
        assertEquals(Dinero.CERO, t.invertido)
        assertEquals(Dinero.CERO, t.ahorro)
        assertEquals(emptyMap<Categoria, Dinero>(), t.gastosPorCategoria)
    }

    @Test
    fun cambiosManualesYMovimientosSinCategoria() {
        val otros = listOf(
            // Venta marcada a mano como inversión: vuelve de la cartera al efectivo. No es un ingreso ni resta de lo invertido.
            mov("v", TR_P1, "2026-09-02", 7_000, categoria = Categoria.INVERSION, origen = OrigenCategoria.MANUAL),
            // Compra suelta de un ETF marcada a mano: va a invertido, no a gastos.
            mov("s", TR_P1, "2026-09-03", -2_000, categoria = Categoria.INVERSION, origen = OrigenCategoria.MANUAL),
            // Traspaso puesto a mano: no cuenta.
            mov("t", TR_P1, "2026-09-04", -9_000, categoria = Categoria.TRASPASO, origen = OrigenCategoria.MANUAL),
            // Aún sin categorizar: por el signo.
            mov("n1", TR_P1, "2026-09-05", 300),
            mov("n2", TR_P1, "2026-09-06", -400),
            // Cuenta desconocida: no entra en ninguna vista.
            mov("x", Datos.cuenta("desconocida", "Otro", Titular.P1), "2026-09-07", -999_999),
        )
        val t = Totales.delMes(otros, CUENTAS, Vista.P1, septiembre)
        assertEquals(Dinero(300), t.ingresos)
        assertEquals(mapOf(Categoria.OTROS_INGRESOS to Dinero(300)), t.ingresosPorCategoria)
        assertEquals(Dinero(400), t.gastos)
        assertEquals(mapOf(Categoria.OTROS_GASTOS to Dinero(400)), t.gastosPorCategoria)
        assertEquals(Dinero(2_000), t.invertido)
        // Lo invertido no baja el ahorro: sigue siendo vuestro, solo ha cambiado de sitio.
        assertEquals(Dinero(300 - 400), t.ahorro)
        assertTrue(otros.filter(Totales::cambiaDeSitio).map { it.id } == listOf("v", "s", "t"))
    }

    @Test
    fun patrimonioEnLasCuatroVistas() {
        assertEquals(Dinero(620_000), Totales.patrimonio(CUENTAS, Vista.P1, Dinero(500_000)))
        assertEquals(Dinero(380_000), Totales.patrimonio(CUENTAS, Vista.P2, Dinero(300_000)))
        assertEquals(Dinero(250_000), Totales.patrimonio(CUENTAS, Vista.CONJUNTA, Dinero.CERO))
        assertEquals(Dinero(1_250_000), Totales.patrimonio(CUENTAS, Vista.TOTAL, Dinero(800_000)))
    }

    @Test
    fun unaCuentaSinSaldoCuentaComoCero() {
        val cuentas = CUENTAS + Datos.cuenta("nueva", "Trade Republic", Titular.P1, saldo = null)
        assertEquals(Dinero(120_000), Totales.patrimonio(cuentas, Vista.P1, Dinero.CERO))
    }
}
