package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.time.YearMonth

/** Ingresos, gastos y ahorro de un mes. */
data class PuntoEvolucion(val mes: YearMonth, val ingresos: Dinero, val gastos: Dinero, val invertido: Dinero) {
    val ahorro: Dinero get() = ingresos - gastos

    /** Ahorro sobre ingresos, en tanto por ciento con un decimal; null sin ingresos. */
    val tasaAhorro: BigDecimal? get() = Analisis.porcentaje(ahorro, ingresos)
}

/** Los [MESES] meses que acaban en el mes analizado, del más antiguo al más reciente, con sus sumas. */
data class EvolucionAnual(val meses: List<PuntoEvolucion>) {
    val ingresos: Dinero get() = meses.map { it.ingresos }.suma()
    val gastos: Dinero get() = meses.map { it.gastos }.suma()
    val ahorro: Dinero get() = ingresos - gastos
    val tasaAhorro: BigDecimal? get() = Analisis.porcentaje(ahorro, ingresos)

    /** Mes con más gasto, o null si no hay gastos. */
    val mesMasCaro: PuntoEvolucion? get() = meses.filter { it.gastos.centimos > 0 }.maxByOrNull { it.gastos }

    companion object {
        const val MESES = 12
    }
}

object Evolucion {

    /** Los 12 meses hasta [mes] incluido; los que no tienen movimientos van a cero. */
    fun calcular(porMes: Map<YearMonth, TotalesMes>, mes: YearMonth): EvolucionAnual =
        EvolucionAnual(
            (EvolucionAnual.MESES - 1 downTo 0).map { atras ->
                val m = mes.minusMonths(atras.toLong())
                val t = porMes[m]
                PuntoEvolucion(m, t?.ingresos ?: Dinero.CERO, t?.gastos ?: Dinero.CERO, t?.invertido ?: Dinero.CERO)
            },
        )
}
