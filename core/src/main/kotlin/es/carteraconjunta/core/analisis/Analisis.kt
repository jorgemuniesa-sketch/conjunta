package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * Control de gastos de un mes en una vista: comparativas, ritmo del mes, comercios y evolución de los
 * últimos doce meses. Usa las mismas reglas que Totales: los traspasos no cuentan y la inversión va aparte de los gastos. Sin efectos secundarios.
 */

/** [actual] frente a [referencia]. Los dos en positivo (gasto, ingreso o ahorro del periodo). */
data class Variacion(val actual: Dinero, val referencia: Dinero) {
    val diferencia: Dinero get() = actual - referencia

    /** Diferencia en tanto por ciento sobre [referencia], con un decimal; null si la referencia es cero. */
    val porcentaje: BigDecimal? get() = Analisis.porcentaje(diferencia, referencia)
}

/** Gasto de una categoría en el mes frente al mes anterior y frente a la media de los meses previos. */
data class GastoCategoria(
    val categoria: Categoria,
    val gasto: Dinero,
    val vsMesAnterior: Variacion,
    /** null si no hay meses previos con datos. */
    val vsMedia: Variacion?,
    /** Parte de los gastos del mes, en tanto por ciento con un decimal. */
    val peso: BigDecimal,
)

/** Cifras clave del mes y sus comparativas. */
data class ResumenMes(
    val mes: YearMonth,
    val totales: TotalesMes,
    val anterior: TotalesMes,
    /** Meses previos (de los 6 anteriores) que entran en la media: los que hay desde el primer movimiento. */
    val mesesMedia: Int,
    /** Medias de los [mesesMedia] meses previos; null si no hay ninguno. */
    val mediaGastos: Dinero?,
    /** Sin las devoluciones que entran como ingreso ([TotalesMes.ingresosSinDevoluciones]): son extraordinarias. */
    val mediaIngresos: Dinero?,
    val gastosVsAnterior: Variacion,
    /** Los dos meses sin las devoluciones que entran como ingreso, como [mediaIngresos]. */
    val ingresosVsAnterior: Variacion,
    val ahorroVsAnterior: Variacion,
    val gastosVsMedia: Variacion?,
    /** Categorías con gasto este mes o en la referencia, de mayor a menor gasto del mes. */
    val categorias: List<GastoCategoria>,
    /**
     * Los recibos que aún faltan en el mes según *Próximos cargos*, por categoría ([ProximosCargos.recibosQueFaltan]):
     * la previsión de fin de mes, del total y de cada categoría, no baja de lo gastado más ellos. Vacío en un mes que no
     * es el de hoy o si quien calcula no los da.
     */
    val recibosQueFaltan: Map<Categoria, Dinero> = emptyMap(),
) {
    /** Los recibos que faltan de [categoria] (null = todos los gastos), para su previsión de fin de mes. */
    fun recibosQueFaltan(categoria: Categoria?): Dinero =
        if (categoria == null) recibosQueFaltan.values.fold(Dinero.CERO) { a, b -> a + b } else recibosQueFaltan[categoria] ?: Dinero.CERO

    /** Ahorro sobre ingresos, en tanto por ciento con un decimal; null sin ingresos. */
    val tasaAhorro: BigDecimal? get() = Analisis.porcentaje(totales.ahorro, totales.ingresos)

    /**
     * Gasto medio al mes de [categoria] (null = todos los gastos) en los [mesesMedia] meses previos; null si no hay
     * meses previos. Una categoría sin gasto en esos meses tiene media cero.
     */
    fun mediaDeGasto(categoria: Categoria?): Dinero? = when {
        mesesMedia == 0 -> null
        categoria == null -> mediaGastos
        else -> categorias.firstOrNull { it.categoria == categoria }?.vsMedia?.referencia ?: Dinero.CERO
    }
}

/** Todo el análisis de un mes, calculado de una vez para que las pantallas no repitan trabajo. */
data class AnalisisMes(
    val vista: Vista,
    val mes: YearMonth,
    val hoy: LocalDate,
    val resumen: ResumenMes,
    val acumulado: GastoAcumulado,
    val comercios: List<Comercio>,
    val evolucion: EvolucionAnual,
    /** Lo que se suele llevar gastado cada día del mes; null si no hay meses con los que comparar. */
    val habitual: RitmoHabitual? = null,
) {
    /** El mes aún no ha acabado: compararlo con otro mes entero no dice nada. El último día ya cuenta como entero. */
    val enCurso: Boolean get() = YearMonth.from(hoy) == mes && acumulado.actual.size < acumulado.diasMes

    /** Lo gastado frente al mes anterior: hasta el mismo día si el mes va en curso, como el widget «Este mes». */
    val gastosFrenteAlAnterior: Variacion
        get() = if (enCurso) Variacion(resumen.totales.gastos, acumulado.anteriorMismoDia) else resumen.gastosVsAnterior
}

object Analisis {

    /** Cuántos meses previos entran en la media. */
    const val MESES_MEDIA = 6

    /** Un gasto: sale dinero y no es traspaso ni inversión (como los gastos de [Totales]). */
    fun esGasto(m: Movimiento): Boolean =
        m.importe.centimos < 0 && m.categoria != Categoria.TRASPASO && m.categoria != Categoria.INVERSION

    /** Gastos de la vista, con el importe en positivo para sumar. */
    fun gastos(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista): List<Movimiento> =
        Totales.deLaVista(movimientos, cuentas, vista).filter(::esGasto)

    /**
     * Análisis completo de [mes] en [vista]. [movimientos] debe traer al menos los 12 meses hasta [mes]; lo que
     * sobre se ignora. [primeras] es la fecha del primer movimiento guardado de cada cuenta, para el primer mes completo ([primerMes]); sin darla, sale de [movimientos].
     * [recibosQueFaltan], los recibos que faltan en [mes] según *Próximos cargos* (ver [ResumenMes.recibosQueFaltan]).
     */
    fun calcular(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        mes: YearMonth,
        hoy: LocalDate,
        primeras: Map<String, LocalDate>? = null,
        recibosQueFaltan: Map<Categoria, Dinero> = emptyMap(),
    ): AnalisisMes {
        val deLaVista = Totales.deLaVista(movimientos, cuentas, vista)
        val porMes = porMes(deLaVista, cuentas, vista)
        val resumen = resumen(porMes, mes, primerMes(deLaVista, cuentas, vista, primeras)).copy(recibosQueFaltan = recibosQueFaltan)
        val gastos = deLaVista.filter(::esGasto)
        return AnalisisMes(
            vista = vista,
            mes = mes,
            hoy = hoy,
            resumen = resumen,
            // Con todos los de la vista: lo devuelto y el Bizum recibido restan, como en la cifra de gastos.
            acumulado = Acumulado.calcular(deLaVista, mes, hoy, resumen.mediaGastos, resumen.recibosQueFaltan(null)),
            comercios = Comercios.top(gastos.filter { YearMonth.from(it.fecha) == mes }),
            evolucion = Evolucion.calcular(porMes, mes),
            habitual = Acumulado.habitual(deLaVista, mes, resumen.mesesMedia),
        )
    }

    /**
     * Solo el resumen de [mes] en [vista] (totales, comparativas y medias), con las mismas reglas que [calcular]: con
     * los mismos movimientos da el mismo resumen. Lo usan los presupuestos para su previsión de fin de mes.
     */
    fun resumen(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        mes: YearMonth,
        primeras: Map<String, LocalDate>? = null,
        recibosQueFaltan: Map<Categoria, Dinero> = emptyMap(),
    ): ResumenMes {
        val deLaVista = Totales.deLaVista(movimientos, cuentas, vista)
        return resumen(porMes(deLaVista, cuentas, vista), mes, primerMes(deLaVista, cuentas, vista, primeras)).copy(recibosQueFaltan = recibosQueFaltan)
    }

    private fun porMes(deLaVista: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista): Map<YearMonth, TotalesMes> =
        Totales.porMes(deLaVista, cuentas, vista).associateBy { it.mes }

    /**
     * Hasta qué día del mes puede llegar el primer movimiento de una cuenta para que ese mes cuente como completo: el
     * banco da los movimientos desde un día cualquiera (90 días antes de conectar), y un mes empezado a medias no es un
     * mes en que se gastó menos.
     */
    const val DIAS_PRIMEROS = 7

    /**
     * El primer mes completo de unos movimientos de una vista (ver [primerMesCompleto]), o null si no hay ninguno. Es
     * desde donde cuentan las medias, la previsión, los presupuestos, los destacados y el colchón.
     */
    fun primerMes(movimientos: List<Movimiento>): YearMonth? =
        primerMesCompleto(movimientos.groupBy { it.cuentaId }.mapValues { (_, delaCuenta) -> delaCuenta.minOf { it.fecha } })

    /**
     * El primer mes completo de [vista]: con [primeras] (la fecha del primer movimiento guardado de cada cuenta, la de
     * verdad) si se dan, y si no con el primer movimiento de cada cuenta en [deLaVista]. Quien solo lee unos meses tiene
     * que dar [primeras]: el primero de lo leído no es el primero que hay.
     */
    fun primerMes(deLaVista: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, primeras: Map<String, LocalDate>?): YearMonth? {
        if (primeras == null) return primerMes(deLaVista)
        val enLaVista = cuentas.filter { vista.incluye(it.titular) }.mapTo(HashSet()) { it.id }
        return primerMesCompleto(primeras.filterKeys { it in enLaVista })
    }

    /**
     * El primer mes que una vista tiene completo: el más tardío de los primeros meses completos de sus cuentas
     * ([primerMesCompletoDe]). Un mes cuenta en una vista solo si cada cuenta de la vista lo tiene entero: si una cuenta
     * se conectó después, ese mes no cuenta en la vista que la incluye (le faltaría lo de esa cuenta). [primeras] es la
     * fecha del primer movimiento de cada cuenta de la vista; null si no hay ninguna.
     */
    fun primerMesCompleto(primeras: Map<String, LocalDate>): YearMonth? = primeras.values.maxOfOrNull(::primerMesCompletoDe)

    /**
     * El primer mes completo de una cuenta cuyo primer movimiento es del día [primera]: su mes si llega el día
     * [DIAS_PRIMEROS] o antes; si no, el siguiente.
     */
    fun primerMesCompletoDe(primera: LocalDate): YearMonth =
        YearMonth.from(primera).let { if (primera.dayOfMonth <= DIAS_PRIMEROS) it else it.plusMonths(1) }

    /**
     * Los [meses] que cuentan en la media de «Ingresos y gastos», los mismos que en el resumen del año: los que ya han
     * acabado desde el [primerMes] completo de la vista. El primer café de un mes no puede bajar la media. Si aún no ha
     * acabado ninguno, el que va en curso.
     */
    fun mesesParaLaMedia(meses: List<TotalesMes>, mesEnCurso: YearMonth, primerMes: YearMonth?): List<TotalesMes> =
        meses.filter { primerMes != null && it.mes >= primerMes && it.mes < mesEnCurso }
            .ifEmpty { meses.filter { it.mes == mesEnCurso } }

    /**
     * Resumen de [mes] con los totales [porMes] (los meses sin movimientos pueden faltar). La media usa los
     * [MESES_MEDIA] meses anteriores a [mes] que no son anteriores a [primerMes]: un mes previo a la instalación
     * de la app no cuenta como un mes sin gastos, ni uno del que solo se tienen los últimos días.
     */
    fun resumen(porMes: Map<YearMonth, TotalesMes>, mes: YearMonth, primerMes: YearMonth?): ResumenMes {
        val actual = porMes[mes] ?: vacio(mes)
        val anterior = porMes[mes.minusMonths(1)] ?: vacio(mes.minusMonths(1))
        val previos = (1..MESES_MEDIA).map { mes.minusMonths(it.toLong()) }
            .filter { primerMes != null && !it.isBefore(primerMes) }
            .map { porMes[it] ?: vacio(it) }
        val n = previos.size
        val mediaGastos = if (n == 0) null else media(previos.map { it.gastos }, n)
        // Una devolución que entra como ingreso (la de un seguro de otro mes) es extraordinaria: no sube la media.
        val mediaIngresos = if (n == 0) null else media(previos.map { it.ingresosSinDevoluciones }, n)

        val categoriasVistas = (actual.gastosPorCategoria.keys + anterior.gastosPorCategoria.keys +
            previos.flatMap { it.gastosPorCategoria.keys }).toSet()
        val categorias = categoriasVistas.map { c ->
            val gasto = actual.gastosPorCategoria[c] ?: Dinero.CERO
            GastoCategoria(
                categoria = c,
                gasto = gasto,
                vsMesAnterior = Variacion(gasto, anterior.gastosPorCategoria[c] ?: Dinero.CERO),
                vsMedia = if (n == 0) null else Variacion(gasto, media(previos.map { it.gastosPorCategoria[c] ?: Dinero.CERO }, n)),
                // Sobre lo que suman las categorías: lo recibido por Bizum que resta del total no sale de ninguna.
                peso = porcentaje(gasto, actual.gastosDeCategorias) ?: BigDecimal.ZERO.setScale(1),
            )
        }.sortedWith(compareByDescending<GastoCategoria> { it.gasto }.thenBy { it.categoria.ordinal })

        return ResumenMes(
            mes = mes,
            totales = actual,
            anterior = anterior,
            mesesMedia = n,
            mediaGastos = mediaGastos,
            mediaIngresos = mediaIngresos,
            gastosVsAnterior = Variacion(actual.gastos, anterior.gastos),
            ingresosVsAnterior = Variacion(actual.ingresosSinDevoluciones, anterior.ingresosSinDevoluciones),
            ahorroVsAnterior = Variacion(actual.ahorro, anterior.ahorro),
            gastosVsMedia = mediaGastos?.let { Variacion(actual.gastos, it) },
            categorias = categorias,
        )
    }

    /** [parte] sobre [total] en tanto por ciento, con un decimal; null si [total] es cero. */
    fun porcentaje(parte: Dinero, total: Dinero): BigDecimal? {
        if (total.centimos == 0L) return null
        return BigDecimal.valueOf(parte.centimos).multiply(CIEN)
            .divide(BigDecimal.valueOf(total.centimos).abs(), 1, RoundingMode.HALF_UP)
    }

    /**
     * Lo habitual de un gasto: la mediana de lo de cada mes previo ([Colchones.mediana]), y no la media, para que un mes
     * raro, con un gasto enorme, no lo mueva (decidido por el dueño el 25 de octubre de 2026). La misma cuenta para el
     * día a día del análisis y los destacados de Inicio: la misma comparación da la misma cifra.
     */
    fun habitual(porMes: List<Dinero>): Dinero = Colchones.mediana(porMes)

    /** Suma de [importes] entre [n], redondeada al céntimo. */
    fun media(importes: List<Dinero>, n: Int): Dinero {
        require(n > 0) { "Media sin meses" }
        return dividir(importes.suma(), n.toLong())
    }

    /** [importe] × [por] / [entre], redondeado al céntimo con las mitades alejándose de cero. */
    fun escalar(importe: Dinero, por: Long, entre: Long): Dinero =
        dividir(Dinero(Math.multiplyExact(importe.centimos, por)), entre)

    private fun dividir(importe: Dinero, entre: Long): Dinero = Dinero(
        BigDecimal.valueOf(importe.centimos).divide(BigDecimal.valueOf(entre), 0, RoundingMode.HALF_UP).longValueExact(),
    )

    fun vacio(mes: YearMonth) = TotalesMes(mes, Dinero.CERO, Dinero.CERO, Dinero.CERO, emptyMap(), emptyMap())

    private val CIEN = BigDecimal(100)
}
