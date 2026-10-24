package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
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
     * [movimientos] son los de la vista (los que no son gasto no suman); [mediaMensual], la media de gastos de los
     * meses previos, o null si no hay; [recibosQueFaltan], los que faltan en el mes según *Próximos cargos*: la previsión
     * no baja de lo gastado más ellos ([Prevision.proyectar]).
     */
    fun calcular(
        movimientos: List<Movimiento>,
        mes: YearMonth,
        hoy: LocalDate,
        mediaMensual: Dinero?,
        recibosQueFaltan: Dinero = Dinero.CERO,
    ): GastoAcumulado {
        val actual = serie(movimientos, mes).take(Prevision.diasTranscurridos(mes, hoy))
        val anterior = serie(movimientos, mes.minusMonths(1))
        val proyeccion = Prevision.finDeMes(actual.lastOrNull() ?: Dinero.CERO, mes, hoy, mediaMensual, recibosQueFaltan)
        return GastoAcumulado(mes, mes.lengthOfMonth(), actual, anterior, proyeccion)
    }

    /**
     * Acumulado de cada día de [mes], completo: los gastos de *Totales* ([Totales]) de lo que va del mes hasta ese día.
     * Lo devuelto y el Bizum recibido restan como en la cifra de gastos, así que el último día es esa cifra y la
     * previsión de fin de mes parte de lo mismo que la de los presupuestos.
     */
    fun serie(movimientos: List<Movimiento>, mes: YearMonth): List<Dinero> {
        val delMes = movimientos.filter { YearMonth.from(it.fecha) == mes }.groupBy { it.fecha.dayOfMonth }
        val hastaHoy = ArrayList<Movimiento>()
        var ultimo = Dinero.CERO
        return (1..mes.lengthOfMonth()).map { dia ->
            val deHoy = delMes[dia]
            if (deHoy != null) {
                hastaHoy += deHoy
                ultimo = Totales.sumar(hastaHoy).gastos
            }
            ultimo
        }
    }
}
