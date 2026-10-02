package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import java.time.YearMonth

/**
 * Gasto acumulado día a día: [actual] y [anterior] llevan en la posición `i` lo gastado hasta el día `i + 1`.
 * [actual] llega solo hasta hoy si el mes está en curso; [anterior] trae el mes anterior completo.
 */
data class GastoAcumulado(
    val mes: YearMonth,
    val diasMes: Int,
    val actual: List<Dinero>,
    val anterior: List<Dinero>,
    /** Previsión de fin de mes ([Prevision.finDeMes]): null si el mes aún no ha empezado; en uno ya cerrado, lo gastado. */
    val proyeccion: Proyeccion?,
) {
    /** Lo gastado el mes anterior hasta el mismo día del mes que [actual]: comparación justa a mitad de mes. */
    val anteriorMismoDia: Dinero
        get() = if (actual.isEmpty()) Dinero.CERO else anterior.getOrElse(actual.size - 1) { anterior.lastOrNull() ?: Dinero.CERO }
}

object Acumulado {

    /**
     * [gastos] son ya los gastos de la vista (ver [Analisis.esGasto]); [mediaMensual], la media de gastos de los
     * meses previos, o null si no hay.
     */
    fun calcular(gastos: List<Movimiento>, mes: YearMonth, hoy: LocalDate, mediaMensual: Dinero?): GastoAcumulado {
        val actual = serie(gastos, mes).take(Prevision.diasTranscurridos(mes, hoy))
        val anterior = serie(gastos, mes.minusMonths(1))
        val proyeccion = Prevision.finDeMes(actual.lastOrNull() ?: Dinero.CERO, mes, hoy, mediaMensual)
        return GastoAcumulado(mes, mes.lengthOfMonth(), actual, anterior, proyeccion)
    }

    /** Acumulado de cada día de [mes], completo. */
    fun serie(gastos: List<Movimiento>, mes: YearMonth): List<Dinero> {
        val porDia = LongArray(mes.lengthOfMonth())
        for (m in gastos) {
            if (YearMonth.from(m.fecha) == mes) porDia[m.fecha.dayOfMonth - 1] -= m.importe.centimos
        }
        var suma = 0L
        return porDia.map { suma = Math.addExact(suma, it); Dinero(suma) }
    }
}
