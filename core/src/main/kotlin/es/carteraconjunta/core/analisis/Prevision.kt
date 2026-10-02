package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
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
     * cerrado, la previsión es lo gastado.
     */
    fun finDeMes(gastado: Dinero, mes: YearMonth, hoy: LocalDate, mediaMensual: Dinero?): Proyeccion? {
        val transcurridos = diasTranscurridos(mes, hoy)
        return if (transcurridos == 0) null else proyectar(gastado, transcurridos, mes.lengthOfMonth(), mediaMensual)
    }

    /**
     * Como [finDeMes], con los días ya contados: [transcurridos] de los [dias] del mes. Una media de cero (los meses
     * previos no tienen gasto de eso) no dice nada de lo que falta: cuenta como si no hubiera histórico.
     */
    fun proyectar(gastado: Dinero, transcurridos: Int, dias: Int, mediaMensual: Dinero?): Proyeccion {
        require(transcurridos in 1..dias) { "Días fuera del mes: $transcurridos de $dias" }
        val media = mediaMensual?.takeIf { it.centimos > 0 }
        if (transcurridos == dias) return Proyeccion(gastado, dias, dias, gastado, media?.let { gastado })
        val ritmo = Analisis.escalar(gastado, dias.toLong(), transcurridos.toLong())
        val ajustada = media?.let { gastado + Analisis.escalar(it, (dias - transcurridos).toLong(), dias.toLong()) }
        return Proyeccion(gastado, transcurridos, dias, ritmo, ajustada)
    }
}
