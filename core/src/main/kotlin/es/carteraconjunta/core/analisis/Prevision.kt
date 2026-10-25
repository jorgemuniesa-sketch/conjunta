package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import java.time.LocalDate
import java.time.YearMonth

/**
 * Previsión del gasto a fin de mes.
 *
 * [ritmo] sigue el ritmo de lo que va de mes. [ajustada], si hay histórico, suma a lo gastado la parte de la media
 * mensual que corresponde a los días que faltan: así un mes con un recibo grande al principio no se dispara. Las dos son,
 * como mínimo, lo gastado más los recibos que faltan de *Próximos cargos* (ver [Prevision.finDeMes]).
 */
data class Proyeccion(
    val gastado: Dinero,
    val diasTranscurridos: Int,
    val diasMes: Int,
    val ritmo: Dinero,
    val ajustada: Dinero?,
    /**
     * Los recibos que faltan, si son ellos los que mandan en [estimada]: lo que suele gastarse en los días que quedan se
     * quedaba por debajo de lo gastado más ellos. null si no.
     */
    val porRecibos: Dinero? = null,
) {
    /** La que se enseña: la ajustada si la hay. */
    val estimada: Dinero get() = ajustada ?: ritmo
}

/**
 * La única previsión de fin de mes de la app. La usan el análisis del mes (el total de gastos) y los presupuestos (el
 * total y cada categoría con límite), cada uno con lo gastado y con la media mensual de lo suyo, para que las dos
 * pantallas den la misma cifra del mismo gasto.
 */
object Prevision {

    /** Días de [mes] que ya cuentan a [hoy]: ninguno si no ha empezado, todos si ya acabó y, si no, hasta hoy incluido. */
    fun diasTranscurridos(mes: YearMonth, hoy: LocalDate): Int = when {
        hoy.isBefore(mes.atDay(1)) -> 0
        hoy.isAfter(mes.atEndOfMonth()) -> mes.lengthOfMonth()
        else -> hoy.dayOfMonth
    }

    /**
     * Previsión de lo que se habrá gastado al acabar [mes], con [gastado] hasta [hoy]. [mediaMensual] es la media de
     * ese mismo gasto en los meses previos, o null si no hay. null si el mes aún no ha empezado; en un mes ya
     * cerrado, la previsión es lo gastado. El último día del mes aún no está cerrado: lo gastado más los recibos que
     * faltan (el del día que aún no ha llegado, o uno atrasado).
     */
    fun finDeMes(gastado: Dinero, mes: YearMonth, hoy: LocalDate, mediaMensual: Dinero?, recibosQueFaltan: Dinero = Dinero.CERO): Proyeccion? {
        val transcurridos = diasTranscurridos(mes, hoy)
        if (transcurridos == 0) return null
        val cerrado = hoy.isAfter(mes.atEndOfMonth())
        return proyectar(gastado, transcurridos, mes.lengthOfMonth(), mediaMensual, if (cerrado) Dinero.CERO else recibosQueFaltan)
    }

    /**
     * Como [finDeMes], con los días ya contados: [transcurridos] de los [dias] del mes. Una media de cero (los meses
     * previos no tienen gasto de eso) no dice nada de lo que falta: cuenta como si no hubiera histórico.
     *
     * [recibosQueFaltan] son los recibos que aún faltan en el mes según *Próximos cargos* (de lo mismo que se prevé): la
     * previsión nunca baja de lo gastado más ellos. Así la hipoteca del 28, a día 25, no se queda fuera porque la media
     * de los días que quedan sea poca, y «Este mes» cuadra consigo mismo. La media ya los lleva dentro: no se suman
     * aparte, que irían dos veces. Con todos los días transcurridos, lo gastado más ellos (quien llama no los da en un mes
     * cerrado, en el que no falta nada).
     */
    fun proyectar(gastado: Dinero, transcurridos: Int, dias: Int, mediaMensual: Dinero?, recibosQueFaltan: Dinero = Dinero.CERO): Proyeccion {
        require(transcurridos in 1..dias) { "Días fuera del mes: $transcurridos de $dias" }
        val media = mediaMensual?.takeIf { it.centimos > 0 }
        val minimo = gastado + maxOf(recibosQueFaltan, Dinero.CERO)
        val sinMinimoRitmo = Analisis.escalar(gastado, dias.toLong(), transcurridos.toLong())
        val sinMinimoAjustada = media?.let { gastado + Analisis.escalar(it, (dias - transcurridos).toLong(), dias.toLong()) }
        val mandan = recibosQueFaltan.centimos > 0 && (sinMinimoAjustada ?: sinMinimoRitmo) < minimo
        return Proyeccion(
            gastado, transcurridos, dias, maxOf(sinMinimoRitmo, minimo), sinMinimoAjustada?.let { maxOf(it, minimo) },
            porRecibos = recibosQueFaltan.takeIf { mandan },
        )
    }
}
