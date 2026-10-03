package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.Traspasos
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
import java.time.YearMonth

/** Los periodos en los que se miran las aportaciones a la conjunta. */
enum class Periodo {
    ESTE_MES, ESTE_ANO, DOCE_MESES;

    /** Los meses del periodo, del más antiguo al más reciente, con [mes] como mes en curso. */
    fun meses(mes: YearMonth): List<YearMonth> = when (this) {
        ESTE_MES -> listOf(mes)
        // El año natural, de enero al mes en curso.
        ESTE_ANO -> (1..mes.monthValue).map { YearMonth.of(mes.year, it) }
        // El mes en curso y los once anteriores.
        DOCE_MESES -> (MESES_DOCE - 1 downTo 0L).map { mes.minusMonths(it) }
    }

    /**
     * Los meses que enseña el gráfico de barras: los del periodo, salvo en [ESTE_MES], que se pinta con los
     * [MESES_GRAFICO_DEL_MES] - 1 anteriores para que se pueda comparar.
     */
    fun mesesDelGrafico(mes: YearMonth): List<YearMonth> =
        if (this == ESTE_MES) (MESES_GRAFICO_DEL_MES - 1 downTo 0L).map { mes.minusMonths(it) } else meses(mes)

    companion object {
        const val MESES_DOCE = 12L
        const val MESES_GRAFICO_DEL_MES = 6L
    }
}

/** Lo de un mes: lo aportado por cada persona, lo sin identificar y los gastos de la conjunta. Todo en positivo. */
data class CifrasMes(
    val mes: YearMonth,
    val aportado: Map<Persona, Dinero>,
    val sinIdentificar: Dinero,
    val gastos: Dinero,
) {
    fun de(persona: Persona): Dinero = aportado[persona] ?: Dinero.CERO

    companion object {
        fun vacio(mes: YearMonth) = CifrasMes(mes, Persona.entries.associateWith { Dinero.CERO }, Dinero.CERO, Dinero.CERO)
    }
}

/** Lo de un periodo entero. Los importes van en positivo: [gastos] es lo que salió. */
data class CifrasPeriodo(
    val periodo: Periodo,
    val meses: List<YearMonth>,
    /** Lo aportado e identificado de cada persona. */
    val aportado: Map<Persona, Dinero>,
    /** Las aportaciones que no se sabe de quién son. No cuentan en el [equilibrio]. */
    val sinIdentificar: Dinero,
    /** Gastos de la vista conjunta en el periodo, según *Totales*: salidas que no son traspasos ni inversión. */
    val gastos: Dinero,
    val equilibrio: Equilibrio,
    /** Las aportaciones del periodo, de la más reciente a la más antigua. */
    val aportaciones: List<Aportacion>,
    /** Las entradas del periodo que no son aportaciones, de la más reciente a la más antigua. */
    val aparte: List<EntradaAparte>,
) {
    fun de(persona: Persona): Dinero = aportado[persona] ?: Dinero.CERO

    /** Lo aportado por las dos personas, sin lo sin identificar. */
    val identificado: Dinero get() = aportado.values.suma()

    /** Todo lo aportado, sepa o no de quién es. */
    val total: Dinero get() = identificado + sinIdentificar

    val pendientes: List<Aportacion> get() = aportaciones.filter { it.persona == null }

    val identificadas: List<Aportacion> get() = aportaciones.filter { it.persona != null }

    /** Lo aportado menos lo gastado: lo que ha crecido (o menguado) la conjunta en el periodo por lo que ponéis. */
    val diferencia: Dinero get() = total - gastos
}

/**
 * Todo lo que pintan la tarjeta de Inicio y la pantalla de la cuenta conjunta, calculado de una vez para los tres
 * periodos con [mes] como mes en curso.
 */
data class ResumenPareja(
    val mes: YearMonth,
    /** Si hay alguna cuenta de titular conjunta. Sin ella no hay nada que contar. */
    val hayConjunta: Boolean,
    val reparto: Reparto,
    val periodos: Map<Periodo, CifrasPeriodo>,
    /** Las cifras de cada mes de la ventana (el año natural y los últimos doce meses), del más antiguo al más reciente. */
    val porMes: List<CifrasMes>,
) {
    fun de(periodo: Periodo): CifrasPeriodo = periodos.getValue(periodo)

    /** Las cifras de los meses que enseña el gráfico de [periodo], en orden. */
    fun grafico(periodo: Periodo): List<CifrasMes> {
        val porMes = porMes.associateBy { it.mes }
        return periodo.mesesDelGrafico(mes).map { porMes[it] ?: CifrasMes.vacio(it) }
    }

    /** Si hay alguna aportación en algún periodo. */
    val hayAportaciones: Boolean get() = periodos.values.any { it.aportaciones.isNotEmpty() }

    companion object {

        /** Días de margen al leer: la otra pata de un traspaso puede caer unos días antes o después del periodo. */
        const val DIAS_DE_MARGEN = Traspasos.DIAS_MAXIMOS

        /** El primer y el último día de movimientos que hay que leer para calcular el resumen con [mes] como mes en curso. */
        fun ventana(mes: YearMonth): Pair<LocalDate, LocalDate> {
            val primerMes = Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.min()
            return primerMes.atDay(1).minusDays(DIAS_DE_MARGEN) to mes.atEndOfMonth().plusDays(DIAS_DE_MARGEN)
        }

        fun calcular(
            movimientos: List<Movimiento>,
            cuentas: List<Cuenta>,
            reglas: ReglasPareja,
            reparto: Reparto,
            mes: YearMonth,
        ): ResumenPareja {
            val entradas = Aportaciones.clasificar(movimientos, cuentas, reglas)
            val gastosPorMes = Totales.porMes(movimientos, cuentas, Vista.CONJUNTA).associate { it.mes to it.gastos }
            val aportacionesPorMes = entradas.aportaciones.groupBy { YearMonth.from(it.movimiento.fecha) }
            val apartePorMes = entradas.aparte.groupBy { YearMonth.from(it.movimiento.fecha) }

            val meses = Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.distinct().sorted()
            val porMes = meses.map { m ->
                val delMes = aportacionesPorMes[m].orEmpty()
                CifrasMes(
                    mes = m,
                    aportado = Persona.entries.associateWith { p -> delMes.filter { it.persona == p }.map { it.importe }.suma() },
                    sinIdentificar = delMes.filter { it.persona == null }.map { it.importe }.suma(),
                    gastos = gastosPorMes[m] ?: Dinero.CERO,
                )
            }
            val cifrasDe = porMes.associateBy { it.mes }

            val periodos = Periodo.entries.associateWith { periodo ->
                val suyos = periodo.meses(mes)
                val cifras = suyos.map(cifrasDe::getValue)
                val aportado = Persona.entries.associateWith { p -> cifras.map { it.de(p) }.suma() }
                CifrasPeriodo(
                    periodo = periodo,
                    meses = suyos,
                    aportado = aportado,
                    sinIdentificar = cifras.map { it.sinIdentificar }.suma(),
                    gastos = cifras.map { it.gastos }.suma(),
                    equilibrio = Equilibrio.calcular(aportado, reparto),
                    // Los meses van del más antiguo al más reciente y, dentro de cada uno, las entradas al revés.
                    aportaciones = suyos.reversed().flatMap { aportacionesPorMes[it].orEmpty() },
                    aparte = suyos.reversed().flatMap { apartePorMes[it].orEmpty() },
                )
            }
            return ResumenPareja(mes, Aportaciones.hayConjunta(cuentas), reparto, periodos, porMes)
        }
    }
}
