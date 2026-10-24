package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria

/**
 * El ahorro del mes contando con lo que aún tiene que llegar (ver *Este mes en Inicio* en docs/PLAN.md). Antes de cobrar,
 * lo que va de mes sale casi siempre en negativo aunque el mes vaya a acabar bien: la nómina del 28 aún no ha llegado.
 *
 * La previsión es la de *Próximos cargos* ([PrevisionDelMes]), la misma que enseña esa tarjeta: el ahorro de hoy, más los
 * ingresos que faltan, menos los recibos que faltan. Los traspasos y la inversión no cuentan, como en el ahorro. El gasto
 * del día a día no se prevé (tampoco en Próximos cargos ni en el calendario).
 */
data class AhorroPrevisto(
    /** El ahorro de lo que va de mes, el de *Totales*. */
    val ahorro: Dinero,
    /** [ahorro] más [ingresos] menos [cargos]. */
    val previsto: Dinero,
    /** Los ingresos que faltan, del más próximo al más lejano. Nunca vacío. */
    val ingresos: List<Previsto>,
    /** Los recibos y suscripciones que faltan. */
    val cargos: List<Previsto>,
) {
    /** El único ingreso que falta, si es uno solo: «la nómina del 28». */
    val unico: Previsto? get() = ingresos.singleOrNull()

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
            return AhorroPrevisto(
                ahorro = totales.ahorro,
                previsto = totales.ahorro + prevision.totalIngresos - prevision.totalCargos,
                ingresos = prevision.ingresos,
                cargos = prevision.cargos,
            )
        }
    }
}
