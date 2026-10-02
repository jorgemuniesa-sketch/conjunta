package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Prevision
import es.carteraconjunta.core.analisis.ResumenMes
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Presupuesto mensual de gasto de una [vista]. [categoria] null es el presupuesto del gasto total del mes. Vale desde
 * el mes [desde] hasta el siguiente presupuesto de la misma vista y categoría.
 */
data class Presupuesto(
    val id: String,
    val vista: Vista,
    val categoria: Categoria?,
    val importe: Dinero,
    val desde: YearMonth,
)

/** Color de la barra: verde por debajo del 75 %, ámbar del 75 % al 100 % y rojo por encima. */
enum class EstadoPresupuesto { VERDE, AMBAR, ROJO }

/** Cómo va un presupuesto en un mes. Todos los importes en positivo salvo [restante], que es negativo si se pasó. */
data class ProgresoPresupuesto(
    val presupuesto: Presupuesto,
    val gastado: Dinero,
    /** Presupuesto menos gastado; negativo si ya se pasó. */
    val restante: Dinero,
    /** Tanto por ciento gastado, redondeado hacia abajo (puede pasar de 100). */
    val porcentaje: Int,
    /** Lo que se puede gastar cada día que queda (hoy incluido) sin pasarse; cero si no queda nada o el mes acabó. */
    val ritmoDiario: Dinero,
    /**
     * Gasto previsto a fin de mes: la misma previsión que el análisis del mes ([Prevision.finDeMes]). En un mes
     * cerrado o que aún no ha empezado, lo gastado.
     */
    val proyeccion: Dinero,
    /** Días del mes que quedan, hoy incluido. */
    val diasRestantes: Int,
    val estado: EstadoPresupuesto,
) {
    val categoria: Categoria? get() = presupuesto.categoria
    val limite: Dinero get() = presupuesto.importe
    val pasado: Boolean get() = gastado > limite

    /** Aún no se ha pasado, pero la previsión de fin de mes pasa del límite. */
    val seVaAPasar: Boolean get() = !pasado && proyeccion > limite
}

/**
 * Presupuestos mensuales por categoría, sobre los [TotalesMes] de core.categorias y el [ResumenMes] de core.analisis.
 * Sin efectos secundarios.
 */
object Presupuestos {

    /** Id de la categoría que representa el gasto total del mes. */
    const val TODOS = "todos"

    /** Por debajo de este tanto por ciento la barra es verde. */
    const val UMBRAL_AMBAR = 75

    /** Id determinista: el mismo presupuesto creado en los dos móviles es una sola fila. */
    fun id(vista: Vista, categoria: Categoria?, desde: YearMonth): String =
        "${vista.name.lowercase()}:${categoria?.id ?: TODOS}:$desde"

    /** Las categorías a las que se puede poner presupuesto: los gastos (sin ingresos, traspasos ni inversión). */
    val CATEGORIAS_DE_GASTO: List<Categoria> = Categoria.entries.filter {
        it !in setOf(Categoria.NOMINA, Categoria.INTERESES, Categoria.OTROS_INGRESOS, Categoria.TRASPASO, Categoria.INVERSION)
    }

    /**
     * El presupuesto que vale en [mes] para cada categoría de [vista]: el de `desde` más reciente que no sea posterior
     * a [mes]. El del total va primero y después en el orden de [Categoria].
     */
    fun vigentes(presupuestos: List<Presupuesto>, vista: Vista, mes: YearMonth): List<Presupuesto> =
        presupuestos
            .filter { it.vista == vista && it.desde <= mes }
            .groupBy { it.categoria }
            .mapNotNull { (_, tramos) -> tramos.maxByOrNull { it.desde } }
            .sortedBy { it.categoria?.ordinal ?: -1 }

    /**
     * Progreso de los presupuestos de [vista] en el mes de [resumen]. Lo gastado y la media de los meses previos de
     * cada presupuesto salen del mismo resumen que pinta el análisis, así que la previsión del gasto total coincide
     * con la de esa pantalla. [hoy] decide cuántos días quedan: un mes pasado está cerrado y en uno futuro quedan
     * todos sus días.
     */
    fun progreso(presupuestos: List<Presupuesto>, resumen: ResumenMes, vista: Vista, hoy: LocalDate): List<ProgresoPresupuesto> {
        val totales = resumen.totales
        return vigentes(presupuestos, vista, resumen.mes).map { p ->
            val gastado = if (p.categoria == null) totales.gastos else totales.gastosPorCategoria[p.categoria] ?: Dinero.CERO
            calcular(p, gastado, resumen.mes, hoy, resumen.mediaDeGasto(p.categoria))
        }
    }

    /**
     * Progreso de un presupuesto con lo gastado en [mes]. [mediaMensual] es el gasto medio de los meses previos en
     * lo mismo que mide el presupuesto, o null si no hay histórico: entonces la previsión sigue el ritmo del mes.
     */
    fun calcular(presupuesto: Presupuesto, gastado: Dinero, mes: YearMonth, hoy: LocalDate, mediaMensual: Dinero?): ProgresoPresupuesto {
        val limite = presupuesto.importe
        val restante = limite - gastado
        val diasMes = mes.lengthOfMonth()
        val actual = YearMonth.from(hoy)
        val diasRestantes = when {
            mes < actual -> 0
            mes > actual -> diasMes
            else -> diasMes - hoy.dayOfMonth + 1
        }
        val ritmo = if (diasRestantes == 0 || restante.centimos <= 0) Dinero.CERO else Dinero(restante.centimos / diasRestantes)
        return ProgresoPresupuesto(
            presupuesto = presupuesto,
            gastado = gastado,
            restante = restante,
            porcentaje = porcentaje(gastado, limite),
            ritmoDiario = ritmo,
            proyeccion = Prevision.finDeMes(gastado, mes, hoy, mediaMensual)?.estimada ?: gastado,
            diasRestantes = diasRestantes,
            estado = estado(gastado, limite),
        )
    }

    /** Verde por debajo del 75 %, ámbar hasta el 100 % incluido y rojo por encima. Se compara en céntimos exactos. */
    fun estado(gastado: Dinero, limite: Dinero): EstadoPresupuesto = when {
        limite.centimos <= 0 -> if (gastado.centimos > 0) EstadoPresupuesto.ROJO else EstadoPresupuesto.VERDE
        Math.multiplyExact(gastado.centimos, 100L) < Math.multiplyExact(limite.centimos, UMBRAL_AMBAR.toLong()) ->
            EstadoPresupuesto.VERDE
        gastado <= limite -> EstadoPresupuesto.AMBAR
        else -> EstadoPresupuesto.ROJO
    }

    /** Tanto por ciento gastado redondeado hacia abajo; con un límite de cero, 0 si no se gastó nada y 100 si sí. */
    fun porcentaje(gastado: Dinero, limite: Dinero): Int {
        if (limite.centimos <= 0) return if (gastado.centimos > 0) 100 else 0
        val p = BigDecimal.valueOf(gastado.centimos).multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(limite.centimos), 0, RoundingMode.DOWN)
        return p.toInt().coerceAtLeast(0)
    }

    /** Suma de lo presupuestado por categorías (sin el del total), para comparar con el presupuesto total. */
    fun sumaPorCategorias(presupuestos: List<Presupuesto>): Dinero =
        presupuestos.filter { it.categoria != null }.fold(Dinero.CERO) { acc, p -> acc + p.importe }
}
