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

/**
 * Lo que se suele llevar gastado cada día del mes, con los meses previos: el [medio] (la mediana, [Analisis.habitual], la
 * misma cifra con la que se compara el ritmo del mes en los destacados) y entre qué dos cifras se mueve casi siempre, el
 * [bajo] y el [alto]: la menor y la mayor de esos meses, sin contar la más rara de cada lado si hay cinco o más.
 */
data class RitmoHabitual(val meses: Int, val medio: List<Dinero>, val bajo: List<Dinero>, val alto: List<Dinero>)

object Acumulado {

    /** Los meses previos que hacen falta para hablar de lo habitual. */
    const val MINIMO_HABITUAL = 2

    /**
     * El ritmo habitual para cada día de [mes] en [movimientos] (los de la vista), con los [meses] anteriores; null si son
     * menos de [MINIMO_HABITUAL]. En un mes más corto, después de su último día cuenta lo gastado en él; y el último día de
     * [mes] se compara con los meses previos enteros, aunque fueran más largos, como en los destacados y el día a día: la
     * hipoteca del 31 de octubre no puede faltar en lo habitual de noviembre.
     */
    fun habitual(movimientos: List<Movimiento>, mes: YearMonth, meses: Int): RitmoHabitual? {
        if (meses < MINIMO_HABITUAL) return null
        val previos = (1..meses).map { serie(movimientos, mes.minusMonths(it.toLong())) }
        val rara = if (meses >= 5) 1 else 0
        val ultimo = mes.lengthOfMonth() - 1
        val porDia = (0..ultimo).map { d -> previos.map { if (d == ultimo) it.last() else it.getOrElse(d) { _ -> it.last() } }.sorted() }
        return RitmoHabitual(
            meses = meses,
            medio = porDia.map(Analisis::habitual),
            bajo = porDia.map { it[rara] },
            alto = porDia.map { it[it.lastIndex - rara] },
        )
    }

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
