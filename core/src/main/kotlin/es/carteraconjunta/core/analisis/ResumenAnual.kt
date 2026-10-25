package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** El gasto de una categoría en un año. */
data class CategoriaAnual(
    val categoria: Categoria,
    val gasto: Dinero,
    /** Parte de lo gastado en el año entre todas las categorías, en tanto por ciento con un decimal. */
    val peso: BigDecimal,
)

/**
 * Un año natural en una vista, con las reglas de *Totales*: los traspasos no cuentan y la inversión va aparte de los
 * gastos. Las sumas son de todo el año (en el año en curso, hasta hoy); las medias y el mes de más y de menos gasto
 * salen solo de [mesesContados].
 */
data class ResumenAnual(
    val ano: Int,
    val vista: Vista,
    /** Los doce meses, de enero a diciembre; los que no tienen movimientos (o aún no han llegado) van a cero. */
    val meses: List<TotalesMes>,
    val ingresos: Dinero,
    val gastos: Dinero,
    /** Salidas de inversión del año, aparte de los gastos. */
    val invertido: Dinero,
    /** Categorías con gasto en el año, de mayor a menor. */
    val categorias: List<CategoriaAnual>,
    /**
     * Los meses que entran en las medias: los del año desde el primer mes con movimientos de la vista y, en el año en
     * curso, hasta el último mes cerrado. Si aún no hay ninguno cerrado, el mes en curso.
     */
    val mesesContados: List<YearMonth>,
    /**
     * Medias al mes de [mesesContados]; null si no hay ninguno. La de ingresos, sin las devoluciones que entran como
     * ingreso ([TotalesMes.ingresosSinDevoluciones]): son extraordinarias y no dicen lo que entra un mes cualquiera.
     */
    val mediaIngresos: Dinero?,
    val mediaGastos: Dinero?,
    /** El mes de [mesesContados] con más gasto; null si hay menos de dos o ninguno tiene gastos. */
    val mesMasGasto: TotalesMes?,
    /** El mes de [mesesContados] con menos gasto, sin contar [mesMasGasto]; null si no hay mes de más gasto. */
    val mesMenosGasto: TotalesMes?,
) {
    val ahorro: Dinero get() = ingresos - gastos

    /** Ahorro sobre ingresos, en tanto por ciento con un decimal; null sin ingresos. */
    val tasaAhorro: BigDecimal? get() = Analisis.porcentaje(ahorro, ingresos)

    val mediaAhorro: Dinero? get() = if (mediaIngresos != null && mediaGastos != null) mediaIngresos - mediaGastos else null

    /** Si el año tiene algún ingreso, gasto o inversión en la vista. */
    val hayDatos: Boolean get() = ingresos != Dinero.CERO || gastos != Dinero.CERO || invertido != Dinero.CERO

    companion object {

        /**
         * El resumen de [ano] en [vista]. [movimientos] trae al menos los de ese año; lo que sobre se ignora.
         * [primerMes] es el primer mes completo de la vista ([Analisis.primerMes]): los meses anteriores no entran en las
         * medias, porque un mes de antes de usar la app, o del que solo se tienen los últimos días, no es un mes con menos
         * gastos. Si no se da, sale de [movimientos].
         */
        fun calcular(
            movimientos: List<Movimiento>,
            cuentas: List<Cuenta>,
            vista: Vista,
            ano: Int,
            hoy: LocalDate,
            primerMes: YearMonth? = Analisis.primerMes(Totales.deLaVista(movimientos, cuentas, vista)),
        ): ResumenAnual {
            val delAno = Totales.deLaVista(movimientos, cuentas, vista).filter { it.fecha.year == ano }
            val porMes = Totales.porMes(delAno, cuentas, vista).associateBy { it.mes }
            val meses = (1..12).map { YearMonth.of(ano, it) }.map { porMes[it] ?: Analisis.vacio(it) }
            val gastos = meses.map { it.gastos }.suma()

            val contados = mesesContados(ano, YearMonth.from(hoy), primerMes)
            val deLosContados = meses.filter { it.mes in contados }
            val n = deLosContados.size
            val masGasto = deLosContados.takeIf { n >= 2 }?.filter { it.gastos.centimos > 0 }
                ?.sortedWith(compareByDescending<TotalesMes> { it.gastos }.thenBy { it.mes })?.firstOrNull()
            val menosGasto = masGasto?.let { mas ->
                deLosContados.filter { it.mes != mas.mes }.sortedWith(compareBy<TotalesMes> { it.gastos }.thenBy { it.mes }).firstOrNull()
            }

            val porCategoria = HashMap<Categoria, Dinero>()
            meses.forEach { mes -> mes.gastosPorCategoria.forEach { (c, d) -> porCategoria[c] = (porCategoria[c] ?: Dinero.CERO) + d } }
            // El peso de cada categoría es sobre lo que suman todas: lo recibido por Bizum que resta del total de un mes
            // ([TotalesMes.bizumSinGasto]) no sale de ninguna.
            val deCategorias = meses.map { it.gastosDeCategorias }.suma()

            return ResumenAnual(
                ano = ano,
                vista = vista,
                meses = meses,
                ingresos = meses.map { it.ingresos }.suma(),
                gastos = gastos,
                invertido = meses.map { it.invertido }.suma(),
                categorias = porCategoria.filterValues { it.centimos > 0 }
                    .map { (c, d) -> CategoriaAnual(c, d, Analisis.porcentaje(d, deCategorias) ?: BigDecimal.ZERO.setScale(1)) }
                    .sortedWith(compareByDescending<CategoriaAnual> { it.gasto }.thenBy { it.categoria.ordinal }),
                mesesContados = contados,
                mediaIngresos = if (n == 0) null else Analisis.media(deLosContados.map { it.ingresosSinDevoluciones }, n),
                mediaGastos = if (n == 0) null else Analisis.media(deLosContados.map { it.gastos }, n),
                mesMasGasto = masGasto,
                mesMenosGasto = menosGasto,
            )
        }

        /**
         * Los meses de [ano] que entran en las medias. Empiezan en [primerMes] (o en enero si es anterior al año) y, en
         * el año de [mesEnCurso], acaban en el mes anterior a él: el mes en curso está a medias y bajaría la media. Si
         * así no queda ninguno (el año o los datos acaban de empezar), cuenta el mes en curso solo, también si los datos
         * empiezan a mitad de él (el primer mes completo, [primerMes], sería el siguiente). Vacía si el año es futuro, si
         * no hay movimientos o si empiezan después de ese año.
         */
        fun mesesContados(ano: Int, mesEnCurso: YearMonth, primerMes: YearMonth?): List<YearMonth> {
            val inicio = primerMes?.let { if (it > mesEnCurso) mesEnCurso else it }
            if (inicio == null || inicio.year > ano || ano > mesEnCurso.year) return emptyList()
            val desde = if (inicio.year == ano) inicio else YearMonth.of(ano, 1)
            val diciembre = YearMonth.of(ano, 12)
            val ultimo = if (ano == mesEnCurso.year && mesEnCurso < diciembre) mesEnCurso else diciembre
            val todos = generateSequence(desde) { it.plusMonths(1) }.takeWhile { it <= ultimo }.toList()
            if (ano != mesEnCurso.year) return todos
            return todos.filter { it < mesEnCurso }.ifEmpty { todos.filter { it == mesEnCurso } }
        }

        /**
         * Los años que se pueden elegir, del más reciente al más antiguo: del año de [primeraFecha] (la del movimiento
         * más antiguo) al de [hoy]. El año en curso está siempre.
         */
        fun anos(primeraFecha: LocalDate?, hoy: LocalDate): List<Int> {
            val primero = primeraFecha?.year?.coerceAtMost(hoy.year) ?: hoy.year
            return (hoy.year downTo primero).toList()
        }
    }
}
