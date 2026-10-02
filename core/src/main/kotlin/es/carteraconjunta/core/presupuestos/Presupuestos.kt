package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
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
    /** Gasto previsto a final de mes si se sigue al ritmo de lo que va de mes. */
    val proyeccion: Dinero,
    /** Días del mes que quedan, hoy incluido. */
    val diasRestantes: Int,
    val estado: EstadoPresupuesto,
) {
    val categoria: Categoria? get() = presupuesto.categoria
    val limite: Dinero get() = presupuesto.importe
    val pasado: Boolean get() = gastado > limite

    /** Aún no se ha pasado, pero a este ritmo se pasará antes de fin de mes. */
    val seVaAPasar: Boolean get() = !pasado && proyeccion > limite
}

/** Presupuestos mensuales por categoría, sobre los [TotalesMes] de core.categorias. Sin efectos secundarios. */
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
     * Progreso de los presupuestos de [vista] en el mes de [totales]. [hoy] decide cuántos días quedan: un mes pasado
     * está cerrado (la proyección es lo gastado) y en uno futuro quedan todos sus días.
     */
    fun progreso(presupuestos: List<Presupuesto>, totales: TotalesMes, vista: Vista, hoy: LocalDate): List<ProgresoPresupuesto> =
        vigentes(presupuestos, vista, totales.mes).map { p ->
            val gastado = if (p.categoria == null) totales.gastos else totales.gastosPorCategoria[p.categoria] ?: Dinero.CERO
            calcular(p, gastado, totales.mes, hoy)
        }

    /** Progreso de un presupuesto con lo gastado en [mes]. */
    fun calcular(presupuesto: Presupuesto, gastado: Dinero, mes: YearMonth, hoy: LocalDate): ProgresoPresupuesto {
        val limite = presupuesto.importe
        val restante = limite - gastado
        val diasMes = mes.lengthOfMonth()
        val actual = YearMonth.from(hoy)
        val (diasRestantes, proyeccion) = when {
            mes < actual -> 0 to gastado
            mes > actual -> diasMes to gastado
            else -> {
                val dia = hoy.dayOfMonth
                (diasMes - dia + 1) to escalar(gastado, diasMes.toLong(), dia.toLong())
            }
        }
        val ritmo = if (diasRestantes == 0 || restante.centimos <= 0) Dinero.CERO else Dinero(restante.centimos / diasRestantes)
        return ProgresoPresupuesto(
            presupuesto = presupuesto,
            gastado = gastado,
            restante = restante,
            porcentaje = porcentaje(gastado, limite),
            ritmoDiario = ritmo,
            proyeccion = proyeccion,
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

    /** gastado × total / transcurridos, redondeado a céntimos con las mitades alejándose de cero. */
    private fun escalar(gastado: Dinero, total: Long, transcurridos: Long): Dinero =
        Dinero(
            BigDecimal.valueOf(gastado.centimos).multiply(BigDecimal.valueOf(total))
                .divide(BigDecimal.valueOf(transcurridos), 0, RoundingMode.HALF_UP).longValueExact(),
        )
}
