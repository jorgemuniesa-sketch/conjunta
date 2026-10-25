package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** Lo que una persona tiene de un ETF un día dado. */
data class EstadoTenencia(
    /** Las participaciones conocidas: las reales del último dato más las de las compras posteriores con precio. */
    val participaciones: BigDecimal,
    /**
     * Lo que han costado las que quedan, redondeando cada parte a céntimos como la valoración: las vendidas ya no
     * cuentan (sale su coste medio, ver [Tenencia]). Lleva dentro [aCoste].
     */
    val invertido: Dinero,
    /** Lo mismo sin redondear y sin [aCoste], en euros: para el precio medio. */
    val pagado: BigDecimal,
    /** De ellas, las que vienen de compras posteriores al último dato real: la parte que es una estimación. */
    val compradas: BigDecimal,
    /** Compras posteriores al último dato real que aún no tienen precio: cuentan a coste, sin participaciones. */
    val aCoste: Dinero,
    /** Hay compras deducidas después del último dato real: las participaciones son una estimación. */
    val estimada: Boolean,
    /** Fecha del cuadre que manda ese día; null si aún manda la partida (o no hay nada). */
    val cuadre: LocalDate?,
    /**
     * Lo ganado (o perdido, en negativo) con las ventas hasta ese día: lo cobrado de cada una menos el coste medio de lo
     * que vendió. No está en [invertido] ni en el valor: es dinero que ya volvió a la cuenta.
     */
    val realizada: Dinero = Dinero.CERO,
)

/**
 * Las participaciones de una persona en un ETF a lo largo del tiempo, con una sola regla para toda la app (ver
 * *Compras automáticas de ETF* y *Cuadrar con Trade Republic* en docs/PLAN.md):
 *
 * - **Dato real**: la partida o, si lo hay y es de su fecha o posterior, el último cuadre hasta ese día.
 * - **Participaciones**: las del dato real más las de las compras posteriores a él. Las compras anteriores a un cuadre
 *   ya van dentro de lo que se contó ese día.
 * - **Invertido**: la partida a su precio medio más el importe de las compras, que es dinero que salió de la cuenta y
 *   no una estimación. Si un cuadre trae el precio medio de Trade Republic, lo invertido hasta ese día es el del bróker
 *   (participaciones por precio medio) y solo se suman las compras posteriores.
 * - **Ventas** (compras en negativo; decisión del dueño del 24 de octubre de 2026): de lo invertido sale el coste medio
 *   de lo vendido, no lo cobrado. Ese coste es lo pagado por las participaciones que había justo antes de la venta
 *   multiplicado por las vendidas y dividido entre las que había, redondeado a céntimos una sola vez (HALF_UP, como
 *   [Dinero.deEuros]); lo pagado baja en lo mismo sin redondear, para que el precio medio no cambie al vender. Una venta
 *   de todo lo que había se lleva todo lo invertido y deja 0. Lo cobrado menos ese coste es la ganancia realizada
 *   ([EstadoTenencia.realizada]), que se acumula aparte. Una venta cuando no se conoce ninguna participación no cambia
 *   ni lo invertido ni lo realizado: no se sabe lo que costó ([ComprasAutomaticas] ya no deja que pase).
 * - **Orden**: por días; dentro de un día, las compras antes que las ventas (como en el CSV de Trade Republic) y después
 *   por movimiento; el cuadre de un día va después de sus compras y ventas.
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
        .sortedWith(compareBy({ it.fecha }, { esVenta(it) }, { it.movimientoId }))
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
     * Lo que hay el día [fecha], con todo lo que se sabe: el último dato real (la partida o el cuadre) más las compras
     * posteriores hasta ese día. La partida cuenta siempre, como en la valoración. Una compra es del día en que
     * Trade Republic compró ([ComprasAutomaticas.diaDeCompra]): si es del día de un cuadre o anterior, ya va dentro.
     *
     * Se recorre todo en orden (ver la clase) porque el coste de una venta depende de lo que había justo antes.
     */
    fun estado(fecha: LocalDate): EstadoTenencia {
        val cuenta = Cuenta(participacionesPartida, invertidoPartida, pagadoPartida)
        val cuadres = this.cuadres.filter { !it.fecha.isAfter(fecha) }
        var siguiente = 0
        for (compra in compras) {
            if (compra.fecha.isAfter(fecha)) break
            // Los cuadres de los días anteriores a esta compra van antes; el de su mismo día, después.
            while (siguiente < cuadres.size && cuadres[siguiente].fecha.isBefore(compra.fecha)) cuenta.cuadrar(cuadres[siguiente++])
            cuenta.sumar(compra)
        }
        while (siguiente < cuadres.size) cuenta.cuadrar(cuadres[siguiente++])
        return cuenta.estado(cuadres.lastOrNull()?.fecha)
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

    /** La cuenta que se lleva al recorrer las compras, las ventas y los cuadres en orden. */
    private class Cuenta(
        var participaciones: BigDecimal,
        /** Lo invertido en las participaciones que hay, sin lo que cuenta a coste. */
        var invertido: Dinero,
        var pagado: BigDecimal,
    ) {
        /** Compras sin precio desde el último dato real: cuentan a coste hasta que un cuadre las mete dentro. */
        var aCoste: Dinero = Dinero.CERO
        var compradas: BigDecimal = BigDecimal.ZERO
        var estimada = false
        var realizada: Dinero = Dinero.CERO

        fun sumar(compra: Compra) {
            estimada = true
            val partes = compra.participaciones
            when {
                partes == null -> aCoste += compra.importe
                partes.signum() < 0 -> vender(partes.negate(), cobrado = -compra.importe)
                else -> {
                    invertido += compra.importe
                    pagado += compra.importe.aEuros()
                }
            }
            if (partes != null) {
                participaciones += partes
                compradas += partes
            }
        }

        /** De lo invertido sale el coste medio de las [vendidas]; lo [cobrado] menos ese coste es lo realizado. */
        private fun vender(vendidas: BigDecimal, cobrado: Dinero) {
            if (participaciones.signum() <= 0) return
            val coste = if (vendidas >= participaciones) {
                pagado = BigDecimal.ZERO
                invertido
            } else {
                val parte = pagado.multiply(vendidas).divide(participaciones, PRECISION)
                pagado -= parte
                Dinero.deEuros(parte)
            }
            invertido -= coste
            realizada += cobrado - coste
        }

        /**
         * Las participaciones pasan a ser las del cuadre. Sin precio medio, lo pagado no cambia y lo que contaba a coste
         * va ya dentro; con el del bróker, lo invertido es el suyo (lo realizado antes se queda: ese dinero ya volvió).
         */
        fun cuadrar(cuadre: Cuadre) {
            participaciones = cuadre.participaciones
            val precioMedio = cuadre.precioMedio
            if (precioMedio != null) {
                pagado = cuadre.participaciones * precioMedio
                invertido = Dinero.deEuros(pagado)
            } else {
                invertido += aCoste
                pagado += aCoste.aEuros()
            }
            aCoste = Dinero.CERO
            compradas = BigDecimal.ZERO
            estimada = false
        }

        fun estado(cuadre: LocalDate?) = EstadoTenencia(
            participaciones = participaciones,
            invertido = invertido + aCoste,
            pagado = pagado,
            compradas = compradas,
            aCoste = aCoste,
            estimada = estimada,
            cuadre = cuadre,
            realizada = realizada,
        )
    }

    companion object {

        /** Precisión de la división del coste de una venta, antes de redondearlo a céntimos. */
        private val PRECISION = MathContext.DECIMAL128

        private fun esVenta(compra: Compra) = (compra.participaciones?.signum() ?: 0) < 0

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
