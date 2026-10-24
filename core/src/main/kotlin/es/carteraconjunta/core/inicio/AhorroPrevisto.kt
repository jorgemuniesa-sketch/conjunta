package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.suma
import java.time.YearMonth

/**
 * Cómo acabaría el ahorro del mes contando con lo que aún tiene que llegar (ver *El ahorro antes de cobrar* en
 * docs/PLAN.md). Antes de cobrar, lo que va de mes sale casi siempre en negativo aunque el mes vaya a acabar bien: la
 * nómina del 28 aún no ha llegado.
 *
 * Es lo que entra en el mes (lo de hoy más los ingresos que faltan de *Próximos cargos*, [PrevisionDelMes.ingresos])
 * menos la previsión de gasto a fin de mes ([PrevisionDelMes.gastoPrevisto]: la del análisis y los presupuestos, «Previsión
 * a fin de mes», que ya lleva dentro los recibos que suelen faltar). Así «Este mes» cuadra consigo mismo: ingresos
 * previstos menos gasto previsto. Los recibos que faltan de *Próximos cargos* no se suman aparte, que irían dos veces:
 * solo cuentan si suman más que lo que la previsión añade a lo gastado (o si no hay previsión). Los traspasos y la
 * inversión no cuentan, como en el ahorro.
 */
data class AhorroPrevisto(
    /** El ahorro de lo que va de mes, el de *Totales*. */
    val ahorro: Dinero,
    /** [ahorro] más [ingresos] menos [gastoQueFalta]: lo que entra en el mes menos lo que se prevé gastar en él. */
    val previsto: Dinero,
    /** Los ingresos que faltan, del más próximo al más lejano. Nunca vacío. */
    val ingresos: List<Previsto>,
    /**
     * Lo que se prevé gastar aún en el mes: la previsión de gasto a fin de mes menos lo gastado, o los recibos que faltan
     * si suman más. Nunca negativo.
     */
    val gastoQueFalta: Dinero = Dinero.CERO,
    /** El mes de [ahorro]; null si no se sabe (entonces el día de [unico] se da por de este mes). */
    val mes: YearMonth? = null,
) {
    /** El único ingreso que falta, si es uno solo: «la nómina del 28». */
    val unico: Previsto? get() = ingresos.singleOrNull()

    /**
     * El día del mes de [unico], si llega este mes: «la nómina del 28». null si no hay uno solo o si es uno del mes pasado
     * que llega con retraso (el del 30 de septiembre, a primeros de octubre): entonces se dice «la nómina que falta», que
     * «del 30» a día 2 confunde.
     */
    val diaDelUnico: Int? get() = unico?.fecha?.takeIf { mes == null || YearMonth.from(it) == mes }?.dayOfMonth

    /** Lo que falta por entrar son nóminas. */
    val soloNominas: Boolean get() = ingresos.all { it.categoria == Categoria.NOMINA }

    /**
     * El ahorro de hoy es negativo, pero con lo que falta acaba en cero o más: no es momento de pintarlo en rojo, es que
     * aún no se ha cobrado.
     */
    val antesDeCobrar: Boolean get() = ahorro.esNegativo && !previsto.esNegativo

    companion object {
        /**
         * La previsión del ahorro de [totales] con lo que falta de [prevision], o null si no falta ningún ingreso (entonces
         * el ahorro de hoy ya dice cómo va el mes) o si las dos no son del mismo mes.
         */
        fun de(totales: TotalesMes, prevision: PrevisionDelMes?): AhorroPrevisto? {
            if (prevision == null || prevision.mes != totales.mes || prevision.ingresos.isEmpty()) return null
            // Lo que se prevé gastar aún: lo que añade la previsión de gasto a lo gastado, que ya lleva los recibos que
            // suelen faltar; si los que faltan de verdad suman más (la hipoteca del 28 a día 25), ellos, que no se cuentan
            // dos veces.
            val recibos = prevision.cargos.map { it.importe }.suma()
            val falta = maxOf(prevision.gastoPrevisto?.let { it - totales.gastos } ?: Dinero.CERO, recibos)
            return AhorroPrevisto(
                ahorro = totales.ahorro,
                previsto = totales.ahorro + prevision.totalIngresos - falta,
                ingresos = prevision.ingresos,
                gastoQueFalta = falta,
                mes = totales.mes,
            )
        }
    }
}
