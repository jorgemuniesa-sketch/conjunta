package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.DiaADia
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Las mismas cifras en todas las pantallas: Inicio y Movimientos ([Totales.delMes]), de dónde sale cada cifra
 * ([Desglose]), el análisis con su gasto acumulado, el resumen del año, el buscador ([Totales.sumar]), el colchón, el gasto
 * del día a día y los presupuestos. Dos meses de una pareja inventada (Ana y Luis) con el cambio de año en medio, con los
 * textos de Ibercaja y Trade Republic sin concepto, categorizados como lo hace la app: nómina, compras con tarjeta, una
 * devolución del mismo mes y otra del mes siguiente, Bizum que sale y que entra (más de lo que salió), una entrada puesta
 * a mano en una categoría de gasto, un traspaso repartido a las dos Trade Republic, un plan semanal sin concepto, la
 * transferencia interna a la hipoteca e intereses.
 */
class CoherenciaCifrasTest {

    private val conjunta = Casa.cuenta("ibercaja", Titular.CONJUNTA, 300_000, banco = "Ibercaja Banco").copy(ibanUltimos4 = "1111")
    private val trAna = Casa.cuenta("tr-ana", Titular.P1, 120_000, banco = "Trade Republic").copy(ibanUltimos4 = "2222")
    private val trLuis = Casa.cuenta("tr-luis", Titular.P2, 80_000, banco = "Trade Republic").copy(ibanUltimos4 = "3333")
    private val cuentas = listOf(conjunta, trAna, trLuis)
    private val planAna = Plan("plan-ana", Persona.P1, "IE00B4L5Y983", Dinero(2_500), 1, LocalDate.parse("2026-06-01"), null, OrigenPlan.MANUAL)

    private var n = 0
    private fun mov(cuenta: es.carteraconjunta.core.modelo.Cuenta, fecha: String, centimos: Long, texto: String = "") = Movimiento(
        cuenta.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, null, null, null,
    )

    private val crudos: List<Movimiento> = listOf(
        mov(conjunta, "2026-12-01", 180_000, "NOMINA DICIEMBRE EMPRESA INVENTADA SL"),
        mov(conjunta, "2026-12-02", -6_543, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"),
        mov(conjunta, "2026-12-03", -4_999, "COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"),
        mov(conjunta, "2026-12-10", 4_999, "DEVOLUCION COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"),
        mov(conjunta, "2026-12-12", -3_000, "BIZUM CARGO A LUIS CENA"),
        mov(conjunta, "2026-12-13", 4_500, "BIZUM ABONO DE PEDRO CENA"),
        mov(conjunta, "2026-12-14", -100_000, "TRANSFERENCIA A FAVOR DE TRADE REPUBLIC"),
        mov(trAna, "2026-12-15", 50_000),
        mov(trLuis, "2026-12-15", 50_000),
        mov(trAna, "2026-12-07", -2_500),
        mov(trAna, "2026-12-14", -2_500),
        mov(trAna, "2026-12-21", -2_500),
        mov(trAna, "2026-12-28", -2_500),
        mov(trAna, "2026-12-18", -2_345),
        mov(conjunta, "2026-12-20", -12_000, "COMPRA TARJ. 5402XXXXXXXX1234 EL CORTE INGLES"),
        mov(conjunta, "2026-12-23", -2_500, "COMPRA TARJ. 5402XXXXXXXX1234 BAR LA ESQUINA"),
        mov(trLuis, "2026-12-24", 1_234, "Intereses"),
        mov(conjunta, "2027-01-02", 180_000, "NOMINA ENERO EMPRESA INVENTADA SL"),
        mov(conjunta, "2027-01-05", -5_000, "COMPRA TARJ. 5402XXXXXXXX1234 AMAZON.ES"),
        mov(conjunta, "2027-01-08", 12_000, "DEVOLUCION COMPRA TARJ. 5402XXXXXXXX1234 EL CORTE INGLES"),
        mov(trAna, "2027-01-04", -2_500),
        mov(trAna, "2027-01-11", -2_500),
        // Ibercaja dice que va a la cuenta de la hipoteca (IBAN inventado), que no está en la app.
        mov(conjunta, "2027-01-09", -40_000, "TRANSF. INTERNA HIPOTECA").copy(cuentaOtraParte = "ES00 0000 0000 0000 0000 4444"),
        mov(trAna, "2027-01-09", 40_000),
        mov(conjunta, "2027-01-10", 2_000, "BIZUM ABONO DE PEDRO LOTERIA"),
    )

    /** Categorizados como en la app; y Ana pone a mano en restaurantes los 20 € que le devuelve Pepe de la cena. */
    private val movs: List<Movimiento> = Categorizador.aplicar(crudos, cuentas, listOf(planAna), ReglasIniciales.reglas) +
        mov(conjunta, "2026-12-22", 2_000, "TRANSFERENCIA DE PEPE").copy(categoria = Categoria.RESTAURANTES, origenCategoria = OrigenCategoria.MANUAL)

    private val diciembre = YearMonth.of(2026, 12)
    private val enero = YearMonth.of(2027, 1)
    private val hoy = LocalDate.parse("2027-02-01")

    @Test
    fun lasCifrasDeLaPareja() {
        val dic = Totales.delMes(movs, cuentas, Vista.TOTAL, diciembre)
        // Súper 65,43 + Corte Inglés 120 + bar 25 − 20 a mano + tarjeta de Trade Republic 23,45; Zara devuelta; el Bizum
        // que entra (45 €) deja en cero los 30 € de Bizum y los 15 € que sobran restan del total.
        assertEquals(Dinero(19_888), dic.gastos)
        assertEquals(Dinero(1_500), dic.bizumSinGasto)
        assertEquals(Dinero(181_234), dic.ingresos)
        assertEquals(Dinero(10_000), dic.invertido)
        assertEquals(null, dic.gastosPorCategoria[Categoria.ROPA])
        assertEquals(Dinero(500), dic.gastosPorCategoria[Categoria.RESTAURANTES])

        val ene = Totales.delMes(movs, cuentas, Vista.TOTAL, enero)
        // La hipoteca (400 €) menos el Bizum de enero, que no tiene Bizum del que restar; los 120 € del Corte Inglés de
        // diciembre dejan Amazon a cero y lo que sobra (70 €) es ingreso de compras; los 400 € que entran en Trade Republic
        // no son la otra pata de la transferencia interna a la hipoteca.
        assertEquals(Dinero(38_000), ene.gastos)
        assertEquals(Dinero(227_000), ene.ingresos)
        assertEquals(Dinero(7_000), ene.ingresosPorCategoria[Categoria.COMPRAS])
        assertEquals(Dinero(5_000), ene.invertido)
    }

    @Test
    fun todasLasPantallasDanLasMismasCifras() {
        for (vista in Vista.entries) {
            for (mes in listOf(diciembre, enero)) {
                val donde = "$vista $mes"
                val t = Totales.delMes(movs, cuentas, vista, mes)
                assertTrue(donde, t.gastos.centimos >= 0 && t.ingresos.centimos >= 0 && t.invertido.centimos >= 0)
                assertTrue(donde, t.gastosPorCategoria.values.all { it.centimos > 0 } && t.ingresosPorCategoria.values.all { it.centimos > 0 })
                assertEquals(donde, t.gastos, t.gastosPorCategoria.values.suma() - t.bizumSinGasto)
                assertEquals(donde, t.ingresos, t.ingresosPorCategoria.values.suma())

                // De dónde sale cada cifra: las listas suman su cifra.
                val d = Desglose.delMes(movs, cuentas, vista, mes)
                assertEquals(donde, t, d.totales)
                assertEquals(donde, t.gastos, d.gastosSinDevoluciones - d.devueltoDeGastos)
                assertEquals(donde, t.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)
                assertEquals(donde, t.invertido, d.invertido.map { -it.importe }.suma())

                // El análisis del mes, con su gasto acumulado y su previsión de un mes ya cerrado.
                val a = Analisis.calcular(movs, cuentas, vista, mes, hoy)
                assertEquals(donde, t, a.resumen.totales)
                assertEquals(donde, t.gastos, a.acumulado.actual.last())
                assertEquals(donde, t.gastos, a.acumulado.proyeccion!!.estimada)

                // El resumen del año: su mes es el mismo.
                assertEquals(donde, t, ResumenAnual.calcular(movs, cuentas, vista, mes.year, hoy).meses[mes.monthValue - 1])

                // El buscador con los movimientos del mes de la vista.
                val buscado = Totales.sumar(Totales.deLaVista(movs, cuentas, vista).filter { YearMonth.from(it.fecha) == mes })
                assertEquals(donde, listOf(t.ingresos, t.gastos, t.invertido), listOf(buscado.ingresos, buscado.gastos, buscado.invertido))

                // El colchón, el gasto del día a día (sin recibos) y los presupuestos.
                assertEquals(donde, t.gastos, Colchones.mesDeGasto(movs, cuentas, vista, mes, emptySet()).gastos)
                assertEquals(donde, t.gastos, DiaADia.calcular(movs, cuentas, vista, mes, hoy, emptyList(), emptySet(), emptyList()).gastado)
                val limites = listOf(
                    Presupuesto("total", vista, null, Dinero(100_000), YearMonth.of(2026, 1)),
                    Presupuesto("super", vista, Categoria.SUPERMERCADO, Dinero(100_000), YearMonth.of(2026, 1)),
                )
                val progreso = Presupuestos.progreso(limites, a.resumen, vista, hoy)
                assertEquals(donde, t.gastos, progreso.single { it.categoria == null }.gastado)
                assertEquals(donde, t.gastosPorCategoria[Categoria.SUPERMERCADO] ?: Dinero.CERO, progreso.single { it.categoria != null }.gastado)
                assertEquals(donde, a.acumulado.proyeccion!!.estimada, progreso.single { it.categoria == null }.proyeccion)
            }
        }
    }
}
