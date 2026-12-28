package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * La media de «Ingresos y gastos» del análisis cuenta los mismos meses que la del resumen del año: los cerrados desde el
 * primer mes completo de la vista. Datos inventados: 3.000 € que entran y 2.400 € que salen cada mes desde agosto.
 */
class MediaDeIngresosYGastosTest {

    private val movs = (8..12).flatMap { m ->
        val mes = "2026-" + m.toString().padStart(2, '0')
        listOf(D.mov("$mes-01", 300_000, Categoria.NOMINA), D.mov("$mes-05", -240_000, Categoria.SUPERMERCADO))
    }
    private val enero = YearMonth.of(2027, 1)
    private val agosto = YearMonth.of(2026, 8)

    private fun doceMeses(hasta: YearMonth, movimientos: List<es.carteraconjunta.core.modelo.Movimiento>): List<TotalesMes> {
        val porMes = Totales.porMes(movimientos, D.CUENTAS, Vista.TOTAL).associateBy { it.mes }
        return (11 downTo 0).map { hasta.minusMonths(it.toLong()) }.map { porMes[it] ?: Analisis.vacio(it) }
    }

    @Test
    fun elPrimerCafeDeEneroNoBajaLaMedia() {
        // Con enero dentro salían 2.500,00 € de ingresos y 2.000,53 € de gastos «de 6 meses con datos».
        val conCafe = movs + D.mov("2027-01-02", -320, Categoria.RESTAURANTES)
        val cuentan = Analisis.mesesParaLaMedia(doceMeses(enero, conCafe), enero, agosto)
        assertEquals((8..12).map { YearMonth.of(2026, it) }, cuentan.map { it.mes })
        val ingresos = Analisis.media(cuentan.map { it.ingresosSinDevoluciones }, cuentan.size)
        val gastos = Analisis.media(cuentan.map { it.gastos }, cuentan.size)
        assertEquals(Dinero(300_000), ingresos)
        assertEquals(Dinero(240_000), gastos)

        // La misma cifra que «Media mensual» en el resumen de 2026.
        val ano = ResumenAnual.calcular(conCafe, D.CUENTAS, Vista.TOTAL, 2026, LocalDate.parse("2027-01-02"))
        assertEquals(ano.mediaIngresos, ingresos)
        assertEquals(ano.mediaGastos, gastos)
    }

    @Test
    fun unMesDelQueSoloSeTienenLosUltimosDiasTampocoCuenta() {
        // Julio empieza el 20 (90 días antes de conectar el banco): el primer mes completo es agosto.
        val conJulio = movs + D.mov("2026-07-20", -4_000, Categoria.SUPERMERCADO)
        val primero = Analisis.primerMes(conJulio)
        assertEquals(agosto, primero)
        assertEquals(5, Analisis.mesesParaLaMedia(doceMeses(enero, conJulio), enero, primero).size)
    }

    @Test
    fun sinNingunMesCerradoCuentaElQueVaEnCurso() {
        val soloEnero = listOf(D.mov("2027-01-02", -320, Categoria.RESTAURANTES))
        assertEquals(listOf(enero), Analisis.mesesParaLaMedia(doceMeses(enero, soloEnero), enero, enero).map { it.mes })
    }
}
