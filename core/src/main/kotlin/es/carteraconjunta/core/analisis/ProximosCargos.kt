package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * Lo que queda por llegar este mes en una vista: los recibos, suscripciones e ingresos que se repiten y aún no han
 * llegado, y el saldo que dejarán en cada cuenta. Parte de los gastos recurrentes de [Recurrentes] y añade lo que esa
 * detección no ve: los importes que varían (la luz), los recibos de cada dos o tres meses, los ingresos, los traspasos
 * y los planes de inversión. Sin efectos secundarios y sin textos: solo datos.
 */

/** Qué es algo que se repite. Solo los [CARGO] cuentan como «próximos cargos»; los demás mueven el saldo previsto. */
enum class ClasePrevisto {
    /** Un gasto: sale dinero y no es traspaso ni inversión. */
    CARGO,

    /** Entra dinero y no es un traspaso (la nómina). */
    INGRESO,

    /** Una pata de un traspaso entre cuentas vuestras, entre o salga. */
    TRASPASO,

    /** Una salida de inversión: la de un plan, o una que se repite con su concepto. */
    INVERSION,
}

/** Movimientos de una cuenta que se repiten cada mes, cada dos o cada tres. Los importes van en positivo. */
data class SerieRecurrente(
    val clase: ClasePrevisto,
    val cuentaId: String,
    /** Clave de [Comercios.clave]; vacía si los movimientos no traen concepto (la serie es entonces de un importe exacto). */
    val clave: String,
    /** Texto del banco más repetido, tal cual; vacío si no traen concepto. */
    val nombre: String,
    val categoria: Categoria?,
    /** true si entra dinero en la cuenta. */
    val entra: Boolean,
    /** Cada cuántos meses llega: 1, 2 o 3. */
    val cadaMeses: Int,
    /** Día del mes en que suele llegar: la mediana de los últimos. */
    val diaHabitual: Int,
    /** Importe que se espera del siguiente: el último si es fijo; la mediana de los tres últimos si varía. */
    val habitual: Dinero,
    /** Alguno de los tres últimos importes se aparta más de un 10 % de su mediana: lo que se espera es una aproximación. */
    val variable: Boolean,
    val cobros: Int,
    val primero: LocalDate,
    val ultimo: LocalDate,
    val ultimoImporte: Dinero,
    /** Un cargo fijo de cada mes que acaba de cumplir sus tres primeros cobros: antes no había nada de ese comercio. */
    val nueva: Boolean,
)

/** Algo que se espera en lo que queda de mes. [importe] va en positivo; [efecto] lleva el signo. */
data class Previsto(
    val clase: ClasePrevisto,
    val cuentaId: String,
    /** Texto del banco, tal cual; vacío si no hay concepto o si es la ejecución de un plan. */
    val nombre: String,
    val clave: String,
    val categoria: Categoria?,
    /** Día en que se espera. Si ya ha pasado ([atrasado]), cuenta para el saldo desde hoy. */
    val fecha: LocalDate,
    val importe: Dinero,
    val entra: Boolean,
    /** [importe] es una aproximación (ver [SerieRecurrente.variable]). */
    val variable: Boolean,
    /** 1, 2 o 3; 0 en la ejecución de un plan semanal. */
    val cadaMeses: Int,
    /** Su día ya pasó y aún no ha llegado. */
    val atrasado: Boolean,
) {
    /** Lo que mueve el saldo de la cuenta: positivo si entra, negativo si sale. */
    val efecto: Dinero get() = if (entra) importe else -importe
}

/** Un recibo de una serie de cargos que ha llegado este mes, frente a lo que solía costar. */
data class ReciboLlegado(
    val serie: SerieRecurrente,
    val fecha: LocalDate,
    val importe: Dinero,
    /** La mediana de los tres anteriores (o el importe fijo de la serie); null si no hay al menos dos anteriores. */
    val habitual: Dinero?,
)

/** Cómo quedará una cuenta con lo previsto. Solo de las cuentas con saldo leído. */
data class SaldoPrevisto(
    val cuentaId: String,
    /** El saldo leído del banco: el de la tarjeta de cuentas. */
    val hoy: Dinero,
    val finDeMes: Dinero,
    /** El saldo más bajo al acabar un día, de hoy a fin de mes, y el primer día en que se da. */
    val minimo: Dinero,
    val diaMinimo: LocalDate,
    /** El primer día que acaba con el saldo en negativo: hoy si ya lo está; null si no llega a estarlo. */
    val primerDiaEnNegativo: LocalDate?,
) {
    val yaEnNegativo: Boolean get() = hoy.esNegativo
}

/** Lo que falta por llegar en [mes] a las cuentas de [vista] y cómo quedan sus saldos. */
data class PrevisionDelMes(
    val vista: Vista,
    val mes: YearMonth,
    val hoy: LocalDate,
    /** Cargos que faltan, del más próximo al más lejano; los atrasados, primero. */
    val cargos: List<Previsto>,
    /** Ingresos que faltan, en el mismo orden. */
    val ingresos: List<Previsto>,
    /** Traspasos e inversiones que faltan: ni cargos ni ingresos, pero mueven el saldo de su cuenta. */
    val otros: List<Previsto>,
    /** Una entrada por cuenta de la vista con saldo leído, en el orden de las cuentas. */
    val saldos: List<SaldoPrevisto>,
    /** Todo lo que se repite en la vista, llegue o no en lo que queda de mes. */
    val series: List<SerieRecurrente>,
    /** Los recibos de [series] que ya han llegado este mes. */
    val llegados: List<ReciboLlegado>,
) {
    val totalCargos: Dinero get() = cargos.map { it.importe }.suma()
    val totalIngresos: Dinero get() = ingresos.map { it.importe }.suma()

    /** Lo que suman traspasos e inversiones previstos, con signo: cero si las dos patas de cada traspaso están en la vista. */
    val netoOtros: Dinero get() = otros.map { it.efecto }.suma()

    /** Alguno de los cargos que faltan es de importe aproximado. */
    val aproximado: Boolean get() = cargos.any { it.variable }

    /** true si queda algo por llegar. */
    val hayPrevistos: Boolean get() = cargos.isNotEmpty() || ingresos.isNotEmpty() || otros.isNotEmpty()

    /**
     * true si hay algo que contar: quedan cargos o ingresos, lo demás mueve el saldo de la vista o alguna cuenta
     * acabaría en negativo. Unos traspasos entre cuentas de la vista que la dejan como estaba no son noticia.
     */
    val hayQueContar: Boolean
        get() = cargos.isNotEmpty() || ingresos.isNotEmpty() || netoOtros.centimos != 0L || saldos.any { it.primerDiaEnNegativo != null }

    /** Suma de los saldos de hoy de las cuentas con saldo; null si ninguna lo tiene. */
    val saldoHoy: Dinero? get() = saldos.takeIf { it.isNotEmpty() }?.map { it.hoy }?.suma()

    /** Saldo previsto a fin de mes: el de hoy, menos los cargos, más los ingresos y con los traspasos e inversiones. */
    val saldoFinDeMes: Dinero? get() = saldos.takeIf { it.isNotEmpty() }?.map { it.finDeMes }?.suma()

    /** Las cuentas que acabarían algún día en negativo, de la que antes cae a la que más tarde. */
    val enNegativo: List<SaldoPrevisto>
        get() = saldos.filter { it.primerDiaEnNegativo != null }.sortedWith(compareBy<SaldoPrevisto> { it.primerDiaEnNegativo }.thenBy { it.minimo })
}

/**
 * Reglas de lo que falta por llegar (ver *Próximos cargos* en docs/PLAN.md):
 *
 * - **Qué se repite.** Los gastos recurrentes de [Recurrentes] (mismo comercio y cuenta, importe fijo, cada mes) y,
 *   además, de los movimientos de la misma cuenta, clase y comercio que esa detección no recoge, los que llegan cada
 *   mes, cada dos o cada tres por las mismas fechas, aunque su importe varíe (con más cobros que uno fijo, más aún
 *   fuera de las categorías de recibos y nunca en las del gasto de cada día). Los movimientos sin concepto (Trade
 *   Republic sin CSV) solo forman serie si su importe es exactamente el mismo.
 * - **Importe esperado.** El último; si alguno de los tres últimos se aparta más de un 10 % de su mediana, esa
 *   mediana, y el importe se da por aproximado.
 * - **Día esperado.** El día del mes en que suele llegar (la mediana de los seis últimos), en el mes que toca según el
 *   último que llegó.
 * - **Llegado.** Lo está si el último de la serie ya es el de este ciclo. Un cargo fijo también se da por llegado si
 *   desde [ADELANTO_DIAS] días antes de su día ha llegado otro del mismo comercio y cuenta con otro importe.
 * - **Retraso.** Pasado su día sigue pendiente [GRACIA_DIAS] días; después ese ciclo se da por perdido.
 * - **Saldo.** Cada cuenta parte de su saldo leído y de la fecha de ese saldo: lo esperado desde entonces que no ha
 *   llegado cuenta, y el saldo se mira al acabar cada día.
 */
object ProximosCargos {

    /** Días que un previsto sigue pendiente después de su día. */
    const val GRACIA_DIAS = 7L

    /** Un cargo de otro importe del mismo comercio cuenta como el de la serie desde estos días antes del día esperado. */
    const val ADELANTO_DIAS = 10L

    /** Cuántos de los últimos importes dan la mediana que se espera de una serie de importe variable. */
    const val ULTIMOS = 3

    /** Cuántos de los últimos cobros se miran para saber qué día del mes suele llegar una serie. */
    const val RECIENTES = 6

    /**
     * Lo que puede apartarse un cobro de su día habitual. De los [RECIENTES] últimos de una serie que no es de
     * [Recurrentes], al menos 7 de cada 10 tienen que caer así de cerca.
     */
    const val MARGEN_DEL_DIA = 5

    /**
     * Cobros que necesita una serie mensual de importe variable: [COBROS_MINIMOS_VARIABLE] en las categorías de lo que
     * llega domiciliado ([DE_RECIBO]) y [COBROS_MINIMOS_VARIABLE_OTROS] en las demás. En las del gasto de cada día
     * ([DEL_DIA_A_DIA]) un importe que varía nunca hace serie: quien coge un taxi al mes no tiene un recibo de taxi.
     * A una de importe fijo le bastan [Recurrentes.MESES_MINIMOS].
     */
    const val COBROS_MINIMOS_VARIABLE = 4
    const val COBROS_MINIMOS_VARIABLE_OTROS = 6

    /** Cobros que necesita una serie de cada dos o tres meses: tres en las categorías de [DE_RECIBO] y cuatro en las demás. */
    const val COBROS_MINIMOS_LARGA = 3
    const val COBROS_MINIMOS_LARGA_OTROS = 4

    /** Las categorías de lo que llega domiciliado, por nómina o entre cuentas vuestras. */
    val DE_RECIBO: Set<Categoria> = setOf(
        Categoria.HOGAR, Categoria.TELEFONO, Categoria.SEGUROS, Categoria.IMPUESTOS, Categoria.SUSCRIPCIONES,
        Categoria.NOMINA, Categoria.INTERESES, Categoria.TRASPASO, Categoria.INVERSION,
    )

    /** Las categorías de lo que se decide cada vez: la compra, comer fuera, moverse, las tiendas, el cajero y los Bizum. */
    val DEL_DIA_A_DIA: Set<Categoria> = setOf(
        Categoria.SUPERMERCADO, Categoria.RESTAURANTES, Categoria.TRANSPORTE, Categoria.COMPRAS, Categoria.EFECTIVO, Categoria.BIZUM,
    )

    /** La ejecución de un plan puede apuntarse hasta estos días después de su día (ver *Categorías* en docs/PLAN.md). */
    const val MARGEN_PLAN_DIAS = 3L

    /** Cada cuánto llega una serie: dónde tiene que caer la mediana de días entre cobros y qué huecos son buenos. */
    private class Cadencia(val meses: Int, val mediana: LongRange, val hueco: LongRange, val diasViva: Long)

    private val CADENCIAS = listOf(
        // La mensual, con los mismos márgenes que Recurrentes.
        Cadencia(1, 25L..35L, 20L..40L, Recurrentes.DIAS_VIVO),
        Cadencia(2, 55L..67L, 50L..72L, 76L),
        Cadencia(3, 85L..98L, 80L..103L, 107L),
    )
    private const val HUECOS_BUENOS_MINIMO_POR_DIEZ = 7
    private const val DIAS_DE_UN_MES = 31

    /** Una serie con sus movimientos, del más antiguo al más reciente. */
    internal class Serie(val datos: SerieRecurrente, val miembros: List<Movimiento>, val fija: Boolean)

    /**
     * Lo que falta por llegar en el mes de [hoy] a las cuentas de [vista]. [movimientos] trae al menos los 12 meses
     * hasta [hoy], de todas las cuentas o solo de las de la vista; [planes], los planes de inversión de todos.
     */
    fun calcular(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        planes: List<Plan> = emptyList(),
    ): PrevisionDelMes {
        val mes = YearMonth.from(hoy)
        val fin = mes.atEndOfMonth()
        val deLaVista = cuentas.filter { vista.incluye(it.titular) }
        val movs = Totales.deLaVista(movimientos, cuentas, vista).filter { !it.fecha.isAfter(hoy) && it.importe.centimos != 0L }
        // Cada cuenta se mira desde la fecha de su saldo: lo que se esperaba después y no está es lo que le falta.
        val referencias = deLaVista.associate { c -> c.id to (c.fechaSaldo?.takeIf { it.isBefore(hoy) } ?: hoy) }
        fun referencia(cuentaId: String) = referencias[cuentaId] ?: hoy

        val series = detectar(movs, hoy)
        val previstos = mutableListOf<Previsto>()
        val llegados = mutableListOf<ReciboLlegado>()
        val otrosCargos = cargosFueraDeSerie(movs, series)
        for (s in series) {
            val d = s.datos
            var desde = d.ultimo
            if (d.clase == ClasePrevisto.CARGO && YearMonth.from(d.ultimo) == mes) llegados += llegado(s)
            if (s.fija) {
                // El mismo comercio ha cobrado otro importe cuando tocaba: es el de este ciclo (habrá cambiado de precio).
                val limite = esperado(d.ultimo, d.cadaMeses, d.diaHabitual).minusDays(ADELANTO_DIAS)
                val otro = otrosCargos[d.cuentaId to d.clave].orEmpty()
                    .firstOrNull { it.fecha.isAfter(d.ultimo) && !it.fecha.isBefore(limite) }
                if (otro != null) {
                    otrosCargos[d.cuentaId to d.clave]?.remove(otro)
                    desde = otro.fecha
                    if (YearMonth.from(otro.fecha) == mes) llegados += ReciboLlegado(d, otro.fecha, -otro.importe, d.habitual)
                }
            }
            previstos += pendientes(d, desde, referencia(d.cuentaId), hoy, fin)
        }
        previstos += patasQueFaltan(previstos, series, movs)
        previstos += dePlanes(planes, deLaVista, movs, ::referencia, hoy, fin)

        val orden = compareBy<Previsto> { it.fecha }.thenByDescending { it.importe }.thenBy { it.nombre }.thenBy { it.cuentaId }
        return PrevisionDelMes(
            vista = vista,
            mes = mes,
            hoy = hoy,
            cargos = previstos.filter { it.clase == ClasePrevisto.CARGO }.sortedWith(orden),
            ingresos = previstos.filter { it.clase == ClasePrevisto.INGRESO }.sortedWith(orden),
            otros = previstos.filter { it.clase == ClasePrevisto.TRASPASO || it.clase == ClasePrevisto.INVERSION }.sortedWith(orden),
            saldos = deLaVista.mapNotNull { saldo(it, previstos, hoy) },
            series = series.map { it.datos },
            llegados = llegados.sortedWith(compareBy<ReciboLlegado> { it.fecha }.thenBy { it.serie.nombre }),
        )
    }

    /** La clase de un movimiento, con las reglas de *Totales*. */
    fun clase(m: Movimiento): ClasePrevisto = when {
        m.categoria == Categoria.TRASPASO -> ClasePrevisto.TRASPASO
        m.categoria == Categoria.INVERSION -> ClasePrevisto.INVERSION
        m.importe.centimos > 0 -> ClasePrevisto.INGRESO
        else -> ClasePrevisto.CARGO
    }

    // ---- Qué se repite ----

    /** Todas las series vivas a [hoy] en [movs], que ya son los de la vista hasta hoy. */
    internal fun detectar(movs: List<Movimiento>, hoy: LocalDate): List<Serie> {
        val series = mutableListOf<Serie>()
        val porClase = movs.groupBy(::clase)

        // Los cargos fijos de cada mes son los de Recurrentes: los mismos que enseña el análisis del mes.
        val gastos = porClase[ClasePrevisto.CARGO].orEmpty()
        val gruposDeGasto = gastos.groupBy { it.cuentaId to claveDe(it) }
        val conFijo = HashSet<Pair<String, String>>()
        for (r in Recurrentes.detectar(gastos, hoy)) {
            val grupo = gruposDeGasto[r.cuentaId to r.clave] ?: continue
            val miembros = Recurrentes.porImporte(grupo)
                .firstOrNull { serie -> serie.any { it.fecha == r.ultimoCobro && -it.importe == r.importe } } ?: continue
            conFijo += r.cuentaId to r.clave
            series += construir(ClasePrevisto.CARGO, r.clave, miembros, cadaMeses = 1, fija = true, grupo = grupo)
        }

        // Lo demás: el grupo entero de cada cuenta, clase, comercio y sentido, si llega con una cadencia.
        for ((clase, deClase) in porClase) {
            for ((grupoDe, grupo) in deClase.groupBy { Triple(it.cuentaId, claveDe(it), it.importe.centimos > 0) }) {
                val (cuentaId, clave) = grupoDe
                if (clase == ClasePrevisto.CARGO && (cuentaId to clave) in conFijo) continue
                // Sin concepto no se sabe de quién es cada movimiento: solo se juntan los del mismo importe exacto.
                val candidatos = if (clave.isEmpty()) grupo.groupBy { it.importe }.values else listOf(grupo)
                candidatos.forEach { candidato -> periodica(clase, clave, candidato, hoy)?.let(series::add) }
            }
        }
        return series.sortedWith(
            compareBy<Serie> { it.datos.clase }.thenBy { it.datos.cuentaId }.thenBy { it.datos.clave }.thenBy { it.datos.habitual },
        )
    }

    private fun claveDe(m: Movimiento): String = Comercios.clave(Comercios.texto(m))

    /** La serie de [grupo] si llega cada mes, cada dos o cada tres y sigue viva; null si no. */
    private fun periodica(clase: ClasePrevisto, clave: String, grupo: List<Movimiento>, hoy: LocalDate): Serie? {
        if (grupo.size < Recurrentes.MESES_MINIMOS) return null
        val porFecha = grupo.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val huecos = porFecha.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.fecha, b.fecha) }
        val mediana = medianaBaja(huecos)
        val cadencia = CADENCIAS.firstOrNull { mediana in it.mediana } ?: return null
        if (huecos.count { it in cadencia.hueco } * 10 < huecos.size * HUECOS_BUENOS_MINIMO_POR_DIEZ) return null
        if (ChronoUnit.DAYS.between(porFecha.last().fecha, hoy) > cadencia.diasViva) return null
        if (porFecha.map { YearMonth.from(it.fecha) }.distinct().size < Recurrentes.MESES_MINIMOS) return null
        val serie = construir(clase, clave, porFecha, cadencia.meses, fija = false, grupo = grupo)
        // Un recibo llega por las mismas fechas; unas compras que por azar distan un mes, no.
        val recientes = porFecha.takeLast(RECIENTES)
        val enSuDia = recientes.count { diasEntre(it.fecha.dayOfMonth, serie.datos.diaHabitual) <= MARGEN_DEL_DIA }
        if (enSuDia * 10 < recientes.size * HUECOS_BUENOS_MINIMO_POR_DIEZ) return null
        val minimos = cobrosMinimos(serie.datos) ?: return null
        if (porFecha.size < minimos) return null
        return serie
    }

    /**
     * Con el importe bailando, o llegando solo de tarde en tarde, hacen falta más cobros para creerse la serie; null
     * si no hay cobros que valgan (un importe que varía en el gasto de cada día).
     */
    private fun cobrosMinimos(serie: SerieRecurrente): Int? {
        val deRecibo = serie.categoria in DE_RECIBO
        return when {
            serie.variable && serie.categoria in DEL_DIA_A_DIA -> null
            serie.cadaMeses > 1 -> if (deRecibo) COBROS_MINIMOS_LARGA else COBROS_MINIMOS_LARGA_OTROS
            serie.variable -> if (deRecibo) COBROS_MINIMOS_VARIABLE else COBROS_MINIMOS_VARIABLE_OTROS
            else -> Recurrentes.MESES_MINIMOS
        }
    }

    private fun construir(
        clase: ClasePrevisto,
        clave: String,
        miembros: List<Movimiento>,
        cadaMeses: Int,
        fija: Boolean,
        grupo: List<Movimiento>,
    ): Serie {
        val porFecha = miembros.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val ultimo = porFecha.last()
        val importes = porFecha.map { enPositivo(it.importe) }
        val ultimos = importes.takeLast(ULTIMOS)
        val centro = mediana(ultimos)
        val variable = !fija && ultimos.any { Math.abs(it.centimos - centro.centimos) * 10 > centro.centimos }
        val primero = porFecha.first().fecha
        val datos = SerieRecurrente(
            clase = clase,
            cuentaId = ultimo.cuentaId,
            clave = clave,
            nombre = if (clave.isEmpty()) "" else Comercios.masRepetido(porFecha.map(Comercios::texto)) ?: clave,
            categoria = Comercios.masRepetido(porFecha.mapNotNull { it.categoria }),
            entra = ultimo.importe.centimos > 0,
            cadaMeses = cadaMeses,
            diaHabitual = medianaBaja(porFecha.takeLast(RECIENTES).map { it.fecha.dayOfMonth.toLong() }).toInt(),
            habitual = if (variable) centro else importes.last(),
            variable = variable,
            cobros = porFecha.size,
            primero = primero,
            ultimo = ultimo.fecha,
            ultimoImporte = importes.last(),
            nueva = fija && cadaMeses == 1 && clave.isNotEmpty() && porFecha.size == Recurrentes.MESES_MINIMOS &&
                grupo.none { it.fecha.isBefore(primero) },
        )
        return Serie(datos, porFecha, fija)
    }

    /** Los gastos de cada cuenta y comercio con algún cargo fijo que no son de ninguna de sus series, por fecha. */
    private fun cargosFueraDeSerie(movs: List<Movimiento>, series: List<Serie>): Map<Pair<String, String>, MutableList<Movimiento>> {
        val fijas = series.filter { it.fija }
        if (fijas.isEmpty()) return emptyMap()
        val deSerie = fijas.flatMap { it.miembros }.map { it.cuentaId to it.id }.toSet()
        val grupos = fijas.map { it.datos.cuentaId to it.datos.clave }.toSet()
        return movs.asSequence()
            .filter { clase(it) == ClasePrevisto.CARGO && (it.cuentaId to it.id) !in deSerie }
            .map { (it.cuentaId to claveDe(it)) to it }
            .filter { it.first in grupos }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, lista) -> lista.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id }).toMutableList() }
    }

    /** El último recibo de [serie], que ha llegado este mes, frente a la mediana de los tres anteriores. */
    private fun llegado(serie: Serie): ReciboLlegado {
        val anteriores = serie.miembros.dropLast(1).takeLast(ULTIMOS).map { enPositivo(it.importe) }
        return ReciboLlegado(serie.datos, serie.datos.ultimo, serie.datos.ultimoImporte, anteriores.takeIf { it.size >= 2 }?.let(::mediana))
    }

    // ---- Cuándo se espera el siguiente ----

    /**
     * El día en que se espera el siguiente de una serie cuyo último llegó en [ultimo]: su día habitual [dia] en el mes
     * que queda más cerca de [ultimo] más [cadaMeses] meses. Así, uno que se retrasó hasta el día 2 no mueve el
     * siguiente al mes de después, y uno que se adelantó al 30 no se espera otra vez el día 1.
     */
    internal fun esperado(ultimo: LocalDate, cadaMeses: Int, dia: Int): LocalDate {
        val base = ultimo.plusMonths(cadaMeses.toLong())
        return (-1L..1L).map { enDia(YearMonth.from(base).plusMonths(it), dia) }
            .filter { it.isAfter(ultimo) }
            .minWith(compareBy<LocalDate> { Math.abs(ChronoUnit.DAYS.between(base, it)) }.thenBy { it })
    }

    private fun enDia(mes: YearMonth, dia: Int): LocalDate = mes.atDay(dia.coerceIn(1, mes.lengthOfMonth()))

    /**
     * Lo que queda por llegar de [serie] hasta [fin], si su último movimiento del ciclo llegó en [desde]. Lo que se
     * esperaba antes de [referencia] sigue pendiente [GRACIA_DIAS] días; pasado ese plazo, el ciclo se salta.
     */
    private fun pendientes(serie: SerieRecurrente, desde: LocalDate, referencia: LocalDate, hoy: LocalDate, fin: LocalDate): List<Previsto> {
        var fecha = esperado(desde, serie.cadaMeses, serie.diaHabitual)
        while (fecha.plusDays(GRACIA_DIAS).isBefore(referencia)) {
            fecha = enDia(YearMonth.from(fecha).plusMonths(serie.cadaMeses.toLong()), serie.diaHabitual)
        }
        val lista = mutableListOf<Previsto>()
        while (!fecha.isAfter(fin)) {
            lista += Previsto(
                clase = serie.clase,
                cuentaId = serie.cuentaId,
                nombre = serie.nombre,
                clave = serie.clave,
                categoria = serie.categoria,
                fecha = fecha,
                importe = serie.habitual,
                entra = serie.entra,
                variable = serie.variable,
                cadaMeses = serie.cadaMeses,
                atrasado = fecha.isBefore(hoy),
            )
            fecha = enDia(YearMonth.from(fecha).plusMonths(serie.cadaMeses.toLong()), serie.diaHabitual)
        }
        return lista
    }

    // ---- Traspasos y planes ----

    /**
     * La otra pata de cada traspaso previsto, si su cuenta está en la vista y no tiene serie propia (la de Trade
     * Republic llega sin concepto y con otro texto no se habría emparejado): sin ella, el traspaso restaría del saldo
     * de la vista un dinero que no sale de ella.
     */
    private fun patasQueFaltan(previstos: List<Previsto>, series: List<Serie>, movs: List<Movimiento>): List<Previsto> {
        val traspasos = series.filter { it.datos.clase == ClasePrevisto.TRASPASO }
        if (traspasos.isEmpty()) return emptyList()
        val porPar: Map<String, List<Movimiento>> = movs.filter { it.parId != null }.groupBy { it.parId.orEmpty() }
        // Las cuentas que ya tienen serie para cada pareja de movimientos.
        val conSerie: Set<Pair<String, String>> =
            traspasos.flatMap { s -> s.miembros.mapNotNull { m -> m.parId?.let { it to m.cuentaId } } }.toSet()
        return traspasos.flatMap { s ->
            val ultimo = s.miembros.last()
            val par = ultimo.parId ?: return@flatMap emptyList()
            val otra = porPar[par].orEmpty().firstOrNull { it.cuentaId != ultimo.cuentaId } ?: return@flatMap emptyList()
            if ((par to otra.cuentaId) in conSerie) return@flatMap emptyList()
            previstos.filter { it.clase == ClasePrevisto.TRASPASO && it.cuentaId == s.datos.cuentaId && it.clave == s.datos.clave && it.entra == s.datos.entra }
                .map { it.copy(cuentaId = otra.cuentaId, entra = !it.entra, nombre = Comercios.texto(otra), clave = claveDe(otra)) }
        }
    }

    /**
     * Las ejecuciones de los planes de inversión que faltan hasta [fin]: salen de la cuenta de Trade Republic de la
     * persona del plan, si la vista tiene una y solo una. Una ejecución está hecha si esa cuenta tiene una salida de
     * inversión de su importe ese día o en los [MARGEN_PLAN_DIAS] siguientes; cada salida vale para una sola.
     */
    private fun dePlanes(
        planes: List<Plan>,
        cuentas: List<Cuenta>,
        movs: List<Movimiento>,
        referencia: (String) -> LocalDate,
        hoy: LocalDate,
        fin: LocalDate,
    ): List<Previsto> {
        if (planes.isEmpty()) return emptyList()
        val salidas = movs.filter { clase(it) == ClasePrevisto.INVERSION }.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id }).toMutableList()
        val lista = mutableListOf<Previsto>()
        for (plan in planes.sortedBy { it.id }) {
            val cuenta = cuentas.singleOrNull { it.esTradeRepublic && it.titular == Titular.de(plan.persona) } ?: continue
            val desde = referencia(cuenta.id).minusDays(MARGEN_PLAN_DIAS)
            for ((dia, hasta) in ejecuciones(plan, desde, fin, hoy)) {
                val hecha = salidas.firstOrNull {
                    it.cuentaId == cuenta.id && -it.importe == plan.importe && !it.fecha.isBefore(dia) && !it.fecha.isAfter(hasta)
                }
                if (hecha != null) {
                    salidas.remove(hecha)
                    continue
                }
                // En un plan sin día fijo, lo que queda de semana empieza hoy.
                val fecha = if (plan.diaFijo || !dia.isBefore(hoy)) dia else hoy
                if (!plan.activoEn(fecha) || fecha.isAfter(fin)) continue
                lista += Previsto(
                    clase = ClasePrevisto.INVERSION,
                    cuentaId = cuenta.id,
                    nombre = "",
                    clave = "plan:" + plan.id,
                    categoria = Categoria.INVERSION,
                    fecha = fecha,
                    importe = plan.importe,
                    entra = false,
                    variable = false,
                    cadaMeses = 0,
                    atrasado = fecha.isBefore(hoy),
                )
            }
        }
        return lista
    }

    /**
     * Los días de [desde] a [fin] en que toca una ejecución de [plan], cada uno con el último día en que puede estar
     * apuntada. Con día fijo, cada semana ese día; sin día fijo, una por semana (de lunes a domingo) de las que aún
     * no han acabado a [hoy].
     */
    private fun ejecuciones(plan: Plan, desde: LocalDate, fin: LocalDate, hoy: LocalDate): List<Pair<LocalDate, LocalDate>> {
        if (plan.diaFijo) {
            return generateSequence(desde) { it.plusDays(1) }.takeWhile { !it.isAfter(fin) }
                .filter { it.dayOfWeek.value == plan.diaSemana && plan.activoEn(it) }
                .map { it to it.plusDays(MARGEN_PLAN_DIAS) }
                .toList()
        }
        return generateSequence(hoy.with(DayOfWeek.MONDAY)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(fin) }
            .map { it to it.plusDays(6) }
            .toList()
    }

    // ---- Saldos ----

    /** El saldo de [cuenta] día a día con lo previsto para ella; null si no tiene saldo leído. */
    private fun saldo(cuenta: Cuenta, previstos: List<Previsto>, hoy: LocalDate): SaldoPrevisto? {
        val inicial = cuenta.saldo ?: return null
        // Lo atrasado puede llegar en cualquier momento: cuenta desde hoy.
        val porDia = previstos.filter { it.cuentaId == cuenta.id }.groupBy { if (it.fecha.isBefore(hoy)) hoy else it.fecha }.toSortedMap()
        var saldo = inicial
        var minimo = inicial
        var diaMinimo = hoy
        var primerNegativo = if (inicial.esNegativo) hoy else null
        for ((dia, delDia) in porDia) {
            saldo += delDia.map { it.efecto }.suma()
            if (saldo < minimo) {
                minimo = saldo
                diaMinimo = dia
            }
            if (primerNegativo == null && saldo.esNegativo) primerNegativo = dia
        }
        return SaldoPrevisto(cuenta.id, inicial, saldo, minimo, diaMinimo, primerNegativo)
    }

    // ---- Cuentas menudas ----

    private fun enPositivo(importe: Dinero): Dinero = if (importe.esNegativo) -importe else importe

    /** Mediana de una lista no vacía de importes; con un número par, la media de los dos del centro. */
    internal fun mediana(importes: List<Dinero>): Dinero {
        val orden = importes.sorted()
        val n = orden.size
        return if (n % 2 == 1) orden[n / 2] else Analisis.media(listOf(orden[n / 2 - 1], orden[n / 2]), 2)
    }

    /** Días entre dos días del mes, dando la vuelta por el final: del 30 al 2 hay 3. */
    private fun diasEntre(a: Int, b: Int): Int = Math.abs(a - b).let { minOf(it, DIAS_DE_UN_MES - it) }

    /** Mediana de una lista no vacía; con un número par de valores, la de abajo (como en Recurrentes). */
    private fun medianaBaja(valores: List<Long>): Long = valores.sorted()[(valores.size - 1) / 2]
}

/** El concepto de un movimiento como se lee en una tarjeta: sin referencias ni mayúsculas de banco. */
object Concepto {

    /** Palabras con las que los bancos empiezan un concepto y que no dicen quién cobra. */
    private val ARRANQUE = setOf("compra", "compras", "tarj", "tarj.", "tarjeta", "pago", "recibo", "adeudo", "cargo", "domiciliacion")

    /** Formas de sociedad al final del nombre. */
    private val SOCIEDAD = setOf("sl", "s.l.", "s.l", "sa", "s.a.", "s.a", "slu", "s.l.u.", "sau", "s.a.u.")
    private val MINUSCULAS = setOf("de", "del", "la", "el", "los", "las", "y", "e", "a", "en", "con", "por", "para", "al")
    private val SIGLAS = Regex("([\\p{L}]\\.)+[\\p{L}]?")
    private val VOCALES = Regex("[aeiouáéíóúü]", RegexOption.IGNORE_CASE)
    private val ESPACIOS = Regex("\\s+")

    /**
     * `"COMPRA TARJ. 1234 MERCADONA AVDA. GOYA"` → `"Mercadona Avda. Goya"`, `"NOMINA TALLERES DEL EBRO SL"` →
     * `"Nomina Talleres del Ebro"`, `"NETFLIX.COM 0915"` → `"Netflix.com"`. Quita las palabras sin letras (referencias,
     * tarjetas), las de arranque del banco y la forma de sociedad del final, y pone en minúsculas lo que venía todo
     * en mayúsculas. Un texto que ya trae minúsculas conserva las suyas. Vacío si no queda nada.
     */
    fun legible(texto: String): String {
        var palabras = texto.trim().split(ESPACIOS).filter { p -> p.any { it.isLetter() } }
        while (palabras.size > 1 && palabras.first().lowercase() in ARRANQUE) palabras = palabras.drop(1)
        while (palabras.size > 1 && palabras.last().lowercase() in SOCIEDAD) palabras = palabras.dropLast(1)
        // Si trae alguna minúscula, alguien ya lo escribió con cuidado (el CSV de Trade Republic): se deja como viene.
        if (texto.any { it.isLowerCase() }) return palabras.joinToString(" ")
        return palabras.mapIndexed { i, p -> palabra(p, primera = i == 0) }.joinToString(" ")
    }

    private fun palabra(p: String, primera: Boolean): String {
        val minusculas = p.lowercase()
        return when {
            !primera && minusculas in MINUSCULAS -> minusculas
            SIGLAS.matches(p) -> p
            p.length <= 4 && !VOCALES.containsMatchIn(p) -> p
            else -> minusculas.replaceFirstChar { it.uppercase() }
        }
    }
}
