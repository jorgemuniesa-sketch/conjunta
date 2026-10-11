package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Movimiento

/**
 * Lo que se enseña de un movimiento como su concepto, con todo lo que da el banco antes de decir «Sin concepto»: la
 * descripción; si no hay, la contraparte (si es un número de cuenta, con la operación delante: «Transferencia enviada ·
 * ES91 2100 0418 4502 0005 1332»); si tampoco, lo que dice el banco de la operación y del comercio («Pago con tarjeta ·
 * Gasolineras», ver [SegunElBanco.concepto]). null solo si el banco no da nada (Trade Republic, normalmente): entonces cada
 * pantalla dice «Sin concepto».
 */
object Concepto {

    fun de(m: Movimiento): String? =
        m.descripcion.trim().ifEmpty { contraparte(m) }.ifEmpty { SegunElBanco.concepto(m).orEmpty() }.takeIf { it.isNotEmpty() }

    /** La contraparte para enseñarla sola: un número de cuenta, con la operación delante si el banco la dice. */
    fun contraparte(m: Movimiento): String {
        val contraparte = m.contraparte?.trim().orEmpty()
        if (contraparte.isEmpty() || !NombreComercio.pareceCuenta(contraparte)) return contraparte
        return listOfNotNull(SegunElBanco.nombreOperacion(m), contraparte).joinToString(" · ")
    }
}
