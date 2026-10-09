package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.Traspasos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.LocalDate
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

/**
 * Lo que pasa por la cuenta conjunta en un tramo de tiempo: lo que **entra** (lo que pone cada uno, lo que no se sabe
 * de quién es y las demás entradas), lo que **sale** (los gastos, por categoría) y lo que **queda**. Son las cuentas de
 * vuestro dinero común, no de quién pone más: no se comparan las dos personas. Los importes van en positivo salvo
 * [queda], que lleva su signo.
 */
interface FlujoConjunta {
    /** Lo aportado e identificado de cada persona: de dónde viene el dinero de la casa. */
    val aportado: Map<Persona, Dinero>

    /** Las aportaciones que no se sabe de quién son. */
    val sinIdentificar: Dinero

    /**
     * Lo que entra y no pone ninguno de los dos: intereses, devoluciones y abonos de comercios, y lo que alguien ha
     * dicho a mano que no es una aportación. Lo que llega de otra cuenta conjunta no entra: es dinero que ya estaba.
     */
    val otrasEntradas: Dinero

    /** Gastos de la vista conjunta según *Totales*: salidas que no son traspasos ni inversión. */
    val gastos: Dinero

    /** Los [gastos] por categoría, de mayor a menor. */
    val gastosPorCategoria: Map<Categoria, Dinero>

    /**
     * Lo que ha salido de la conjunta sin ser un gasto hacia otras cuentas, vuestras o que la app no ve: traspasos e
     * inversión. No resta de lo que queda (no es un gasto), pero explica por qué el saldo no ha crecido tanto. Lo que va
     * a otra cuenta conjunta no cuenta: sigue en la conjunta.
     */
    val aOtrasCuentas: Dinero

    fun de(persona: Persona): Dinero = aportado[persona] ?: Dinero.CERO

    /** Lo aportado por las dos personas, sin lo sin identificar. */
    val identificado: Dinero get() = aportado.values.suma()

    /** Todo lo aportado, se sepa o no de quién es. */
    val totalAportado: Dinero get() = identificado + sinIdentificar

    /** Todo lo que entra: lo aportado y las demás entradas. */
    val entra: Dinero get() = totalAportado + otrasEntradas

    /** Lo que entra menos lo que se gasta: lo que la conjunta ahorra. */
    val queda: Dinero get() = entra - gastos
}

/** Lo de un mes. */
data class CifrasMes(
    val mes: YearMonth,
    override val aportado: Map<Persona, Dinero>,
    override val sinIdentificar: Dinero,
    override val otrasEntradas: Dinero,
    override val gastos: Dinero,
    override val gastosPorCategoria: Map<Categoria, Dinero>,
    override val aOtrasCuentas: Dinero,
) : FlujoConjunta {
    companion object {
        fun vacio(mes: YearMonth) = CifrasMes(
            mes, Persona.entries.associateWith { Dinero.CERO }, Dinero.CERO, Dinero.CERO, Dinero.CERO, emptyMap(), Dinero.CERO,
        )
    }
}

/** Lo de un periodo entero, con sus entradas una a una. */
data class CifrasPeriodo(
    val periodo: Periodo,
    val meses: List<YearMonth>,
    override val aportado: Map<Persona, Dinero>,
    override val sinIdentificar: Dinero,
    override val otrasEntradas: Dinero,
    override val gastos: Dinero,
    override val gastosPorCategoria: Map<Categoria, Dinero>,
    override val aOtrasCuentas: Dinero,
    /** Las aportaciones del periodo, de la más reciente a la más antigua. */
    val aportaciones: List<Aportacion>,
    /** Las entradas del periodo que no son aportaciones, de la más reciente a la más antigua. */
    val aparte: List<EntradaAparte>,
) : FlujoConjunta {

    val pendientes: List<Aportacion> get() = aportaciones.filter { it.persona == null }

    val identificadas: List<Aportacion> get() = aportaciones.filter { it.persona != null }

    /** Si en el periodo ha entrado o salido algo de la conjunta. */
    val conMovimiento: Boolean get() = entra != Dinero.CERO || gastos != Dinero.CERO || aOtrasCuentas != Dinero.CERO
}

/**
 * Todo lo que pintan la tarjeta de Inicio y la pantalla de la cuenta conjunta, calculado de una vez para los tres
 * periodos con [mes] como mes en curso.
 */
data class ResumenPareja(
    val mes: YearMonth,
    /** Si hay alguna cuenta de titular conjunta. Sin ella no hay nada que contar. */
    val hayConjunta: Boolean,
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

    /** Si en algún periodo ha entrado o salido algo de la conjunta. */
    val hayMovimiento: Boolean get() = periodos.values.any { it.conMovimiento }

    companion object {

        /** Días de margen al leer: la otra pata de un traspaso puede caer unos días antes o después del periodo. */
        const val DIAS_DE_MARGEN = Traspasos.DIAS_MAXIMOS

        /** El primer y el último día de movimientos que hay que leer para calcular el resumen con [mes] como mes en curso. */
        fun ventana(mes: YearMonth): Pair<LocalDate, LocalDate> {
            val primerMes = Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.min()
            return primerMes.atDay(1).minusDays(DIAS_DE_MARGEN) to mes.atEndOfMonth().plusDays(DIAS_DE_MARGEN)
        }

        fun calcular(movimientos: List<Movimiento>, cuentas: List<Cuenta>, reglas: ReglasPareja, mes: YearMonth): ResumenPareja {
            val entradas = Aportaciones.clasificar(movimientos, cuentas, reglas)
            val totales = Totales.porMes(movimientos, cuentas, Vista.CONJUNTA).associateBy { it.mes }
            val aportacionesPorMes = entradas.aportaciones.groupBy { YearMonth.from(it.movimiento.fecha) }
            val apartePorMes = entradas.aparte.groupBy { YearMonth.from(it.movimiento.fecha) }
            val aOtrasPorMes = aOtrasCuentas(movimientos, cuentas).groupBy { YearMonth.from(it.fecha) }

            val meses = Periodo.entries.flatMap { it.meses(mes) + it.mesesDelGrafico(mes) }.distinct().sorted()
            val porMes = meses.map { m ->
                val delMes = aportacionesPorMes[m].orEmpty()
                CifrasMes(
                    mes = m,
                    aportado = Persona.entries.associateWith { p -> delMes.filter { it.persona == p }.map { it.importe }.suma() },
                    sinIdentificar = delMes.filter { it.persona == null }.map { it.importe }.suma(),
                    otrasEntradas = otrasEntradas(apartePorMes[m].orEmpty()),
                    gastos = totales[m]?.gastos ?: Dinero.CERO,
                    gastosPorCategoria = ordenar(totales[m]?.gastosPorCategoria.orEmpty()),
                    aOtrasCuentas = aOtrasPorMes[m].orEmpty().map { -it.importe }.suma(),
                )
            }
            val cifrasDe = porMes.associateBy { it.mes }

            val periodos = Periodo.entries.associateWith { periodo ->
                val suyos = periodo.meses(mes)
                val cifras = suyos.map(cifrasDe::getValue)
                CifrasPeriodo(
                    periodo = periodo,
                    meses = suyos,
                    aportado = Persona.entries.associateWith { p -> cifras.map { it.de(p) }.suma() },
                    sinIdentificar = cifras.map { it.sinIdentificar }.suma(),
                    otrasEntradas = cifras.map { it.otrasEntradas }.suma(),
                    gastos = cifras.map { it.gastos }.suma(),
                    gastosPorCategoria = sumarPorCategoria(cifras.map { it.gastosPorCategoria }),
                    aOtrasCuentas = cifras.map { it.aOtrasCuentas }.suma(),
                    // Los meses van del más antiguo al más reciente y, dentro de cada uno, las entradas al revés.
                    aportaciones = suyos.reversed().flatMap { aportacionesPorMes[it].orEmpty() },
                    aparte = suyos.reversed().flatMap { apartePorMes[it].orEmpty() },
                )
            }
            return ResumenPareja(mes, Aportaciones.hayConjunta(cuentas), periodos, porMes)
        }

        /** Lo que entra sin ser una aportación, salvo lo que llega de otra cuenta conjunta, que ya era de la conjunta. */
        private fun otrasEntradas(aparte: List<EntradaAparte>): Dinero =
            aparte.filter { it.motivo != MotivoAparte.ENTRE_CONJUNTAS }.map { it.movimiento.importe }.suma()

        /**
         * Las salidas de las cuentas conjuntas que no son gasto ([Totales.cambiaDeSitio]: traspaso o inversión) y van a
         * otra cuenta: la de una persona, una que la app no ve o la cartera. Las que van a otra cuenta conjunta no salen
         * de la conjunta.
         */
        private fun aOtrasCuentas(movimientos: List<Movimiento>, cuentas: List<Cuenta>): List<Movimiento> {
            val titulares = cuentas.associate { it.id to it.titular }
            val entradasPorPar = HashMap<String, Movimiento>()
            movimientos.forEach { m -> if (m.parId != null && m.importe.centimos > 0) entradasPorPar[m.parId] = m }
            return movimientos.filter { m ->
                m.importe.centimos < 0 && titulares[m.cuentaId] == Titular.CONJUNTA && Totales.cambiaDeSitio(m) &&
                    m.parId?.let(entradasPorPar::get)?.let { titulares[it.cuentaId] } != Titular.CONJUNTA
            }
        }

        /** Suma categoría a categoría y deja la de más gasto primero; a igualdad, en el orden de [Categoria]. */
        private fun sumarPorCategoria(meses: List<Map<Categoria, Dinero>>): Map<Categoria, Dinero> {
            val suma = HashMap<Categoria, Dinero>()
            meses.forEach { delMes -> delMes.forEach { (categoria, importe) -> suma[categoria] = (suma[categoria] ?: Dinero.CERO) + importe } }
            return ordenar(suma)
        }

        internal fun ordenar(porCategoria: Map<Categoria, Dinero>): Map<Categoria, Dinero> =
            porCategoria.entries
                .sortedWith(compareByDescending<Map.Entry<Categoria, Dinero>> { it.value }.thenBy { it.key.ordinal })
                .associate { it.key to it.value }
    }
}
