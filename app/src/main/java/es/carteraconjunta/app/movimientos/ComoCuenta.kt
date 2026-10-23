package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/**
 * Cómo cuenta un movimiento en las cifras del mes (*Totales* de docs/PLAN.md), para decirlo en una línea en su detalle:
 * «Cuenta como gasto en Total y Conjunta», «Traspaso: no cuenta como gasto ni ingreso». Sin Android, para probarlo con
 * JUnit; las mismas reglas que `Totales.calcular`.
 */
internal enum class ComoCuenta {
    /** Sale y es gasto (sin categoría, en otros gastos). */
    GASTO,

    /** Entra y es ingreso (sin categoría, en otros ingresos). */
    INGRESO,

    /** Entra y resta de los gastos: una devolución o un Bizum que llega. */
    DEVOLUCION,

    /** Va de una cuenta vuestra a otra: ni gasto ni ingreso. */
    TRASPASO,

    /** Sale a la cartera: no es gasto, cuenta como invertido. */
    INVERSION,

    /** Vuelve de la cartera (una venta): ni ingreso ni resta de lo invertido. */
    INVERSION_VUELVE,

    /** Un importe a cero: no mueve ninguna cifra. */
    NADA;

    companion object {

        fun de(m: Movimiento): ComoCuenta = when {
            m.importe.centimos == 0L -> NADA
            m.categoria == Categoria.TRASPASO -> TRASPASO
            m.categoria == Categoria.INVERSION -> if (m.importe.centimos < 0) INVERSION else INVERSION_VUELVE
            Devoluciones.esDevolucion(m) -> DEVOLUCION
            // Todo Bizum que entra resta de los gastos del mes, nunca es un ingreso (regla de Bizum de docs/PLAN.md).
            m.categoria == Categoria.BIZUM && m.importe.centimos > 0 -> DEVOLUCION
            m.importe.centimos > 0 -> INGRESO
            else -> GASTO
        }

        /** Las vistas en las que cuenta un movimiento de una cuenta de [titular]: la total y la de su titular. */
        fun vistas(titular: Titular): List<Vista> = listOf(
            Vista.TOTAL,
            when (titular) {
                Titular.P1 -> Vista.P1
                Titular.P2 -> Vista.P2
                Titular.CONJUNTA -> Vista.CONJUNTA
            },
        )
    }
}
