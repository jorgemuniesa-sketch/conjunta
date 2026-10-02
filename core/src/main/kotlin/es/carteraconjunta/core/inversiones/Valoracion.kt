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
    /** Precio actual: el último cierre hasta la fecha de la valoración. null = fondo sin precio, todo a coste. */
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

data class ValoracionTotal(val p1: ValoracionPersona, val p2: ValoracionPersona) : Cifras {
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

/**
 * Valoración de la cartera (ver *Compras automáticas de ETF*, puntos 6 y 7, y *Totales* en docs/PLAN.md).
 *
 * - Valor por ETF: (partida + compradas) × precio actual, redondeado a céntimos una sola vez (HALF_UP), más lo
 *   que cuente a coste. Los totales suman las cifras ya redondeadas de cada ETF, así que cuadran con las filas.
 * - Invertido por ETF: partida × precio medio (redondeado a céntimos, HALF_UP) más el importe de las compras.
 * - Sin estimaciones ([conEstimadas] = false) solo cuentan las participaciones de partida.
 */
object Valoracion {

    fun valorar(
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        conEstimadas: Boolean = true,
    ): ValoracionTotal = ValoracionTotal(
        valorarPersona(Persona.P1, fecha, partida, compras, precios, conEstimadas),
        valorarPersona(Persona.P2, fecha, partida, compras, precios, conEstimadas),
    )

    /** Las compras posteriores a [fecha] no cuentan, para poder rehacer fotos de días pasados. */
    fun valorarPersona(
        persona: Persona,
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        conEstimadas: Boolean = true,
    ): ValoracionPersona {
        val susPartidas = partida.filter { it.persona == persona }
        val susCompras = if (conEstimadas) compras.filter { it.persona == persona && !it.fecha.isAfter(fecha) } else emptyList()
        val isins = (susPartidas.map { it.isin } + susCompras.mapNotNull { it.isin }).toSortedSet()
        val etfs = isins.map { isin ->
            valorarEtf(isin, fecha, susPartidas.filter { it.isin == isin }, susCompras.filter { it.isin == isin }, precios)
        }
        return ValoracionPersona(
            persona = persona,
            etfs = etfs,
            sinAsignar = susCompras.filter { it.isin == null }.map { it.importe }.suma(),
            estimada = susCompras.isNotEmpty(),
        )
    }

    private fun valorarEtf(
        isin: String,
        fecha: LocalDate,
        partida: List<Participaciones>,
        compras: List<Compra>,
        precios: HistoricoPrecios,
    ): ValoracionEtf {
        val conPrecio = compras.filter { it.participaciones != null }
        val sinPrecio = compras.filter { it.participaciones == null }.map { it.importe }.suma()
        val participaciones = (partida.map { it.participaciones } + conPrecio.map { it.participaciones!! })
            .fold(BigDecimal.ZERO, BigDecimal::add)
        val invertidoPartida = partida.map { Dinero.deEuros(it.participaciones * it.precioMedio) }.suma()
        val invertidoCompras = conPrecio.map { it.importe }.suma()
        val invertido = invertidoPartida + invertidoCompras + sinPrecio
        val precio = precios.cierreEnOAntes(isin, fecha)?.takeIf { it.precio.signum() > 0 }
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
