package es.carteraconjunta.core.presupuestos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Desglose
import es.carteraconjunta.core.analisis.DesgloseDelMes
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.analisis.Recibos
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/**
 * El gasto del día a día de un mes en una vista: lo gastado según *Totales* sin los recibos, frente a lo habitual y,
 * si lo hay, frente a su presupuesto (ver *Gasto del día a día* en docs/PLAN.md). Todo en positivo.
 */
data class GastoDelDiaADia(
    val vista: Vista,
    val mes: YearMonth,
    val hoy: LocalDate,
    /** El gasto variable del mes: el de *Totales* sin los cargos de los recibos ni lo que los devuelve. */
    val gastado: Dinero,
    /** Lo que han sumado este mes los recibos, que no cuentan en [gastado]. */
    val recibos: Dinero,
    /** Cuántos cargos de recibos ha habido este mes. */
    val cargosDeRecibos: Int,
    /** Lo habitual a estas alturas del mes: la mediana de lo gastado hasta el mismo día en los meses previos. */
    val habitualHastaHoy: Dinero?,
    /** Lo habitual en un mes entero: la mediana del gasto variable de los meses previos. */
    val habitualDelMes: Dinero?,
    /** Cuántos meses previos hay para hablar de lo habitual (hasta [DiaADia.MESES]). */
    val mesesPrevios: Int,
    /** El presupuesto del día a día que vale este mes, si lo hay. */
    val presupuesto: Presupuesto?,
    /** Días del mes que quedan, hoy incluido; cero en un mes cerrado. */
    val diasRestantes: Int,
) {
    /** Contra qué se mide: el presupuesto si lo hay; si no, lo habitual en un mes entero. null si no hay ninguno. */
    val limite: Dinero? get() = presupuesto?.importe ?: habitualDelMes

    /** Se mide contra un presupuesto y no contra lo habitual. */
    val conPresupuesto: Boolean get() = presupuesto != null

    /** [limite] menos lo gastado; negativo si se ha pasado. */
    val restante: Dinero? get() = limite?.let { it - gastado }

    /** Lo que queda entre los días que quedan, hoy incluido, hacia abajo; cero si no queda nada o el mes acabó. */
    val ritmoDiario: Dinero? get() = restante?.let { r ->
        if (diasRestantes == 0 || r.centimos <= 0) Dinero.CERO else Dinero(r.centimos / diasRestantes)
    }

    val pasado: Boolean get() = limite?.let { gastado > it } ?: false

    /** Tanto por ciento de [limite] gastado, hacia abajo (como un presupuesto). */
    val porcentaje: Int? get() = limite?.let { Presupuestos.porcentaje(gastado, it) }

    /** El color de la barra, como un presupuesto. */
    val estado: EstadoPresupuesto? get() = limite?.let { Presupuestos.estado(gastado, it) }

    /** Lo gastado menos lo habitual a estas alturas: positivo si se lleva más. null si no se sabe lo habitual. */
    val frenteALoHabitual: Dinero? get() = habitualHastaHoy?.let { gastado - it }
}

/**
 * Reglas del gasto del día a día:
 *
 * - **Qué es.** El gasto del mes según *Totales* sin los cargos de ningún recibo ([Recibos]: los que se cobran y los que
 *   parecen cancelados; no los que alguien ha dicho que no son recibos) ni las devoluciones que los devuelven.
 * - **Lo habitual.** La mediana ([Analisis.habitual], la misma cuenta que los destacados de Inicio) de los [MESES]
 *   meses previos, desde el primero con movimientos de la vista, si hay al menos [MESES_MINIMOS]: a estas alturas, lo
 *   gastado del día 1 al mismo día (o al último, si ese mes era más corto; en un mes cerrado o el último día, el mes
 *   entero); y en un mes entero, todo el mes.
 * - **Contra qué se mide.** El presupuesto del día a día si lo hay; si no, lo habitual en un mes entero. Lo que queda
 *   y su ritmo diario se cuentan como en un presupuesto.
 */
object DiaADia {

    /** Meses previos que se miran para lo habitual. */
    const val MESES = 6

    /** Meses previos que hacen falta para hablar de lo habitual (los mismos que los destacados). */
    const val MESES_MINIMOS = 2

    /**
     * El gasto del día a día de [mes] en [vista]. [movimientos] tiene que traer [mes] y los [MESES] anteriores;
     * [recibos] son los de la vista ([es.carteraconjunta.core.analisis.PrevisionDelMes.recibos]) y [ocultos], lo que
     * alguien ha dicho que no es un recibo. [primeras], la fecha del primer movimiento guardado de cada cuenta, para el
     * primer mes completo ([Analisis.primerMes]); sin darla, sale de [movimientos].
     */
    fun calcular(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        mes: YearMonth,
        hoy: LocalDate,
        recibos: List<Recibo>,
        ocultos: Set<String>,
        presupuestos: List<Presupuesto>,
        primeras: Map<String, LocalDate>? = null,
    ): GastoDelDiaADia {
        val excluir = excluidos(recibos, ocultos)
        val deLaVista = Totales.deLaVista(movimientos, cuentas, vista)
        val porMes = deLaVista.groupBy { YearMonth.from(it.fecha) }
        val delMes = porMes[mes].orEmpty()
        val actual = YearMonth.from(hoy)
        // A estas alturas: hasta hoy en el mes en curso; en uno cerrado, o el último día, el mes entero.
        val hasta = if (mes == actual && hoy != mes.atEndOfMonth()) hoy.dayOfMonth else ULTIMO_DIA
        val primero = Analisis.primerMes(deLaVista, cuentas, vista, primeras)
        val previos = (1..MESES).map { mes.minusMonths(it.toLong()) }.filter { primero != null && !it.isBefore(primero) }
        val conHabitual = previos.size >= MESES_MINIMOS
        fun variable(lista: List<Movimiento>, m: YearMonth) = Totales.delMes(Colchones.sinRecibos(lista, excluir), cuentas, vista, m).gastos
        val gastado = variable(delMes, mes)
        val cargos = delMes.count { (it.cuentaId to it.id) in excluir }
        return GastoDelDiaADia(
            vista = vista,
            mes = mes,
            hoy = hoy,
            gastado = gastado,
            recibos = Totales.delMes(delMes, cuentas, vista, mes).gastos - gastado,
            cargosDeRecibos = cargos,
            habitualHastaHoy = if (!conHabitual) null else Analisis.habitual(
                previos.map { m -> variable(porMes[m].orEmpty().filter { it.fecha.dayOfMonth <= hasta }, m) },
            ),
            habitualDelMes = if (!conHabitual) null else Analisis.habitual(previos.map { m -> variable(porMes[m].orEmpty(), m) }),
            mesesPrevios = if (conHabitual) previos.size else 0,
            presupuesto = Presupuestos.delDiaADia(presupuestos, vista, mes),
            diasRestantes = when {
                mes < actual -> 0
                mes > actual -> mes.lengthOfMonth()
                else -> mes.lengthOfMonth() - hoy.dayOfMonth + 1
            },
        )
    }

    /**
     * De dónde sale el gasto del día a día de [mes]: el desglose de *Totales* de sus movimientos sin los recibos. Sus
     * gastos y devoluciones ([DesgloseDelMes.movimientos] de los gastos) suman exactamente [GastoDelDiaADia.gastado].
     */
    fun desglose(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        mes: YearMonth,
        recibos: List<Recibo>,
        ocultos: Set<String>,
    ): DesgloseDelMes = Desglose.delMes(Colchones.sinRecibos(movimientos, excluidos(recibos, ocultos)), cuentas, vista, mes)

    /** Cuenta e id de los cargos que no son del día a día: los de los recibos que se cobran y los que parecen cancelados. */
    fun excluidos(recibos: List<Recibo>, ocultos: Set<String>): Set<Pair<String, String>> {
        val grupos = Recibos.agrupar(recibos, ocultos)
        return Colchones.cargosDeRecibos(grupos.activos + grupos.cancelados)
    }

    private const val ULTIMO_DIA = 31
}
