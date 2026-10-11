package es.carteraconjunta.core.notificaciones

/**
 * El concepto que se escribe en un movimiento sin texto a partir de su notificación. Va en español, con el tipo de
 * operación delante y « · » entre las partes, como lo que dice el banco de un movimiento sin concepto («Pago con tarjeta
 * · Gasolineras»), y lleva las palabras que las categorías y las compras de ETF ya entienden:
 *
 * - «Pago con tarjeta · MERCADONA»: la palabra clave del comercio pone la categoría y, si no hay ninguna, es un pago con
 *   tarjeta (regla 5 bis, compras).
 * - «Devolución · ZARA»: resta del gasto de ese comercio (regla 3 bis).
 * - «Plan de inversión · IE00B4L5Y983 iShares Core MSCI World, 0,270833 participaciones a 92,31 €» y «Compra de valores ·
 *   …»: inversión (regla 3) y, por el ISIN o el nombre, a su ETF con sus participaciones (`ConceptoInversion`).
 * - «Retirada de efectivo», «Intereses», «Dividendo · …», «Transferencia recibida · …», «Transferencia enviada · …».
 *
 * Siempre igual para la misma notificación, en los dos móviles.
 */
object ConceptoDeNotificacion {

    fun de(n: NotificacionLeida): String {
        val tipo = when (n.tipo) {
            TipoNotificacion.PAGO -> "Pago con tarjeta"
            TipoNotificacion.DEVOLUCION -> if (n.comercio == null) "Devolución de un pago con tarjeta" else "Devolución"
            TipoNotificacion.RETIRADA -> "Retirada de efectivo"
            TipoNotificacion.INGRESO -> "Transferencia recibida"
            TipoNotificacion.ENVIO -> "Transferencia enviada"
            TipoNotificacion.PLAN -> "Plan de inversión"
            TipoNotificacion.COMPRA -> "Compra de valores"
            TipoNotificacion.VENTA -> "Venta de valores"
            TipoNotificacion.REDONDEO -> "Redondeo del plan de inversión"
            TipoNotificacion.INTERESES -> "Intereses de Trade Republic"
            TipoNotificacion.DIVIDENDO -> "Dividendo"
            TipoNotificacion.SAVEBACK -> "Saveback"
        }
        val valor = listOfNotNull(n.isin, n.comercio).joinToString(" ").takeIf { it.isNotBlank() }
        val cifras = if (n.participaciones != null && n.precio != null) {
            ", ${LectorNotificaciones.cifraATexto(n.participaciones)} participaciones a ${LectorNotificaciones.cifraATexto(n.precio)} €"
        } else {
            ""
        }
        return listOfNotNull(tipo, valor?.plus(cifras)).joinToString(" · ").take(MAX)
    }

    /** Lo más largo que se escribe en la descripción de un movimiento. */
    const val MAX = 140
}
