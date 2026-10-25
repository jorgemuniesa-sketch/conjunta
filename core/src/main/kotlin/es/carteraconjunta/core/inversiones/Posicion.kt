package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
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
     * entra. Con un cuadre, las participaciones son las de verdad y lo pagado no cambia, salvo que el cuadre traiga el
     * precio medio de Trade Republic ([Tenencia]). Vender no lo cambia: sale el coste medio de lo vendido. null si no hay
     * participaciones.
     */
    fun precioMedio(partida: Iterable<Participaciones>, compras: Iterable<Compra>, cuadres: Iterable<Cuadre> = emptyList()): BigDecimal? {
        var participaciones = BigDecimal.ZERO
        var pagado = BigDecimal.ZERO
        for (tenencia in Tenencia.todas(partida, compras, cuadres)) {
            val estado = tenencia.estado(LocalDate.MAX)
            participaciones += estado.participaciones
            pagado += estado.pagado
        }
        if (participaciones.signum() <= 0) return null
        return pagado.divide(participaciones, DECIMALES_PRECIO, RoundingMode.HALF_UP)
    }

    /**
     * Lo aportado hasta [fecha], con la misma cuenta que el invertido de la valoración ([Valoracion]): las
     * participaciones de partida a su precio medio (cada una redondeada a céntimos) más el importe de las compras
     * hechas hasta ese día, tengan ETF o no, menos el coste medio de lo vendido ([Tenencia]).
     */
    fun aportadoHasta(
        fecha: LocalDate,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        cuadres: Iterable<Cuadre> = emptyList(),
    ): Dinero =
        Tenencia.todas(partida, compras, cuadres).map { it.estado(fecha).invertido }.suma() +
            compras.filter { it.isin == null && !it.fecha.isAfter(fecha) }.map { it.importe }.suma()
}
