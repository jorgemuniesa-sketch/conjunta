package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.time.LocalDate

/** Lo que una persona tiene de un ETF un día dado. */
data class EstadoTenencia(
    /** Las participaciones conocidas: las reales del último dato más las de las compras posteriores con precio. */
    val participaciones: BigDecimal,
    /** Lo que han costado, redondeando cada parte a céntimos como la valoración. */
    val invertido: Dinero,
    /** Lo mismo sin redondear, en euros: para el precio medio. */
    val pagado: BigDecimal,
    /** De ellas, las que vienen de compras posteriores al último dato real: la parte que es una estimación. */
    val compradas: BigDecimal,
    /** Compras posteriores al último dato real que aún no tienen precio: cuentan a coste, sin participaciones. */
    val aCoste: Dinero,
    /** Hay compras deducidas después del último dato real: las participaciones son una estimación. */
    val estimada: Boolean,
    /** Fecha del cuadre que manda ese día; null si aún manda la partida (o no hay nada). */
    val cuadre: LocalDate?,
)

/**
 * Las participaciones de una persona en un ETF a lo largo del tiempo, con una sola regla para toda la app (ver
 * *Compras automáticas de ETF* y *Cuadrar con Trade Republic* en docs/PLAN.md):
 *
 * - **Dato real**: la partida o, si lo hay y es de su fecha o posterior, el último cuadre hasta ese día.
 * - **Participaciones**: las del dato real más las de las compras posteriores a él. Las compras anteriores a un cuadre
 *   ya van dentro de lo que se contó ese día.
 * - **Invertido**: la partida a su precio medio más el importe de todas las compras, que es dinero que salió de la
 *   cuenta y no una estimación. Si el cuadre trae el precio medio de Trade Republic, lo invertido hasta ese día es el
 *   del bróker (participaciones por precio medio) y solo se suman las compras posteriores.
 * - **Estimada** solo si hay compras después del dato real.
 */
class Tenencia(
    val persona: Persona,
    val isin: String,
    partida: Iterable<Participaciones>,
    compras: Iterable<Compra>,
    cuadres: Iterable<Cuadre>,
) {
    private val partida = partida.filter { it.persona == persona && it.isin == isin }
    private val compras = compras.filter { it.persona == persona && it.isin == isin }
        .sortedWith(compareBy({ it.fecha }, { it.movimientoId }))
    private val fechaPartida: LocalDate? = this.partida.maxOfOrNull { it.aFecha }

    /** Los cuadres que valen: uno por día y ninguno anterior a la partida, que es un dato más reciente. */
    private val cuadres = cuadres.filter { it.persona == persona && it.isin == isin }
        .filter { fechaPartida == null || !it.fecha.isBefore(fechaPartida) }
        .sortedBy { it.fecha }

    private val participacionesPartida = this.partida.fold(BigDecimal.ZERO) { suma, p -> suma + p.participaciones }
    private val pagadoPartida = this.partida.fold(BigDecimal.ZERO) { suma, p -> suma + p.participaciones * p.precioMedio }
    private val invertidoPartida = this.partida.map { Dinero.deEuros(it.participaciones * it.precioMedio) }.suma()

    /** Si no hay nada: ni partida, ni compras, ni cuadres. */
    val vacia: Boolean get() = partida.isEmpty() && compras.isEmpty() && cuadres.isEmpty()

    /** El primer día del que se sabe lo que había: la partida o, si no hay, la primera compra o el primer cuadre. */
    val desde: LocalDate? get() = fechaPartida ?: listOfNotNull(compras.firstOrNull()?.fecha, cuadres.firstOrNull()?.fecha).minOrNull()

    /** El cuadre que manda el día [fecha]: el último hasta ese día. */
    fun cuadreEn(fecha: LocalDate): Cuadre? = cuadres.lastOrNull { !it.fecha.isAfter(fecha) }

    /**
     * Lo que hay el día [fecha], contando las compras hasta ese día. La partida cuenta siempre, como en la valoración.
     * Sin estimaciones ([conEstimadas] = false) solo cuenta el último dato real: la partida, o el cuadre con lo
     * invertido hasta su día.
     */
    fun estado(fecha: LocalDate, conEstimadas: Boolean = true): EstadoTenencia {
        val hasta = compras.filter { !it.fecha.isAfter(fecha) }
        val cuadre = cuadreEn(fecha)
        if (cuadre == null) {
            val cuentan = if (conEstimadas) hasta else emptyList()
            return sumar(participacionesPartida, invertidoPartida, pagadoPartida, cuentan, incluidas = emptyList(), cuadre = null)
        }
        val (incluidas, posteriores) = hasta.partition { !it.fecha.isAfter(cuadre.fecha) }
        val precioMedio = cuadre.precioMedio
        val cuentan = if (conEstimadas) posteriores else emptyList()
        return if (precioMedio != null) {
            val pagado = cuadre.participaciones * precioMedio
            sumar(cuadre.participaciones, Dinero.deEuros(pagado), pagado, cuentan, incluidas = emptyList(), cuadre = cuadre.fecha)
        } else {
            sumar(cuadre.participaciones, invertidoPartida, pagadoPartida, cuentan, incluidas, cuadre.fecha)
        }
    }

    /**
     * Las participaciones al cierre del día [fecha], para seguir la posición día a día. null antes del primer día del
     * que se sabe algo ([desde]): de entonces no hay dato.
     */
    fun participacionesEn(fecha: LocalDate): BigDecimal? {
        val primero = desde ?: return null
        if (fecha.isBefore(primero)) return null
        return estado(fecha).participaciones
    }

    /**
     * [base] es el dato real; [posteriores], las compras que se le suman con sus participaciones; [incluidas], las
     * anteriores a un cuadre, de las que solo cuenta el dinero.
     */
    private fun sumar(
        base: BigDecimal,
        invertidoBase: Dinero,
        pagadoBase: BigDecimal,
        posteriores: List<Compra>,
        incluidas: List<Compra>,
        cuadre: LocalDate?,
    ): EstadoTenencia {
        val conPrecio = posteriores.filter { it.participaciones != null }
        val aCoste = posteriores.filter { it.participaciones == null }.map { it.importe }.suma()
        val importes = (incluidas + conPrecio).map { it.importe }.suma()
        val compradas = conPrecio.fold(BigDecimal.ZERO) { suma, c -> suma + c.participaciones!! }
        return EstadoTenencia(
            participaciones = base + compradas,
            compradas = compradas,
            invertido = invertidoBase + importes + aCoste,
            pagado = pagadoBase + importes.aEuros(),
            aCoste = aCoste,
            estimada = posteriores.isNotEmpty(),
            cuadre = cuadre,
        )
    }

    companion object {

        /** Una [Tenencia] por cada persona y ETF con algo: partida, compras con ETF o cuadres. */
        fun todas(partida: Iterable<Participaciones>, compras: Iterable<Compra>, cuadres: Iterable<Cuadre>): List<Tenencia> {
            val claves = sortedSetOf(compareBy<Pair<Persona, String>>({ it.first }, { it.second }))
            partida.forEach { claves += it.persona to it.isin }
            compras.forEach { c -> c.isin?.let { claves += c.persona to it } }
            cuadres.forEach { claves += it.persona to it.isin }
            return claves.map { (persona, isin) -> Tenencia(persona, isin, partida, compras, cuadres) }
        }
    }
}
