package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import java.time.YearMonth

/**
 * Previsión del gasto a fin de mes.
 *
 * [ritmo] sigue el ritmo de lo que va de mes. [ajustada], si hay histórico, suma a lo gastado la parte de la media
 * mensual que corresponde a los días que faltan: así un mes con un recibo grande al principio no se dispara.
 */
data class Proyeccion(
    val gastado: Dinero,
    val diasTranscurridos: Int,
    val diasMes: Int,
    val ritmo: Dinero,
    val ajustada: Dinero?,
) {
    /** La que se enseña: la ajustada si la hay. */
    val estimada: Dinero get() = ajustada ?: ritmo
}

/**
 * Gasto acumulado día a día: [actual] y [anterior] llevan en la posición `i` lo gastado hasta el día `i + 1`.
 * [actual] llega solo hasta hoy si el mes está en curso; [anterior] trae el mes anterior completo.
 */
data class GastoAcumulado(
    val mes: YearMonth,
    val diasMes: Int,
    val actual: List<Dinero>,
    val anterior: List<Dinero>,
    /** null si el mes aún no ha empezado; en un mes ya cerrado, la proyección es lo gastado. */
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
        val dias = mes.lengthOfMonth()
        val transcurridos = when {
            hoy.isBefore(mes.atDay(1)) -> 0
            hoy.isAfter(mes.atEndOfMonth()) -> dias
            else -> hoy.dayOfMonth
        }
        val actual = serie(gastos, mes).take(transcurridos)
        val anterior = serie(gastos, mes.minusMonths(1))
        val proyeccion = if (transcurridos == 0) null else proyectar(actual.last(), transcurridos, dias, mediaMensual)
        return GastoAcumulado(mes, dias, actual, anterior, proyeccion)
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

    fun proyectar(gastado: Dinero, transcurridos: Int, dias: Int, mediaMensual: Dinero?): Proyeccion {
        require(transcurridos in 1..dias) { "Días fuera del mes: $transcurridos de $dias" }
        if (transcurridos == dias) return Proyeccion(gastado, dias, dias, gastado, mediaMensual?.let { gastado })
        val ritmo = Analisis.escalar(gastado, dias.toLong(), transcurridos.toLong())
        val ajustada = mediaMensual?.let { gastado + Analisis.escalar(it, (dias - transcurridos).toLong(), dias.toLong()) }
        return Proyeccion(gastado, transcurridos, dias, ritmo, ajustada)
    }
}
