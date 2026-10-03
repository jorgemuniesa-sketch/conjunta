package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Cuentas sobre una posición (las participaciones de partida y las compras de una persona, de un ETF o de lo que se le
 * pase ya filtrado) que la valoración no da: el precio medio y lo aportado hasta un día.
 */
object Posicion {

    /** Decimales del precio medio. */
    const val DECIMALES_PRECIO = 4

    /**
     * Lo que ha costado de media cada participación: lo pagado por las participaciones conocidas entre esas
     * participaciones, con [DECIMALES_PRECIO] decimales (HALF_UP). Las de partida cuentan a su precio medio y las
     * compradas por su importe; una compra que aún cuenta a coste (sin precio, y por tanto sin participaciones) no
     * entra. null si no hay participaciones.
     */
    fun precioMedio(partida: Iterable<Participaciones>, compras: Iterable<Compra>): BigDecimal? {
        var participaciones = BigDecimal.ZERO
        var pagado = BigDecimal.ZERO
        for (p in partida) {
            participaciones += p.participaciones
            pagado += p.participaciones * p.precioMedio
        }
        for (c in compras) {
            val suyas = c.participaciones ?: continue
            participaciones += suyas
            pagado += c.importe.aEuros()
        }
        if (participaciones.signum() <= 0) return null
        return pagado.divide(participaciones, DECIMALES_PRECIO, RoundingMode.HALF_UP)
    }

    /**
     * Lo aportado hasta [fecha], con la misma cuenta que el invertido de la valoración ([Valoracion]): las
     * participaciones de partida a su precio medio (cada una redondeada a céntimos) más el importe de las compras
     * hechas hasta ese día.
     */
    fun aportadoHasta(fecha: LocalDate, partida: Iterable<Participaciones>, compras: Iterable<Compra>): Dinero =
        partida.map { Dinero.deEuros(it.participaciones * it.precioMedio) }.suma() +
            compras.filter { !it.fecha.isAfter(fecha) }.map { it.importe }.suma()
}
