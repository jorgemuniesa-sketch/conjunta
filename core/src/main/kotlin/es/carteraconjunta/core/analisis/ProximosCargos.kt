package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Marcas
import es.carteraconjunta.core.categorias.SegunElBanco
import es.carteraconjunta.core.categorias.TipoOperacion
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.precios.CalendarioXetra
import es.carteraconjunta.core.suma
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/*
 * Lo que queda por llegar este mes en una vista: los recibos, suscripciones e ingresos que se repiten y aún no han
 * llegado, y el saldo que dejarán en cada cuenta. Parte de los gastos recurrentes de [Recurrentes] y añade lo que esa
 * detección no ve: los importes que varían (la luz), los recibos de cada dos o tres meses, los cargos de cada año, los
 * ingresos, los traspasos y los planes de inversión. De paso arma los recibos de la vista ([Recibos]), para que la
 * pantalla de recibos, la tarjeta de Inicio y los destacados digan lo mismo. Sin efectos secundarios y sin textos.
 */

/** Qué es algo que se repite. Solo los [CARGO] cuentan como «próximos cargos»; los demás mueven el saldo previsto. */
enum class ClasePrevisto {
    /** Un gasto: sale dinero y no es traspaso ni inversión. */
    CARGO,

    /** Entra dinero y no es un traspaso (la nómina); nunca un Bizum que entra ni una devolución ([ProximosCargos.seEspera]). */
    INGRESO,

    /** Una pata de un traspaso entre cuentas vuestras, entre o salga. */
    TRASPASO,

    /** Una salida de inversión: la de un plan, o una que se repite con su concepto. */
    INVERSION,
}

/** Movimientos de una cuenta que se repiten cada mes, cada dos o tres meses, o cada año. Los importes van en positivo. */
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
    /** Cada cuántos meses llega: 1, 2, 3 o 12 (solo los cargos). */
    val cadaMeses: Int,
    /** Día del mes en que suele llegar: la mediana de los últimos. */
    val diaHabitual: Int,
    /**
     * Importe que se espera del siguiente: el último si es fijo; la mediana de los tres últimos si varía. En un cargo
     * que ha cambiado de precio, el precio nuevo, y en uno de cada año, el último (ver [Recibos]).
     */
    val habitual: Dinero,
    /** Lo que se espera es una aproximación: el importe varía, o en uno de cada año, el último no fue el del año anterior. */
    val variable: Boolean,
    val cobros: Int,
    val primero: LocalDate,
    val ultimo: LocalDate,
    val ultimoImporte: Dinero,
    /**
     * Un cargo fijo de cada mes que acaba de cumplir sus tres primeros cobros: antes no había nada de ese comercio en
     * esa cuenta, y de esa cuenta hay movimientos de antes para saberlo.
     */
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
    /** 1, 2, 3 o 12; 0 en la ejecución de un plan semanal. */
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
    /** Todo lo que se repite en la vista, llegue o no en lo que queda de mes, salvo lo que no es un recibo ([ocultos]). */
    val series: List<SerieRecurrente>,
    /** Los recibos de [series] que ya han llegado este mes. */
    val llegados: List<ReciboLlegado>,
    /**
     * Los recibos y suscripciones de la vista ([Recibos]): todos, también los que parecen cancelados y los que alguien
     * ha dicho que no lo son. Para pintarlos, [Recibos.agrupar].
     */
    val recibos: List<Recibo> = emptyList(),
    /** Lo que alguien ha dicho que no es un recibo (ver [Recibos.oculto]): no se espera ni cuenta en [series]. */
    val ocultos: Set<String> = emptySet(),
    /**
     * La previsión de gasto de la vista a fin de mes, la del análisis y los presupuestos («Previsión a fin de mes»), si
     * quien la calcula la añade: con ella «Este mes» dice cómo acabaría el ahorro (`AhorroPrevisto`). null, sin ella.
     */
    val gastoPrevisto: Dinero? = null,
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
 *   fuera de las categorías de recibos y nunca en las del gasto de cada día). Todo eso, en los [MESES_DE_SERIES] meses
 *   anteriores al mes en curso y en lo que va de él. Y los cargos de cada año ([HUECO_ANUAL]), en los
 *   [MESES_DE_ANUALES] meses anteriores. Los movimientos sin concepto (Trade Republic sin CSV) solo forman serie si su
 *   importe es exactamente el mismo.
 * - **Importe esperado.** El último; si alguno de los tres últimos se aparta más de un 10 % de su mediana, esa
 *   mediana, y el importe se da por aproximado. Un cargo que ha cambiado de precio ([Recibos.cambio]) se espera al
 *   precio nuevo, y uno de cada año, por el último.
 * - **Día esperado.** El día del mes en que suele llegar (la mediana de los seis últimos), en el mes que toca según el
 *   último que llegó.
 * - **Llegado.** Lo está si el último de la serie ya es el de este ciclo. Un cargo fijo también se da por llegado si
 *   desde [ADELANTO_DIAS] días antes de su día ha llegado otro del mismo comercio y cuenta con otro importe, de entre
 *   la mitad y el doble del suyo.
 * - **Retraso.** Pasado su día sigue pendiente [GRACIA_DIAS] días ([GRACIA_ANUAL_DIAS] uno de cada año); después ese
 *   ciclo se da por perdido.
 * - **Saldo.** Cada cuenta parte de su saldo leído y de la fecha de ese saldo: lo esperado desde entonces que no ha
 *   llegado cuenta, y el saldo se mira al acabar cada día.
 * - **No es un recibo.** Lo que alguien ha ocultado en la pantalla de recibos no se espera ([Recibos.oculto]).
 * - **Ni Bizum que entra ni devoluciones.** No se esperan aunque lleguen cada mes ([seEspera]): no son ingresos, sino
 *   gasto que se devuelve, y la previsión de gasto ya los lleva en su media.
 */
object ProximosCargos {

    /** Días que un previsto sigue pendiente después de su día. */
    const val GRACIA_DIAS = 7L

    /** Días que un cargo de cada año sigue pendiente después de su día: el día de lo que llega una vez al año baila más. */
    const val GRACIA_ANUAL_DIAS = 20L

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

    /**
     * Meses enteros antes del mes en curso en los que se buscan las series de cada mes, cada dos y cada tres: los del
     * análisis del mes, para que las series sean las mismas aunque se lean más movimientos.
     */
    const val MESES_DE_SERIES = 12L

    /** Meses enteros antes del mes en curso en los que se buscan los cargos de cada año: el de este mes se espera por los de los dos anteriores. */
    const val MESES_DE_ANUALES = 24L

    /** Días entre dos cargos seguidos de cada año: un año, con unas tres semanas de margen. */
    val HUECO_ANUAL: LongRange = 345L..385L

    /** Un cargo de cada año sigue esperándose hasta estos días después del último: el año y un mes de margen. */
    const val DIAS_VIVO_ANUAL = 395L

    /** Cargos que hacen falta para hablar de algo de cada año. */
    const val COBROS_MINIMOS_ANUAL = 2

    /**
     * En un cargo de cada año, el mayor importe no pasa de vez y media el menor: el precio puede cambiar de un año a
     * otro (una renovación, una subida). Y desde el primero no hay otro cargo de ese comercio en esa cuenta de un importe
     * así de parecido: no es algo que se compra de vez en cuando.
     */
    const val MARGEN_ANUAL_POR_CIENTO = 150L

    /** Las categorías de lo que llega domiciliado, por nómina o entre cuentas vuestras. */
    val DE_RECIBO: Set<Categoria> = setOf(
        Categoria.VIVIENDA, Categoria.SUMINISTROS, Categoria.HOGAR, Categoria.TELEFONO, Categoria.SEGUROS, Categoria.IMPUESTOS,
        Categoria.COMISIONES, Categoria.SUSCRIPCIONES, Categoria.EDUCACION, Categoria.NOMINA, Categoria.AYUDAS,
        Categoria.INTERESES, Categoria.TRASPASO, Categoria.INVERSION,
    )

    /**
     * Las categorías de lo que se decide cada vez: la compra, comer fuera, moverse (también la gasolina y los viajes), las
     * tiendas, la ropa, el cuidado personal, el ocio, los regalos, el cajero y los Bizum.
     */
    val DEL_DIA_A_DIA: Set<Categoria> = setOf(
        Categoria.SUPERMERCADO, Categoria.RESTAURANTES, Categoria.TRANSPORTE, Categoria.COCHE, Categoria.VIAJES,
        Categoria.COMPRAS, Categoria.ROPA, Categoria.CUIDADO_PERSONAL, Categoria.OCIO, Categoria.REGALOS, Categoria.EFECTIVO,
        Categoria.BIZUM,
    )

    /**
     * Desde cuántos días atrás puede faltar por apuntar la ejecución de un plan: con festivos de Xetra de por medio, hasta
     * seis (ver [ComprasAutomaticas.ultimoApunte]).
     */
    private const val DIAS_ATRAS_PLAN = 7L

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
     * hasta [hoy] (para los cargos de cada año, los [MESES_DE_ANUALES] meses anteriores al mes de [hoy]), de todas las
     * cuentas o solo de las de la vista; [planes], los planes de inversión de todos; [ocultos], lo que alguien ha dicho
     * que no es un recibo ([Recibos.claveParaOcultar]).
     */
    fun calcular(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        planes: List<Plan> = emptyList(),
        ocultos: Set<String> = emptySet(),
    ): PrevisionDelMes = delMes(base(movimientos, cuentas, vista, hoy, planes, ocultos, YearMonth.from(hoy).atEndOfMonth()))

    /**
     * Lo mismo que [calcular] y, con las mismas series y en la misma pasada, el [Calendario] de los [dias] siguientes a
     * [hoy] (ver *Calendario* en docs/PLAN.md): lo que falta del mes es exactamente lo que el calendario prevé hasta fin
     * de mes.
     */
    fun conCalendario(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        planes: List<Plan> = emptyList(),
        ocultos: Set<String> = emptySet(),
        dias: Long = Calendario.HORIZONTE_DIAS,
    ): Pair<PrevisionDelMes, Calendario> {
        val base = base(movimientos, cuentas, vista, hoy, planes, ocultos, hoy.plusDays(dias))
        return delMes(base) to Calendario.de(base, movimientos, cuentas)
    }

    /** Lo previsto de una vista hasta [Base.fin], con todo lo que hace falta para el mes y para el calendario. */
    internal class Base(
        val vista: Vista,
        val hoy: LocalDate,
        val fin: LocalDate,
        /** Las cuentas de la vista, en su orden. */
        val cuentas: List<Cuenta>,
        /** Los movimientos de la vista hasta hoy, sin los de importe cero. */
        val movimientos: List<Movimiento>,
        /** Todo lo previsto hasta [fin], sin ordenar. */
        val previstos: List<Previsto>,
        val series: List<SerieRecurrente>,
        val llegados: List<ReciboLlegado>,
        val recibos: List<Recibo>,
        val ocultos: Set<String>,
        /** La fecha desde la que se mira cada cuenta: la de su saldo, si es de antes de hoy. */
        val referencia: (String) -> LocalDate,
    )

    /** El orden de lo previsto: por día, del mayor importe al menor. */
    internal val ORDEN_PREVISTOS: Comparator<Previsto> =
        compareBy<Previsto> { it.fecha }.thenByDescending { it.importe }.thenBy { it.nombre }.thenBy { it.cuentaId }

    /** Lo que falta del mes de hoy, de lo previsto en [base]. */
    private fun delMes(base: Base): PrevisionDelMes {
        val mes = YearMonth.from(base.hoy)
        val fin = mes.atEndOfMonth()
        val previstos = base.previstos.filter { !it.fecha.isAfter(fin) }
        return PrevisionDelMes(
            vista = base.vista,
            mes = mes,
            hoy = base.hoy,
            cargos = previstos.filter { it.clase == ClasePrevisto.CARGO }.sortedWith(ORDEN_PREVISTOS),
            ingresos = previstos.filter { it.clase == ClasePrevisto.INGRESO }.sortedWith(ORDEN_PREVISTOS),
            otros = previstos.filter { it.clase == ClasePrevisto.TRASPASO || it.clase == ClasePrevisto.INVERSION }.sortedWith(ORDEN_PREVISTOS),
            saldos = base.cuentas.mapNotNull { saldo(it, previstos, base.hoy, fin) },
            series = base.series,
            llegados = base.llegados,
            recibos = base.recibos,
            ocultos = base.ocultos,
        )
    }

    /**
     * Lo previsto en las cuentas de [vista] desde la fecha de su saldo hasta [fin]: las mismas reglas para el mes y para
     * el calendario. Lo que no cabe hasta [fin] no se prevé, pero las series y los recibos son los mismos.
     */
    internal fun base(
        movimientos: List<Movimiento>,
        cuentas: List<Cuenta>,
        vista: Vista,
        hoy: LocalDate,
        planes: List<Plan>,
        ocultos: Set<String>,
        fin: LocalDate,
    ): Base {
        val mes = YearMonth.from(hoy)
        val deLaVista = cuentas.filter { vista.incluye(it.titular) }
        val movs = Totales.deLaVista(movimientos, cuentas, vista).filter { !it.fecha.isAfter(hoy) && it.importe.centimos != 0L }
        // Cada cuenta se mira desde la fecha de su saldo: lo que se esperaba después y no está es lo que le falta.
        val referencias = deLaVista.associate { c -> c.id to (c.fechaSaldo?.takeIf { it.isBefore(hoy) } ?: hoy) }
        fun referencia(cuentaId: String) = referencias[cuentaId] ?: hoy

        val historia = Historia(movs)
        val series = detectar(movs, hoy, historia)
        val repuestos = repuestos(movs, series)
        // Las series de cargos que ya no siguen vivas: lo que parece cancelado, o la historia de un recibo que cambió de precio.
        val muertas = detectar(movs, hoy, historia, vivas = false)
            .filter { it.datos.clase == ClasePrevisto.CARGO && !sigueViva(it.datos, hoy) }
        val recibos = Recibos.calcular(series.filter { it.datos.clase == ClasePrevisto.CARGO }, repuestos, muertas, historia, hoy)
        // Lo que alguien ha dicho que no es un recibo no se espera, y se espera al precio nuevo lo que ha cambiado de precio.
        val visibles = series.filter { s -> recibos.deSerie[s]?.let { !Recibos.oculto(it, ocultos) } ?: true }
        fun esperada(s: Serie): SerieRecurrente =
            recibos.deSerie[s]?.let { r -> s.datos.copy(habitual = r.importe, variable = r.variable) } ?: s.datos

        val previstos = mutableListOf<Previsto>()
        val llegados = mutableListOf<ReciboLlegado>()
        for (s in visibles) {
            val d = s.datos
            if (d.clase == ClasePrevisto.CARGO && YearMonth.from(d.ultimo) == mes) llegados += llegado(s)
            // El mismo comercio ha cobrado otro importe cuando tocaba: es el de este ciclo (habrá cambiado de precio).
            val otro = repuestos[s]
            if (otro != null && YearMonth.from(otro.fecha) == mes) llegados += ReciboLlegado(d, otro.fecha, -otro.importe, d.habitual)
            previstos += pendientes(esperada(s), otro?.fecha ?: d.ultimo, referencia(d.cuentaId), hoy, fin)
        }
        previstos += patasQueFaltan(previstos, visibles, movs)
        previstos += dePlanes(planes, deLaVista, movs, ::referencia, hoy, fin)

        return Base(
            vista = vista,
            hoy = hoy,
            fin = fin,
            cuentas = deLaVista,
            movimientos = movs,
            previstos = previstos,
            series = visibles.map(::esperada),
            llegados = llegados.sortedWith(compareBy<ReciboLlegado> { it.fecha }.thenBy { it.serie.nombre }),
            recibos = recibos.todos,
            ocultos = ocultos,
            referencia = ::referencia,
        )
    }

    /**
     * Las nóminas que se esperan hasta [fin] en cualquier cuenta (con categoría nómina): para saber cuándo llega la
     * próxima en una vista que no la cobra (la conjunta). Son las mismas series que vería la vista total.
     */
    internal fun nominas(movimientos: List<Movimiento>, cuentas: List<Cuenta>, hoy: LocalDate, fin: LocalDate): List<Previsto> {
        val ingresos = Totales.deLaVista(movimientos, cuentas, Vista.TOTAL)
            .filter { !it.fecha.isAfter(hoy) && it.importe.centimos != 0L && clase(it) == ClasePrevisto.INGRESO }
        val referencias = cuentas.associate { c -> c.id to (c.fechaSaldo?.takeIf { it.isBefore(hoy) } ?: hoy) }
        // Las series de ingresos salen igual con solo los ingresos: cada clase se busca aparte.
        return detectar(ingresos, hoy).map { it.datos }
            .filter { it.categoria == Categoria.NOMINA }
            .flatMap { pendientes(it, it.ultimo, referencias[it.cuentaId] ?: hoy, hoy, fin) }
    }

    /**
     * Los recibos que aún faltan en el mes de [prevision], por categoría (los de sin categoría, en otros gastos): la
     * previsión de fin de mes del análisis y de los presupuestos no baja de lo gastado más ellos ([Prevision.proyectar]).
     */
    fun recibosQueFaltan(prevision: PrevisionDelMes): Map<Categoria, Dinero> =
        prevision.cargos.groupBy { it.categoria ?: Categoria.OTROS_GASTOS }.mapValues { (_, l) -> l.map { it.importe }.suma() }

    /**
     * Si [m] puede ser de algo que se espera (ver *Próximos cargos* en docs/PLAN.md; decidido por el dueño el 24 de octubre
     * de 2026). Un Bizum que entra y lo que devuelve un gasto ([Devoluciones.esDevolucion]) no: no son ingresos de
     * *Totales*, sino gasto que se resta, y la previsión de gasto del mes ya los cuenta en su media de los meses previos.
     * Así ni «Este mes» ni el widget, el calendario, los avisos o los destacados echan de menos un «ingreso» que es un
     * Bizum. Lo que alguien pone a mano en una categoría de ingreso sí es un ingreso, y se espera si se repite.
     */
    internal fun seEspera(m: Movimiento): Boolean =
        !Devoluciones.esDevolucion(m) && !(m.categoria == Categoria.BIZUM && m.importe.centimos > 0)

    /** La clase de un movimiento, con las reglas de *Totales*. */
    fun clase(m: Movimiento): ClasePrevisto = when {
        m.categoria == Categoria.TRASPASO -> ClasePrevisto.TRASPASO
        m.categoria == Categoria.INVERSION -> ClasePrevisto.INVERSION
        m.importe.centimos > 0 -> ClasePrevisto.INGRESO
        else -> ClasePrevisto.CARGO
    }

    // ---- Qué se repite ----

    /**
     * Lo que se sabe de antes de cada serie, con todos los movimientos de la vista (no solo los de los meses en que se
     * buscan las series): desde cuándo hay datos de cada cuenta y qué ha cobrado cada comercio.
     */
    internal class Historia(val movimientos: List<Movimiento>) {
        private val primeras: Map<String, LocalDate> = movimientos.groupBy { it.cuentaId }.mapValues { (_, l) -> l.minOf { it.fecha } }
        private val porComercio: Map<Triple<String, String, ClasePrevisto>, List<Movimiento>> =
            movimientos.groupBy { Triple(it.cuentaId, claveDe(it), clase(it)) }

        /**
         * Antes de [primero] no había nada de ese comercio y clase en esa cuenta (sin concepto, nada de [importe] exacto) y
         * de esa cuenta hay movimientos de al menos [cadaMeses] meses antes: si lo hubiera habido, se vería. Sin datos de
         * antes no se puede decir que algo es nuevo.
         */
        fun nadaAntes(cuentaId: String, clave: String, clase: ClasePrevisto, primero: LocalDate, cadaMeses: Int, importe: Dinero): Boolean {
            val desde = primeras[cuentaId] ?: return false
            if (desde.isAfter(primero.minusMonths(cadaMeses.toLong()))) return false
            return porComercio[Triple(cuentaId, clave, clase)].orEmpty()
                .none { it.fecha.isBefore(primero) && (clave.isNotEmpty() || enPositivo(it.importe) == importe) }
        }
    }

    /**
     * Todas las series vivas a [hoy] en [todos], que ya son los de la vista hasta hoy, salvo lo que no se espera
     * ([seEspera]). Con [vivas] a false da también las que ya no lo están (lo que parece cancelado), como si se miraran
     * el día de su último cobro.
     */
    internal fun detectar(todos: List<Movimiento>, hoy: LocalDate, historia: Historia = Historia(todos), vivas: Boolean = true): List<Serie> {
        val series = mutableListOf<Serie>()
        val movs = todos.filter(::seEspera)
        // Lo de cada mes, cada dos y cada tres, en los mismos meses que el análisis del mes.
        val desde = YearMonth.from(hoy).minusMonths(MESES_DE_SERIES).atDay(1)
        val porClase = movs.filter { !it.fecha.isBefore(desde) }.groupBy(::clase)

        // Los cargos fijos de cada mes son los de Recurrentes: los mismos que enseña el análisis del mes.
        val gastos = porClase[ClasePrevisto.CARGO].orEmpty()
        val gruposDeGasto = gastos.groupBy { it.cuentaId to claveDe(it) }
        val conFijo = HashSet<Pair<String, String>>()
        for (r in Recurrentes.detectar(gastos, hoy, vivas)) {
            val grupo = gruposDeGasto[r.cuentaId to r.clave] ?: continue
            val miembros = Recurrentes.porImporte(grupo)
                .firstOrNull { serie -> serie.any { it.fecha == r.ultimoCobro && -it.importe == r.importe } } ?: continue
            conFijo += r.cuentaId to r.clave
            series += construir(ClasePrevisto.CARGO, r.clave, miembros, cadaMeses = 1, fija = true, historia = historia)
        }

        // Lo demás: el grupo entero de cada cuenta, clase, comercio y sentido, si llega con una cadencia.
        for ((clase, deClase) in porClase) {
            for ((grupoDe, grupo) in deClase.groupBy { Triple(it.cuentaId, claveDe(it), it.importe.centimos > 0) }) {
                val (cuentaId, clave) = grupoDe
                if (clase == ClasePrevisto.CARGO && (cuentaId to clave) in conFijo) continue
                // Sin concepto no se sabe de quién es cada movimiento: solo se juntan los del mismo importe exacto.
                val candidatos = if (clave.isEmpty()) grupo.groupBy { it.importe }.values else listOf(grupo)
                candidatos.forEach { candidato -> periodica(clase, clave, candidato, hoy, historia, vivas)?.let(series::add) }
            }
        }

        // Y lo de cada año, con todo lo que se ha leído.
        series += anuales(movs, series, hoy, historia, vivas)
        return series.sortedWith(
            compareBy<Serie> { it.datos.clase }.thenBy { it.datos.cuentaId }.thenBy { it.datos.clave }.thenBy { it.datos.habitual },
        )
    }

    private fun claveDe(m: Movimiento): String = Comercios.clave(Comercios.texto(m))

    /** La serie de [grupo] si llega cada mes, cada dos o cada tres y (con [vivas]) sigue viva; null si no. */
    private fun periodica(clase: ClasePrevisto, clave: String, grupo: List<Movimiento>, hoy: LocalDate, historia: Historia, vivas: Boolean): Serie? {
        if (grupo.size < Recurrentes.MESES_MINIMOS) return null
        val porFecha = grupo.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val huecos = porFecha.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.fecha, b.fecha) }
        val mediana = medianaBaja(huecos)
        val cadencia = CADENCIAS.firstOrNull { mediana in it.mediana } ?: return null
        if (huecos.count { it in cadencia.hueco } * 10 < huecos.size * HUECOS_BUENOS_MINIMO_POR_DIEZ) return null
        if (vivas && ChronoUnit.DAYS.between(porFecha.last().fecha, hoy) > cadencia.diasViva) return null
        if (porFecha.map { YearMonth.from(it.fecha) }.distinct().size < Recurrentes.MESES_MINIMOS) return null
        val serie = construir(clase, clave, porFecha, cadencia.meses, fija = false, historia = historia)
        // Un recibo llega por las mismas fechas; unas compras que por azar distan un mes, no.
        val recientes = porFecha.takeLast(RECIENTES)
        val enSuDia = recientes.count { diasEntre(it.fecha.dayOfMonth, serie.datos.diaHabitual) <= MARGEN_DEL_DIA }
        if (enSuDia * 10 < recientes.size * HUECOS_BUENOS_MINIMO_POR_DIEZ) return null
        val minimos = cobrosMinimos(serie.datos) ?: return null
        if (porFecha.size < minimos) return null
        return serie
    }

    /**
     * Los cargos de cada año. En cada cuenta y comercio (sin concepto, en cada importe exacto de la cuenta), los cargos
     * que no son de otra serie, por importes parecidos (el mayor no pasa de vez y media el menor): los últimos, si cada
     * uno llegó a [HUECO_ANUAL] días del anterior, son una serie de cada año con al menos [COBROS_MINIMOS_ANUAL]. No lo
     * son si desde el primero ese comercio ha cobrado en esa cuenta otro importe parecido (entre dos tercios del menor y
     * vez y media el mayor), ni en las categorías del gasto de cada día (salvo que el banco diga que todos llegaron
     * domiciliados, ver [SegunElBanco]). Con [vivas], solo las que llegaron hace
     * [DIAS_VIVO_ANUAL] días o menos.
     */
    private fun anuales(movs: List<Movimiento>, otras: List<Serie>, hoy: LocalDate, historia: Historia, vivas: Boolean): List<Serie> {
        val deOtra = otras.flatMap { it.miembros }.mapTo(HashSet()) { it.cuentaId to it.id }
        val lista = mutableListOf<Serie>()
        val cargos = movs.filter { clase(it) == ClasePrevisto.CARGO }
        for ((grupoDe, grupo) in cargos.groupBy { it.cuentaId to claveDe(it) }) {
            val clave = grupoDe.second
            val libres = grupo.filter { (it.cuentaId to it.id) !in deOtra }
            if (libres.size < COBROS_MINIMOS_ANUAL) continue
            val bandas = if (clave.isEmpty()) libres.groupBy { it.importe }.values.toList() else bandasAnuales(libres)
            for (banda in bandas) {
                val cadena = cadenaAnual(banda) ?: continue
                val enCadena = cadena.mapTo(HashSet()) { it.id }
                val bajo = cadena.minOf { -it.importe.centimos }
                val alto = cadena.maxOf { -it.importe.centimos }
                val desde = cadena.first().fecha
                val parecido = grupo.any { m ->
                    val importe = -m.importe.centimos
                    m.id !in enCadena && !m.fecha.isBefore(desde) &&
                        importe * MARGEN_ANUAL_POR_CIENTO >= bajo * 100 && importe * 100 <= alto * MARGEN_ANUAL_POR_CIENTO
                }
                if (parecido) continue
                // Lo del gasto de cada día no es un recibo, salvo que el banco diga que llegó domiciliado.
                val domiciliado = cadena.all { SegunElBanco.operacion(it) == TipoOperacion.RECIBO }
                if (!domiciliado && Comercios.masRepetido(cadena.mapNotNull { it.categoria }) in DEL_DIA_A_DIA) continue
                if (vivas && ChronoUnit.DAYS.between(cadena.last().fecha, hoy) > DIAS_VIVO_ANUAL) continue
                lista += construir(ClasePrevisto.CARGO, clave, cadena, cadaMeses = 12, fija = false, historia = historia)
            }
        }
        return lista
    }

    /** Los cargos por importes parecidos: de menor a mayor, cada banda empieza en el más barato que queda y recoge los que no pasan de vez y media. */
    private fun bandasAnuales(cargos: List<Movimiento>): List<List<Movimiento>> {
        val ordenados = cargos.sortedWith(compareBy<Movimiento> { -it.importe.centimos }.thenBy { it.fecha })
        val bandas = mutableListOf<List<Movimiento>>()
        var i = 0
        while (i < ordenados.size) {
            val base = -ordenados[i].importe.centimos
            var j = i
            while (j < ordenados.size && (-ordenados[j].importe.centimos) * 100 <= base * MARGEN_ANUAL_POR_CIENTO) j++
            bandas += ordenados.subList(i, j)
            i = j
        }
        return bandas
    }

    /** Los últimos cargos de [banda] que van uno por año, del más antiguo al más reciente; null si no llegan a [COBROS_MINIMOS_ANUAL]. */
    private fun cadenaAnual(banda: List<Movimiento>): List<Movimiento>? {
        val porFecha = banda.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        var i = porFecha.lastIndex
        while (i > 0 && ChronoUnit.DAYS.between(porFecha[i - 1].fecha, porFecha[i].fecha) in HUECO_ANUAL) i--
        return porFecha.subList(i, porFecha.size).takeIf { it.size >= COBROS_MINIMOS_ANUAL }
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
        historia: Historia,
    ): Serie {
        val porFecha = miembros.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val ultimo = porFecha.last()
        val importes = porFecha.map { enPositivo(it.importe) }
        val ultimos = importes.takeLast(ULTIMOS)
        val centro = mediana(ultimos)
        val anual = cadaMeses == 12
        val variable = when {
            fija -> false
            // De un año a otro el precio puede cambiar: si el último no fue el del año anterior, el siguiente es una aproximación.
            anual -> !Recibos.mismoPrecio(importes[importes.size - 2], importes.last())
            else -> ultimos.any { Math.abs(it.centimos - centro.centimos) * 10 > centro.centimos }
        }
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
            habitual = if (variable && !anual) centro else importes.last(),
            variable = variable,
            cobros = porFecha.size,
            primero = primero,
            ultimo = ultimo.fecha,
            ultimoImporte = importes.last(),
            nueva = fija && cadaMeses == 1 && clave.isNotEmpty() && porFecha.size == Recurrentes.MESES_MINIMOS &&
                historia.nadaAntes(ultimo.cuentaId, clave, clase, primero, cadaMeses, importes.last()),
        )
        return Serie(datos, porFecha, fija)
    }

    /** Si la serie sigue esperándose a [hoy]: su último cobro no es más antiguo de lo que aguanta su cadencia. */
    internal fun sigueViva(serie: SerieRecurrente, hoy: LocalDate): Boolean =
        ChronoUnit.DAYS.between(serie.ultimo, hoy) <= diasViva(serie.cadaMeses)

    /** Días desde el último cobro en que una serie de cada [cadaMeses] meses sigue esperándose. */
    internal fun diasViva(cadaMeses: Int): Long =
        CADENCIAS.firstOrNull { it.meses == cadaMeses }?.diasViva ?: DIAS_VIVO_ANUAL

    /** Días que un previsto de cada [cadaMeses] meses sigue pendiente después de su día. */
    internal fun gracia(cadaMeses: Int): Long = if (cadaMeses == 12) GRACIA_ANUAL_DIAS else GRACIA_DIAS

    /** Los gastos de cada cuenta y comercio con algún cargo fijo que no son de ninguna serie, por fecha. */
    private fun cargosFueraDeSerie(movs: List<Movimiento>, series: List<Serie>): Map<Pair<String, String>, MutableList<Movimiento>> {
        val fijas = series.filter { it.fija }
        if (fijas.isEmpty()) return emptyMap()
        // Los de otra serie (uno de cada año del mismo comercio) tampoco ocupan el ciclo de una fija.
        val deSerie = series.flatMap { it.miembros }.map { it.cuentaId to it.id }.toSet()
        val grupos = fijas.map { it.datos.cuentaId to it.datos.clave }.toSet()
        return movs.asSequence()
            .filter { clase(it) == ClasePrevisto.CARGO && (it.cuentaId to it.id) !in deSerie }
            .map { (it.cuentaId to claveDe(it)) to it }
            .filter { it.first in grupos }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, lista) -> lista.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id }).toMutableList() }
    }

    /**
     * El cargo con otro importe que ha ocupado el ciclo de cada serie fija: el mismo comercio ha cobrado en esa cuenta,
     * desde [ADELANTO_DIAS] días antes de cuando tocaba, un importe de entre la mitad y el doble del suyo (habrá cambiado
     * de precio). Cada cargo vale para una sola serie.
     */
    private fun repuestos(movs: List<Movimiento>, series: List<Serie>): Map<Serie, Movimiento> {
        val fuera = cargosFueraDeSerie(movs, series)
        if (fuera.isEmpty()) return emptyMap()
        val lista = HashMap<Serie, Movimiento>()
        for (s in series) {
            if (!s.fija) continue
            val d = s.datos
            val candidatos = fuera[d.cuentaId to d.clave] ?: continue
            val limite = esperado(d.ultimo, d.cadaMeses, d.diaHabitual).minusDays(ADELANTO_DIAS)
            val otro = candidatos.firstOrNull {
                val importe = enPositivo(it.importe).centimos
                it.fecha.isAfter(d.ultimo) && !it.fecha.isBefore(limite) && importe * 2 >= d.habitual.centimos && importe <= d.habitual.centimos * 2
            } ?: continue
            candidatos.remove(otro)
            lista[s] = otro
        }
        return lista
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
     * esperaba antes de [referencia] sigue pendiente unos días ([gracia]); pasado ese plazo, el ciclo se salta.
     */
    private fun pendientes(serie: SerieRecurrente, desde: LocalDate, referencia: LocalDate, hoy: LocalDate, fin: LocalDate): List<Previsto> {
        val gracia = gracia(serie.cadaMeses)
        var fecha = esperado(desde, serie.cadaMeses, serie.diaHabitual)
        while (fecha.plusDays(gracia).isBefore(referencia)) {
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
     * inversión de su importe ese día o después, hasta el último en que el banco puede apuntarla
     * ([ComprasAutomaticas.ultimoApunte], que conoce los festivos de Xetra); cada salida vale para una sola.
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
            for ((dia, hasta) in ejecuciones(plan, referencia(cuenta.id), fin, hoy)) {
                val hecha = salidas.firstOrNull {
                    it.cuentaId == cuenta.id && -it.importe == plan.importe && !it.fecha.isBefore(dia) && !it.fecha.isAfter(hasta)
                }
                if (hecha != null) {
                    salidas.remove(hecha)
                    continue
                }
                // Con día fijo, el primero en que Xetra abre: ese sale el dinero. Sin él, lo que queda de semana empieza hoy.
                val fecha = if (plan.diaFijo) CalendarioXetra.siguienteOIgual(dia) else maxOf(dia, hoy)
                if ((!plan.diaFijo && !plan.activoEn(fecha)) || fecha.isAfter(fin)) continue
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
     * Los días hasta [fin] en que toca una ejecución de [plan], cada uno con el último día en que puede estar apuntada. Con
     * día fijo, cada semana ese día, desde las que a la fecha de lo leído ([leido]) aún podían faltar por apuntar; sin día
     * fijo, una por semana (de lunes a domingo) de las que aún no han acabado a [hoy].
     */
    private fun ejecuciones(plan: Plan, leido: LocalDate, fin: LocalDate, hoy: LocalDate): List<Pair<LocalDate, LocalDate>> {
        if (plan.diaFijo) {
            return generateSequence(leido.minusDays(DIAS_ATRAS_PLAN)) { it.plusDays(1) }.takeWhile { !it.isAfter(fin) }
                .filter { it.dayOfWeek.value == plan.diaSemana && plan.activoEn(it) }
                .map { it to ComprasAutomaticas.ultimoApunte(it) }
                .filter { (_, hasta) -> !hasta.isBefore(leido) }
                .toList()
        }
        return generateSequence(hoy.with(DayOfWeek.MONDAY)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(fin) }
            .map { it to it.plusDays(6) }
            .toList()
    }

    // ---- Saldos ----

    /** El saldo de [cuenta] día a día hasta [fin] con lo previsto para ella; null si no tiene saldo leído. */
    private fun saldo(cuenta: Cuenta, previstos: List<Previsto>, hoy: LocalDate, fin: LocalDate): SaldoPrevisto? {
        val diario = SaldoDiario.de(cuenta, previstos, hoy, fin) ?: return null
        val tramo = diario.tramo(hoy, fin)
        return SaldoPrevisto(cuenta.id, diario.inicial, tramo.final, tramo.minimo, tramo.diaMinimo, tramo.primerDiaEnNegativo)
    }

    /** El día en que cuenta un previsto para el saldo: lo atrasado puede llegar en cualquier momento, así que cuenta desde hoy. */
    internal fun diaDelSaldo(previsto: Previsto, hoy: LocalDate): LocalDate = if (previsto.fecha.isBefore(hoy)) hoy else previsto.fecha

    // ---- Cuentas menudas ----

    internal fun enPositivo(importe: Dinero): Dinero = if (importe.esNegativo) -importe else importe

    /** Mediana de una lista no vacía de importes; con un número par, la media de los dos del centro. */
    internal fun mediana(importes: List<Dinero>): Dinero {
        val orden = importes.sorted()
        val n = orden.size
        return if (n % 2 == 1) orden[n / 2] else Analisis.media(listOf(orden[n / 2 - 1], orden[n / 2]), 2)
    }

    /** Días entre dos días del mes, dando la vuelta por el final: del 30 al 2 hay 3. */
    internal fun diasEntre(a: Int, b: Int): Int = Math.abs(a - b).let { minOf(it, DIAS_DE_UN_MES - it) }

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
     *
     * De un recibo de una compañía conocida, su nombre: `"ENERGIA IBERDROLA CLIENTES S A"` → `"Iberdrola"` ([Marcas]). Y del
     * concepto que pone una notificación o el CSV de Trade Republic, el comercio si es un pago con tarjeta
     * (`"Pago con tarjeta · NETFLIX"` → `"Netflix"`); en lo demás se sigue diciendo qué operación es.
     */
    fun legible(texto: String): String {
        val partes = texto.trim().split(SEPARADOR, limit = 2)
        if (partes.size == 2 && partes[1].isNotBlank()) {
            return if (partes[0] == PAGO) legible(partes[1]) else partes[0] + SEPARADOR + legible(partes[1])
        }
        Marcas.de(texto)?.let { return it }
        var palabras = texto.trim().split(ESPACIOS).filter { p -> p.any { it.isLetter() } }
        while (palabras.size > 1 && palabras.first().lowercase() in ARRANQUE) palabras = palabras.drop(1)
        palabras = sinSociedad(palabras)
        // Si trae alguna minúscula, alguien ya lo escribió con cuidado (el CSV de Trade Republic): se deja como viene.
        if (texto.any { it.isLowerCase() }) return palabras.joinToString(" ")
        return palabras.mapIndexed { i, p -> palabra(p, primera = i == 0) }.joinToString(" ")
    }

    /** Sin la forma de la sociedad del final, también si el banco la separa: «TALLERES INVENTADOS S L». */
    private fun sinSociedad(todas: List<String>): List<String> {
        var palabras = todas
        while (true) {
            val cuantas = (1..3).firstOrNull { n -> palabras.size > n && palabras.takeLast(n).joinToString("").lowercase() in SOCIEDAD } ?: return palabras
            palabras = palabras.dropLast(cuantas)
        }
    }

    private const val SEPARADOR = " · "
    private const val PAGO = "Pago con tarjeta"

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
