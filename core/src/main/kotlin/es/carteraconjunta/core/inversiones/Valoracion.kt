package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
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

    /**
     * Lo ganado (o perdido, en negativo) con las ventas: lo cobrado menos el coste medio de lo vendido ([Tenencia]). Ya
     * volvió a la cuenta, así que no está ni en [valor] ni en [invertido].
     */
    val realizada: Dinero

    /** La ganancia (o pérdida) de lo que queda: lo que vale menos lo que costó. */
    val ganancia: Dinero get() = valor - invertido

    /** La ganancia de lo que queda más la realizada al vender. */
    val gananciaTotal: Dinero get() = ganancia + realizada

    /**
     * La de lo que queda ([ganancia]) entre lo que costó ([invertido]), en tanto por ciento con 2 decimales (HALF_UP).
     * null si no hay nada invertido.
     */
    val rentabilidad: BigDecimal? get() = Valoracion.rentabilidad(ganancia, invertido)
}

data class Resumen(
    override val valor: Dinero,
    override val invertido: Dinero,
    override val estimada: Boolean,
    override val realizada: Dinero = Dinero.CERO,
) : Cifras {
    companion object {
        val CERO = Resumen(Dinero.CERO, Dinero.CERO, false)
    }
}

data class ValoracionEtf(
    val isin: String,
    /** Las del último dato real (la partida o un cuadre) más las compradas después con precio conocido. */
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
    /**
     * Día del cuadre con Trade Republic que manda en esta posición; null si aún manda la partida. Juntando las dos
     * personas, el más antiguo de los dos, y null si a alguna le falta.
     */
    val cuadre: LocalDate? = null,
    override val realizada: Dinero = Dinero.CERO,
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
    override val realizada: Dinero get() = etfs.map { it.realizada }.suma()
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
    override val realizada: Dinero get() = p1.realizada + p2.realizada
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
                cuadre = lista.map { it.cuadre }.takeIf { fechas -> fechas.all { it != null } }?.minOfOrNull { it!! },
                realizada = lista.map { it.realizada }.suma(),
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
 * - Participaciones de cada persona en cada ETF: las de su último dato real (la partida o un cuadre con Trade
 *   Republic) más las de las compras posteriores ([Tenencia]).
 * - Valor por ETF: participaciones × precio actual, redondeado a céntimos una sola vez (HALF_UP), más lo que cuente
 *   a coste. Los totales suman las cifras ya redondeadas de cada ETF, así que cuadran con las filas.
 * - Precio actual: todos los ETF se valoran con el cierre del mismo día ([cierres]), para no mezclar cierres de
 *   días distintos cuando el de hoy solo ha llegado para algunos.
 * - Invertido por ETF: partida × precio medio (redondeado a céntimos, HALF_UP) más el importe de las compras, menos el
 *   coste medio de lo vendido ([Tenencia]); con un cuadre que trae el precio medio del bróker, lo de ese día más las
 *   compras posteriores. La ganancia es la de lo que queda (valor − invertido) y lo ganado al vender va aparte
 *   ([Cifras.realizada]); la ganancia total es la suma de las dos.
 * - Siempre con todo lo que se sabe: la partida, los cuadres, las compras deducidas de las salidas de Trade Republic
 *   y lo invertido que aún no tiene ETF, a su importe. Con los mismos datos da lo mismo en los dos móviles.
 */
object Valoracion {

    /** Días naturales, hacia atrás desde el cierre más reciente, en los que se busca un día con cierre de todos los ETF. */
    const val DIAS_FECHA_COMUN = 7L

    /** Las compras y los cuadres posteriores a [fecha] no cuentan, para poder rehacer fotos de días pasados. */
    fun valorar(
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        cuadres: Iterable<Cuadre> = emptyList(),
    ): ValoracionTotal {
        val estados = Tenencia.todas(partida, compras, cuadres).map { it to it.estado(fecha) }
            // Un ETF del que ese día no cuenta nada (solo tiene compras posteriores) no sale; uno vendido entero, sí: lleva
            // lo ganado al venderlo.
            .filter { (_, e) ->
                e.participaciones.signum() != 0 || e.invertido != Dinero.CERO || e.estimada || e.cuadre != null || e.realizada != Dinero.CERO
            }
        val conParticipaciones = estados.filter { (_, e) -> e.participaciones.signum() != 0 }.mapTo(HashSet()) { (t, _) -> t.isin }
        val cierres = cierres(conParticipaciones, fecha, precios)
        // Un ETF sin participaciones (solo compras a coste) no cuenta para elegir el día: su precio no cambia el valor.
        val precioDe = { isin: String ->
            if (isin in conParticipaciones) cierres.porIsin[isin] else precios.cierreEnOAntes(isin, cierres.fecha ?: fecha)?.takeIf(::valido)
        }
        val sinAsignar = compras.filter { it.isin == null && !it.fecha.isAfter(fecha) }
        return ValoracionTotal(
            p1 = valorarPersona(Persona.P1, estados, sinAsignar, precioDe),
            p2 = valorarPersona(Persona.P2, estados, sinAsignar, precioDe),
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
        cuadres: Iterable<Cuadre> = emptyList(),
    ): ValoracionPersona = valorar(fecha, partida, compras, precios, cuadres).de(persona)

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

    /** [estados] son los de todas las personas el día de la valoración y [sinAsignar], las compras sin ETF que cuentan. */
    private fun valorarPersona(
        persona: Persona,
        estados: List<Pair<Tenencia, EstadoTenencia>>,
        sinAsignar: List<Compra>,
        precioDe: (String) -> Precio?,
    ): ValoracionPersona {
        val etfs = estados.filter { (t, _) -> t.persona == persona }.map { (t, e) -> valorarEtf(t.isin, e, precioDe(t.isin)) }
        val suyas = sinAsignar.filter { it.persona == persona }
        return ValoracionPersona(
            persona = persona,
            etfs = etfs,
            sinAsignar = suyas.map { it.importe }.suma(),
            estimada = suyas.isNotEmpty() || etfs.any { it.estimada },
        )
    }

    private fun valorarEtf(isin: String, estado: EstadoTenencia, precio: Precio?): ValoracionEtf =
        if (precio == null) {
            ValoracionEtf(
                isin, estado.participaciones, null, estado.invertido, estado.invertido, estado.invertido, estado.estimada, estado.cuadre,
                estado.realizada,
            )
        } else {
            val valor = Dinero.deEuros(estado.participaciones * precio.precio) + estado.aCoste
            ValoracionEtf(isin, estado.participaciones, precio, valor, estado.invertido, estado.aCoste, estado.estimada, estado.cuadre, estado.realizada)
        }

    fun rentabilidad(ganancia: Dinero, invertido: Dinero): BigDecimal? {
        if (invertido.centimos <= 0) return null
        return BigDecimal.valueOf(ganancia.centimos)
            .multiply(BigDecimal(100))
            .divide(BigDecimal.valueOf(invertido.centimos), 2, RoundingMode.HALF_UP)
    }
}
