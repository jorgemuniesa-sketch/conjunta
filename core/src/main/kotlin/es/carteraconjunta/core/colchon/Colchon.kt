package es.carteraconjunta.core.colchon

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.analisis.Recibos
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * El colchón de una vista: lo que cuesta vivir un mes, cuántos meses cubre lo que hay en las cuentas y lo que conviene
 * apartar al mes para los recibos anuales e irregulares (ver *Colchón* en docs/PLAN.md). Es una cuenta con lo pasado:
 * no aparta ni mueve dinero, ni aconseja. Sin efectos secundarios y sin textos.
 */

/** Un mes de los que cuentan para lo que cuesta vivir: su gasto según *Totales*, partido en recibos y día a día. */
data class MesDeGasto(
    val mes: YearMonth,
    /** El gasto del mes según *Totales*. */
    val gastos: Dinero,
    /** Lo que es gasto variable: [gastos] sin los cargos de los recibos ni lo que los devuelve. */
    val variable: Dinero,
) {
    /** La parte de [gastos] que son recibos. */
    val recibos: Dinero get() = gastos - variable
}

/** Lo que cuesta vivir un mes en una vista. Todo en positivo. */
data class CosteDeVivir(
    /** Lo que suman al mes los recibos que se siguen cobrando, con los de cada año entre doce ([Recibo.alMes]). */
    val recibos: Dinero,
    /** Cuántos recibos son. */
    val cuantosRecibos: Int,
    /** La mediana del gasto variable de [meses]. */
    val variable: Dinero,
    /** Los meses que cuentan, del más antiguo al más reciente. */
    val meses: List<MesDeGasto>,
) {
    val total: Dinero get() = recibos + variable
}

/** Los recibos de cada año o de cada varios meses y lo que suman. Solo informa: no aparta nada. */
data class GastosAnuales(
    /** Los recibos, del que toca antes al que toca después. */
    val recibos: List<Recibo>,
    /** Lo que suman en un año. */
    val alAno: Dinero,
    /** [alAno] entre doce, al céntimo: lo que toca apartar al mes para pagarlos sin sustos. */
    val alMes: Dinero,
) {
    /** El siguiente que toca; si va con retraso, ese. */
    val proximo: Recibo? get() = recibos.firstOrNull()
    val vacio: Boolean get() = recibos.isEmpty()
}

/** El colchón de una vista en un día. */
data class Colchon(
    val vista: Vista,
    val hoy: LocalDate,
    /** Lo que cuesta vivir un mes; null si aún no se sabe (menos de [Colchones.MESES_MINIMOS] meses con datos). */
    val coste: CosteDeVivir?,
    /** Cuántos meses completos con movimientos hay de los [Colchones.MESES] que se miran. */
    val mesesConDatos: Int,
    /** Lo que hay en las cuentas de la vista: la suma de sus saldos. La cartera no cuenta. */
    val liquido: Dinero,
    /** Las cuentas de la vista con saldo, que son las que suman [liquido]. */
    val cuentas: List<Cuenta>,
    /** Cuántas cuentas de la vista no tienen saldo leído: no suman. */
    val cuentasSinSaldo: Int,
    /** La meta elegida, en meses (3, 6 o 12). */
    val meta: Int,
    val anuales: GastosAnuales,
) {
    /** Cuántos meses cubre [liquido], con un decimal y hacia abajo; null si no se sabe lo que cuesta un mes. */
    val mesesCubiertos: BigDecimal? get() = coste?.let { Colchones.mesesCubiertos(liquido, it.total) }

    /** Lo que haría falta para la meta: [meta] meses de lo que cuesta vivir. null si no se sabe. */
    val paraLaMeta: Dinero? get() = coste?.let { Dinero(Math.multiplyExact(it.total.centimos, meta.toLong())) }

    /** Lo que falta para la meta; cero si ya se ha cumplido. null si no se sabe. */
    val faltaParaLaMeta: Dinero? get() = paraLaMeta?.let { if (liquido >= it) Dinero.CERO else it - liquido }

    /** Lo que hay ya llega a la meta. */
    val metaCumplida: Boolean get() = faltaParaLaMeta == Dinero.CERO

    /** Cuántos meses completos más hacen falta para saber lo que cuesta vivir; cero si ya se sabe. */
    val mesesQueFaltan: Int get() = (Colchones.MESES_MINIMOS - mesesConDatos).coerceAtLeast(0)
}

/**
 * Reglas del colchón:
 *
 * - **Meses que cuentan.** Los [MESES] meses completos anteriores al de hoy, desde el primer mes con movimientos de la
 *   vista (un mes de antes de usar la app no es un mes sin gastos), como el análisis del mes. Con menos de
 *   [MESES_MINIMOS] no se sabe lo que cuesta vivir.
 * - **Recibos.** Los que se siguen cobrando ([Recibos]: activos y nuevos, sin los que alguien ha dicho que no lo son),
 *   cada uno con lo que cuesta al mes.
 * - **Gasto variable.** El de *Totales* de cada mes sin los cargos de ningún recibo (tampoco de los que parecen
 *   cancelados, que ya no se cobran) ni lo que devuelve uno de ellos; la mediana de esos meses. Con un número par de
 *   meses, la media de los dos del medio, al céntimo.
 * - **Meses cubiertos.** Lo líquido entre lo que cuesta vivir, con un decimal hacia abajo, y nunca menos de cero.
 */
object Colchones {

    /** Meses completos que se miran. */
    const val MESES = 6

    /** Con menos meses no se sabe lo que cuesta vivir. */
    const val MESES_MINIMOS = 3

    /** Las metas que se pueden elegir, en meses, y la de fábrica. */
    val METAS = listOf(3, 6, 12)
    const val META_DE_FABRICA = 6

    /** La meta guardada; si no hay o no es una de [METAS], la de fábrica. */
    fun meta(guardada: String?): Int = guardada?.trim()?.toIntOrNull()?.takeIf { it in METAS } ?: META_DE_FABRICA

    /**
     * El colchón de [vista] a [hoy]. [movimientos] tiene que traer al menos los [MESES] meses anteriores al de [hoy];
     * [recibos] son los recibos de la vista ([es.carteraconjunta.core.analisis.PrevisionDelMes.recibos]) y [ocultos], lo
     * que alguien ha dicho que no es un recibo.
     */
    fun calcular(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        recibos: List<Recibo>,
        ocultos: Set<String>,
        meta: Int,
        primeras: Map<String, LocalDate>? = null,
    ): Colchon {
        val grupos = Recibos.agrupar(recibos, ocultos)
        val deLaVista = cuentas.filter { vista.incluye(it.titular) }
        val conSaldo = deLaVista.filter { it.saldo != null }
        val meses = mesesQueCuentan(movimientos, cuentas, vista, hoy, primeras)
        val excluir = cargosDeRecibos(grupos.activos + grupos.cancelados)
        val delMes = meses.map { mes -> mesDeGasto(movimientos, cuentas, vista, mes, excluir) }
        val coste = if (delMes.size < MESES_MINIMOS) {
            null
        } else {
            CosteDeVivir(
                recibos = grupos.activos.map { it.alMes }.suma(),
                cuantosRecibos = grupos.activos.size,
                variable = mediana(delMes.map { it.variable }),
                meses = delMes,
            )
        }
        return Colchon(
            vista = vista,
            hoy = hoy,
            coste = coste,
            mesesConDatos = delMes.size,
            liquido = conSaldo.mapNotNull { it.saldo }.suma(),
            cuentas = conSaldo,
            cuentasSinSaldo = deLaVista.size - conSaldo.size,
            meta = if (meta in METAS) meta else META_DE_FABRICA,
            anuales = anuales(grupos.activos),
        )
    }

    /**
     * Los meses completos que cuentan, del más antiguo al más reciente: los [MESES] anteriores al de [hoy] desde el primer
     * mes completo de la vista ([Analisis.primerMes], con [primeras], la fecha del primer movimiento guardado de cada
     * cuenta, si se dan): un mes no cuenta si alguna cuenta de la vista lo empieza a medias o empieza después.
     */
    fun mesesQueCuentan(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        primeras: Map<String, LocalDate>? = null,
    ): List<YearMonth> {
        val primero = Analisis.primerMes(Totales.deLaVista(movimientos, cuentas, vista), cuentas, vista, primeras) ?: return emptyList()
        val actual = YearMonth.from(hoy)
        return (MESES downTo 1).map { actual.minusMonths(it.toLong()) }.filter { !it.isBefore(primero) }
    }

    /**
     * Los recibos de cada año o de cada varios meses que se siguen cobrando, del que toca antes al que toca después
     * (a igualdad, el más caro), con lo que suman al año y lo que toca apartar al mes.
     */
    fun anuales(activos: List<Recibo>): GastosAnuales {
        val lista = activos.filter { it.cadaMeses > 1 }
            .sortedWith(compareBy<Recibo> { it.siguiente }.thenByDescending { it.alAno }.thenBy { it.nombre }.thenBy { it.id })
        val alAno = lista.map { it.alAno }.suma()
        return GastosAnuales(lista, alAno, if (lista.isEmpty()) Dinero.CERO else Analisis.media(listOf(alAno), 12))
    }

    /**
     * El gasto de [mes] en [vista] según *Totales* y su parte variable: sin los movimientos de [excluir] (cuenta e id)
     * ni las devoluciones que los devuelven.
     */
    fun mesDeGasto(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, mes: YearMonth, excluir: Set<Pair<String, String>>): MesDeGasto {
        val delMes = Totales.deLaVista(movimientos, cuentas, vista).filter { YearMonth.from(it.fecha) == mes }
        return MesDeGasto(
            mes = mes,
            gastos = Totales.delMes(delMes, cuentas, vista, mes).gastos,
            variable = Totales.delMes(sinRecibos(delMes, excluir), cuentas, vista, mes).gastos,
        )
    }

    /** Cuenta e id de cada cargo de [recibos]. */
    fun cargosDeRecibos(recibos: List<Recibo>): Set<Pair<String, String>> =
        recibos.flatMapTo(HashSet()) { r -> r.cobros.map { r.cuentaId to it.movimientoId } }

    /**
     * [movimientos] sin los cargos de [excluir] (cuenta e id) ni las devoluciones que los devuelven (su `pair_id` es
     * `devolucion|cuenta|id del gasto`, ver [Devoluciones]).
     */
    fun sinRecibos(movimientos: List<Movimiento>, excluir: Set<Pair<String, String>>): List<Movimiento> {
        if (excluir.isEmpty()) return movimientos
        return movimientos.filter { m -> (m.cuentaId to m.id) !in excluir && Devoluciones.gastoDe(m) !in excluir }
    }

    /** Lo líquido entre lo que cuesta un mes, con un decimal hacia abajo; nunca menos de cero. null si un mes no cuesta nada. */
    fun mesesCubiertos(liquido: Dinero, alMes: Dinero): BigDecimal? {
        if (alMes.centimos <= 0) return null
        if (liquido.centimos <= 0) return BigDecimal.ZERO.setScale(1)
        return BigDecimal.valueOf(liquido.centimos).divide(BigDecimal.valueOf(alMes.centimos), 1, RoundingMode.DOWN)
    }

    /** La mediana de [importes]: con un número par, la media de los dos del medio, al céntimo. Cero si no hay ninguno. */
    fun mediana(importes: List<Dinero>): Dinero {
        if (importes.isEmpty()) return Dinero.CERO
        val orden = importes.sorted()
        val medio = orden.size / 2
        return if (orden.size % 2 == 1) orden[medio] else Analisis.media(listOf(orden[medio - 1], orden[medio]), 2)
    }
}
