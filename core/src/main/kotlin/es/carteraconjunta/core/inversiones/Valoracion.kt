package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Cifras comunes a un ETF, a una persona y al total. */
interface Cifras {
    val valor: Dinero
    val invertido: Dinero

    /** Incluye compras deducidas de las salidas de Trade Republic (participaciones estimadas). */
    val estimada: Boolean

    val ganancia: Dinero get() = valor - invertido

    /** Ganancia entre invertido, en tanto por ciento con 2 decimales (HALF_UP). null si no hay nada invertido. */
    val rentabilidad: BigDecimal? get() = Valoracion.rentabilidad(ganancia, invertido)
}

data class Resumen(override val valor: Dinero, override val invertido: Dinero, override val estimada: Boolean) : Cifras {
    companion object {
        val CERO = Resumen(Dinero.CERO, Dinero.CERO, false)
    }
}

data class ValoracionEtf(
    val isin: String,
    /** Participaciones de partida más las compradas con precio conocido. */
    val participaciones: BigDecimal,
    /**
     * Precio actual: el cierre del día de la valoración ([ValoracionTotal.fechaPrecios]) o, si el ETF va atrasado,
     * su último cierre anterior. null = fondo sin precio, todo a coste.
     */
    val precio: Precio?,
    override val valor: Dinero,
    override val invertido: Dinero,
    /** Parte del valor que cuenta a coste: compras sin precio o, si el fondo no tiene precio, todo. */
    val aCoste: Dinero,
    override val estimada: Boolean,
) : Cifras {
    val sinPrecio: Boolean get() = precio == null
}

data class ValoracionPersona(
    val persona: Persona,
    val etfs: List<ValoracionEtf>,
    /** Compras sin ETF asignado: cuentan a coste. */
    val sinAsignar: Dinero,
    override val estimada: Boolean,
) : Cifras {
    override val valor: Dinero get() = etfs.map { it.valor }.suma() + sinAsignar
    override val invertido: Dinero get() = etfs.map { it.invertido }.suma() + sinAsignar
}

data class ValoracionTotal(
    val p1: ValoracionPersona,
    val p2: ValoracionPersona,
    /**
     * Día de los cierres con los que se valora la cartera: el último en que todos los ETF con participaciones tienen
     * cierre (ver [Valoracion.cierres]). null si no hay participaciones o ningún ETF tiene precio.
     */
    val fechaPrecios: LocalDate? = null,
    /**
     * ISIN de los ETF con el precio atrasado: no hay un día reciente con cierre de todos y estos van con su último
     * cierre, anterior a [fechaPrecios]. Vacío cuando todos los precios son del mismo día.
     */
    val atrasados: List<String> = emptyList(),
) : Cifras {
    override val valor: Dinero get() = p1.valor + p2.valor
    override val invertido: Dinero get() = p1.invertido + p2.invertido
    override val estimada: Boolean get() = p1.estimada || p2.estimada
    val sinAsignar: Dinero get() = p1.sinAsignar + p2.sinAsignar

    fun de(persona: Persona) = if (persona == Persona.P1) p1 else p2

    /** Por ETF, sumando las dos personas. */
    val etfs: List<ValoracionEtf>
        get() = (p1.etfs + p2.etfs).groupBy { it.isin }.toSortedMap().map { (isin, lista) ->
            ValoracionEtf(
                isin = isin,
                participaciones = lista.fold(BigDecimal.ZERO) { acc, e -> acc + e.participaciones },
                precio = lista.firstNotNullOfOrNull { it.precio },
                valor = lista.map { it.valor }.suma(),
                invertido = lista.map { it.invertido }.suma(),
                aCoste = lista.map { it.aCoste }.suma(),
                estimada = lista.any { it.estimada },
            )
        }

    /** La cartera vista desde cada vista: la conjunta (Ibercaja) no tiene ETF. */
    fun vista(vista: Vista): Cifras = when (vista) {
        Vista.P1 -> p1
        Vista.P2 -> p2
        Vista.CONJUNTA -> Resumen.CERO
        Vista.TOTAL -> this
    }
}

/** Los cierres con los que se valora la cartera (ver [Valoracion.cierres]). */
class CierresValoracion(
    /** Día de la valoración; null si ningún ETF tiene precio. */
    val fecha: LocalDate?,
    /** El cierre de cada ETF con precio. */
    val porIsin: Map<String, Precio>,
    /** ISIN valorados con un cierre anterior a [fecha], por orden. */
    val atrasados: List<String>,
)

/**
 * Valoración de la cartera (ver *Compras automáticas de ETF*, puntos 6 y 7, y *Totales* en docs/PLAN.md).
 *
 * - Valor por ETF: (partida + compradas) × precio actual, redondeado a céntimos una sola vez (HALF_UP), más lo
 *   que cuente a coste. Los totales suman las cifras ya redondeadas de cada ETF, así que cuadran con las filas.
 * - Precio actual: todos los ETF se valoran con el cierre del mismo día ([cierres]), para no mezclar cierres de
 *   días distintos cuando el de hoy solo ha llegado para algunos.
 * - Invertido por ETF: partida × precio medio (redondeado a céntimos, HALF_UP) más el importe de las compras.
 * - Sin estimaciones ([conEstimadas] = false) solo cuentan las participaciones de partida.
 */
object Valoracion {

    /** Días naturales, hacia atrás desde el cierre más reciente, en los que se busca un día con cierre de todos los ETF. */
    const val DIAS_FECHA_COMUN = 7L

    /** Las compras posteriores a [fecha] no cuentan, para poder rehacer fotos de días pasados. */
    fun valorar(
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        conEstimadas: Boolean = true,
    ): ValoracionTotal {
        val cuentan = if (conEstimadas) compras.filter { !it.fecha.isAfter(fecha) } else emptyList()
        val conParticipaciones = conParticipaciones(partida, cuentan)
        val cierres = cierres(conParticipaciones, fecha, precios)
        // Un ETF sin participaciones (solo compras a coste) no cuenta para elegir el día: su precio no cambia el valor.
        val precioDe = { isin: String ->
            if (isin in conParticipaciones) cierres.porIsin[isin] else precios.cierreEnOAntes(isin, cierres.fecha ?: fecha)?.takeIf(::valido)
        }
        return ValoracionTotal(
            p1 = valorarPersona(Persona.P1, partida, cuentan, precioDe),
            p2 = valorarPersona(Persona.P2, partida, cuentan, precioDe),
            fechaPrecios = cierres.fecha,
            atrasados = cierres.atrasados,
        )
    }

    /**
     * La cartera de una persona, con los mismos cierres que la valoración de las dos ([valorar]): así cada vista
     * cuadra con el total.
     */
    fun valorarPersona(
        persona: Persona,
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        conEstimadas: Boolean = true,
    ): ValoracionPersona = valorar(fecha, partida, compras, precios, conEstimadas).de(persona)

    /**
     * Con qué cierre se valora cada ETF de [isins] (los que tienen participaciones) a fecha [hasta].
     *
     * El día de la valoración es el último en que todos tienen cierre, buscando como mucho [DIAS_FECHA_COMUN] días
     * naturales hacia atrás desde el cierre más reciente; todos van con el cierre de ese día. Si en esos días no hay
     * ninguno común (un ETF lleva más de una semana sin precio), el día es el del cierre más reciente, cada ETF va con
     * su último cierre y los que se quedan atrás salen en [CierresValoracion.atrasados]. Los ETF sin ningún precio
     * hasta [hasta] cuentan a coste y no entran aquí.
     */
    fun cierres(isins: Collection<String>, hasta: LocalDate, precios: HistoricoPrecios): CierresValoracion {
        val ultimos = isins.mapNotNull { precios.cierreEnOAntes(it, hasta)?.takeIf(::valido) }.associateBy { it.isin }
        val reciente = ultimos.values.maxOfOrNull { it.fecha } ?: return CierresValoracion(null, emptyMap(), emptyList())
        for (atras in 0..DIAS_FECHA_COMUN) {
            val dia = reciente.minusDays(atras)
            val delDia = ultimos.keys.mapNotNull { precios.cierreEn(it, dia)?.takeIf(::valido) }
            if (delDia.size == ultimos.size) return CierresValoracion(dia, delDia.associateBy { it.isin }, emptyList())
        }
        val atrasados = ultimos.values.filter { it.fecha.isBefore(reciente) }.map { it.isin }.sorted()
        return CierresValoracion(reciente, ultimos, atrasados)
    }

    private fun valido(precio: Precio) = precio.precio.signum() > 0

    /** ISIN con participaciones entre las dos personas: las de partida más las de las compras con precio. */
    private fun conParticipaciones(partida: Iterable<Participaciones>, compras: List<Compra>): Set<String> {
        val total = HashMap<String, BigDecimal>()
        partida.forEach { total.merge(it.isin, it.participaciones, BigDecimal::add) }
        compras.forEach { c ->
            val isin = c.isin
            val participaciones = c.participaciones
            if (isin != null && participaciones != null) total.merge(isin, participaciones, BigDecimal::add)
        }
        return total.filterValues { it.signum() != 0 }.keys
    }

    /** [compras] son ya las que cuentan: las de todas las personas hasta la fecha de la valoración. */
    private fun valorarPersona(
        persona: Persona,
        partida: Iterable<Participaciones>,
        compras: List<Compra>,
        precioDe: (String) -> Precio?,
    ): ValoracionPersona {
        val susPartidas = partida.filter { it.persona == persona }
        val susCompras = compras.filter { it.persona == persona }
        val isins = (susPartidas.map { it.isin } + susCompras.mapNotNull { it.isin }).toSortedSet()
        val etfs = isins.map { isin ->
            valorarEtf(isin, susPartidas.filter { it.isin == isin }, susCompras.filter { it.isin == isin }, precioDe(isin))
        }
        return ValoracionPersona(
            persona = persona,
            etfs = etfs,
            sinAsignar = susCompras.filter { it.isin == null }.map { it.importe }.suma(),
            estimada = susCompras.isNotEmpty(),
        )
    }

    private fun valorarEtf(isin: String, partida: List<Participaciones>, compras: List<Compra>, precio: Precio?): ValoracionEtf {
        val conPrecio = compras.filter { it.participaciones != null }
        val sinPrecio = compras.filter { it.participaciones == null }.map { it.importe }.suma()
        val participaciones = (partida.map { it.participaciones } + conPrecio.map { it.participaciones!! })
            .fold(BigDecimal.ZERO, BigDecimal::add)
        val invertidoPartida = partida.map { Dinero.deEuros(it.participaciones * it.precioMedio) }.suma()
        val invertidoCompras = conPrecio.map { it.importe }.suma()
        val invertido = invertidoPartida + invertidoCompras + sinPrecio
        return if (precio == null) {
            ValoracionEtf(isin, participaciones, null, invertido, invertido, invertido, compras.isNotEmpty())
        } else {
            val valor = Dinero.deEuros(participaciones * precio.precio) + sinPrecio
            ValoracionEtf(isin, participaciones, precio, valor, invertido, sinPrecio, compras.isNotEmpty())
        }
    }

    fun rentabilidad(ganancia: Dinero, invertido: Dinero): BigDecimal? {
        if (invertido.centimos <= 0) return null
        return BigDecimal.valueOf(ganancia.centimos)
            .multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(invertido.centimos), 2, RoundingMode.HALF_UP)
    }
}
