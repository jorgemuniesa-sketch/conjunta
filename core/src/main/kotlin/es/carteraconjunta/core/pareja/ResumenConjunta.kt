package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.suma
import java.time.YearMonth

/** Los periodos en los que se mira la cuenta conjunta. */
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

/** Lo que ha entrado y salido de las cuentas conjuntas en un mes, las dos cifras en positivo. */
data class CifrasMes(val mes: YearMonth, val entra: Dinero, val sale: Dinero) {
    /** Lo que ha cambiado el saldo: lo que entra menos lo que sale. */
    val queda: Dinero get() = entra - sale
}

/**
 * Lo que ha pasado por las cuentas conjuntas en un periodo, en bruto: **todo** lo que entra y **todo** lo que sale, como
 * en el extracto del banco, también los traspasos y lo que va a invertir. Las cifras van en positivo salvo [queda].
 */
data class CifrasPeriodo(
    val periodo: Periodo,
    val meses: List<YearMonth>,
    val entra: Dinero,
    val sale: Dinero,
    /** [entra] por categoría, de mayor a menor. Una entrada sin categoría cuenta en otros ingresos. */
    val entradasPorCategoria: Map<Categoria, Dinero>,
    /** [sale] por categoría, de mayor a menor. Una salida sin categoría cuenta en otros gastos. */
    val salidasPorCategoria: Map<Categoria, Dinero>,
    /** Todos los movimientos del periodo, del más reciente al más antiguo. */
    val movimientos: List<Movimiento>,
) {
    /** Lo que ha cambiado el saldo de las cuentas conjuntas en el periodo. */
    val queda: Dinero get() = entra - sale

    /** Si en el periodo ha entrado o salido algo. */
    val conMovimiento: Boolean get() = movimientos.isNotEmpty()
}

/**
 * La cuenta conjunta en bruto (ver *Cuenta conjunta* en docs/PLAN.md): lo que entra, lo que sale y lo que queda en las
 * cuentas de titular conjunta, mes a mes y en tres periodos, con sus movimientos. No dice de quién es el dinero ni
 * compara a las dos personas: son las cifras del banco, sumadas.
 */
data class ResumenConjunta(
    val mes: YearMonth,
    /** Si hay alguna cuenta de titular conjunta. Sin ella no hay nada que contar. */
    val hayConjunta: Boolean,
    /** La suma de los saldos leídos de las cuentas conjuntas; null si de ninguna se ha leído el saldo. */
    val saldo: Dinero?,
    val periodos: Map<Periodo, CifrasPeriodo>,
    /** Las cifras de cada mes de la ventana, del más antiguo al más reciente. */
    val porMes: List<CifrasMes>,
) {
    fun de(periodo: Periodo): CifrasPeriodo = periodos.getValue(periodo)

    /** Las cifras de los meses que enseña el gráfico de [periodo], en orden. */
    fun grafico(periodo: Periodo): List<CifrasMes> {
        val porMes = porMes.associateBy { it.mes }
        return periodo.mesesDelGrafico(mes).map { porMes[it] ?: CifrasMes(it, Dinero.CERO, Dinero.CERO) }
    }

    /** Si en algún periodo ha entrado o salido algo. */
    val hayMovimiento: Boolean get() = periodos.values.any { it.conMovimiento }

    companion object {

        /** Los meses que hay que leer para calcular el resumen con [mes] como mes en curso, del primero al último. */
        fun ventana(mes: YearMonth): Pair<YearMonth, YearMonth> =
            Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.min() to mes

        /**
         * Suma los [movimientos] de las cuentas conjuntas de [cuentas]; los de las demás cuentas no cuentan. Ninguno se
         * deja fuera ni se reparte: lo que entra es la suma de las entradas, lo que sale la de las salidas, y lo que
         * queda, la diferencia, que es lo que ha cambiado el saldo.
         */
        fun calcular(movimientos: List<Movimiento>, cuentas: List<Cuenta>, mes: YearMonth): ResumenConjunta {
            val conjuntas = cuentas.filter { it.titular == Titular.CONJUNTA }
            val ids = conjuntas.map { it.id }.toSet()
            val (primero, ultimo) = ventana(mes)
            val suyos = movimientos
                .filter { it.cuentaId in ids && YearMonth.from(it.fecha) in primero..ultimo }
                .sortedWith(compareByDescending<Movimiento> { it.fecha }.thenBy { it.cuentaId }.thenBy { it.id })
            val porMes = suyos.groupBy { YearMonth.from(it.fecha) }

            val meses = Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.distinct().sorted()
            val cifrasMes = meses.map { m ->
                val delMes = porMes[m].orEmpty()
                CifrasMes(m, entradas(delMes).map { it.importe }.suma(), salidas(delMes).map { -it.importe }.suma())
            }
            val cifrasDe = cifrasMes.associateBy { it.mes }

            val periodos = Periodo.entries.associateWith { periodo ->
                val suyosMeses = periodo.meses(mes)
                // Los meses van del más antiguo al más reciente; los movimientos, al revés.
                val delPeriodo = suyosMeses.reversed().flatMap { porMes[it].orEmpty() }
                CifrasPeriodo(
                    periodo = periodo,
                    meses = suyosMeses,
                    entra = suyosMeses.map { cifrasDe.getValue(it).entra }.suma(),
                    sale = suyosMeses.map { cifrasDe.getValue(it).sale }.suma(),
                    entradasPorCategoria = porCategoria(entradas(delPeriodo), Categoria.OTROS_INGRESOS),
                    salidasPorCategoria = porCategoria(salidas(delPeriodo), Categoria.OTROS_GASTOS),
                    movimientos = delPeriodo,
                )
            }
            val saldos = conjuntas.mapNotNull { it.saldo }
            return ResumenConjunta(
                mes = mes,
                hayConjunta = conjuntas.isNotEmpty(),
                saldo = if (saldos.isEmpty()) null else saldos.suma(),
                periodos = periodos,
                porMes = cifrasMes,
            )
        }

        private fun entradas(movimientos: List<Movimiento>) = movimientos.filter { it.importe.centimos > 0 }

        private fun salidas(movimientos: List<Movimiento>) = movimientos.filter { it.importe.centimos < 0 }

        /** Suma en positivo por categoría y deja la de más importe primero; a igualdad, en el orden de [Categoria]. */
        private fun porCategoria(movimientos: List<Movimiento>, sinCategoria: Categoria): Map<Categoria, Dinero> {
            val suma = HashMap<Categoria, Long>()
            movimientos.forEach { m ->
                val categoria = m.categoria ?: sinCategoria
                suma[categoria] = Math.addExact(suma[categoria] ?: 0L, Math.absExact(m.importe.centimos))
            }
            return suma.entries
                .sortedWith(compareByDescending<Map.Entry<Categoria, Long>> { it.value }.thenBy { it.key.ordinal })
                .associate { it.key to Dinero(it.value) }
        }
    }
}
