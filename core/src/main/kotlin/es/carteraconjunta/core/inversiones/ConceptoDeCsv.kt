package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.banco.NormalizarMovimientos
import es.carteraconjunta.core.categorias.CategoriasPorMcc
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.notificaciones.ConceptoDeNotificacion
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.NotificacionLeida
import es.carteraconjunta.core.notificaciones.TipoNotificacion

/**
 * Lo que una fila del CSV de Trade Republic pone en su movimiento (ver *CSV de Trade Republic* en docs/PLAN.md).
 *
 * El concepto se escribe igual que el de una notificación ([ConceptoDeNotificacion]): «Pago con tarjeta · MERCADONA»,
 * «Transferencia enviada · Marta», «Plan de inversión · IE00B4L5Y983 …». Así las categorías, las compras de ETF y las
 * listas lo tratan igual venga de donde venga. El CSV lo trae en inglés («Outgoing transfer for Marta (ES91…)»), con el
 * IBAN de la otra persona metido en la frase: la frase no se copia y el IBAN va aparte ([cuentaOtraParte]), que es lo que
 * dice si la transferencia es un traspaso entre vuestras cuentas.
 *
 * De una fila de un tipo que no se conoce se deja su texto tal cual.
 */
object ConceptoDeCsv {

    fun de(op: OperacionCsv): String {
        val tipo = tipoDe(op)
        val nombre = when (tipo) {
            TipoNotificacion.INGRESO, TipoNotificacion.ENVIO -> quien(op)
            TipoNotificacion.PAGO, TipoNotificacion.DEVOLUCION, TipoNotificacion.RETIRADA -> limpio(op.contraparte ?: op.nombre ?: op.descripcion)
            TipoNotificacion.INTERESES -> null
            else -> limpio(op.nombre)
        }
        val transferencia = tipo == TipoNotificacion.INGRESO || tipo == TipoNotificacion.ENVIO
        if (transferencia && esBizum(op)) {
            return listOfNotNull(if (tipo == TipoNotificacion.INGRESO) "Bizum recibido" else "Bizum enviado", nombre, referencia(op))
                .joinToString(SEPARADOR).take(ConceptoDeNotificacion.MAX)
        }
        // Una transferencia de la que solo se dice la cuenta («Incoming transfer from ES91…») es una transferencia, sin más.
        val soloCuenta = transferencia && nombre == null && op.descripcion?.let(::enLaFrase)?.second != null
        if (tipo == null || (transferencia && nombre == null && !soloCuenta)) return textoSuelto(op)
        val deValores = op.isin != null && op.participaciones != null
        val concepto = ConceptoDeNotificacion.de(
            NotificacionLeida(
                fuente = FuenteNotificacion.TRADE_REPUBLIC,
                tipo = tipo,
                importe = op.efectivo,
                moneda = "EUR",
                comercio = nombre,
                isin = op.isin,
                participaciones = op.participaciones?.abs().takeIf { deValores },
                precio = op.precio?.takeIf { deValores },
            ),
        )
        // Lo que se escribió en la transferencia («Alquiler de enero») dice de qué es mejor que el nombre.
        val nota = if (transferencia) referencia(op) else null
        return listOfNotNull(concepto, nota).joinToString(SEPARADOR).take(ConceptoDeNotificacion.MAX)
    }

    /** Quien manda o recibe el dinero de una transferencia: es la contraparte de su movimiento. null en lo demás. */
    fun contraparte(op: OperacionCsv): String? = when (tipoDe(op)) {
        TipoNotificacion.INGRESO, TipoNotificacion.ENVIO -> quien(op)
        else -> null
    }

    /** El IBAN de la otra cuenta, en grupos de cuatro como lo guarda la app: el de su columna o el que va en la frase. */
    fun cuentaOtraParte(op: OperacionCsv): String? =
        op.cuentaContraparte?.let(NormalizarMovimientos::iban)
            ?: op.descripcion?.let { enLaFrase(it)?.second }?.let(NormalizarMovimientos::iban)

    /** Qué operación es la fila, como lo diría su notificación; null si no se conoce. */
    internal fun tipoDe(op: OperacionCsv): TipoNotificacion? {
        val tipo = op.tipo
        val entra = op.efectivo > Dinero.CERO
        val texto = Texto.normalizar(op.descripcion.orEmpty())
        return when {
            op.isin != null && op.esVenta -> TipoNotificacion.VENTA.takeIf { entra }
            op.isin != null && op.esCompra -> when {
                entra -> null
                "SAVEBACK" in tipo || "saveback" in texto -> TipoNotificacion.SAVEBACK
                "ROUND" in tipo || "round up" in texto || "round-up" in texto || "redondeo" in texto -> TipoNotificacion.REDONDEO
                TIPOS_PLAN.any { it in tipo } || TEXTOS_PLAN.any { it in texto } -> TipoNotificacion.PLAN
                else -> TipoNotificacion.COMPRA
            }
            "DIVIDEND" in tipo || "DISTRIBUTION" in tipo -> TipoNotificacion.DIVIDENDO.takeIf { entra }
            "INTEREST" in tipo -> TipoNotificacion.INTERESES.takeIf { entra }
            "SAVEBACK" in tipo -> TipoNotificacion.SAVEBACK
            // Lo que cobra Trade Republic por algo («CARD_ORDERING_FEE») no es un pago en un comercio.
            "FEE" in tipo -> null
            "ATM" in tipo.split('_') || "WITHDRAWAL" in tipo -> TipoNotificacion.RETIRADA.takeIf { !entra }
            "CARD" in tipo.split('_') -> when {
                entra -> TipoNotificacion.DEVOLUCION
                CategoriasPorMcc.categoria(op.mcc) == Categoria.EFECTIVO -> TipoNotificacion.RETIRADA
                else -> TipoNotificacion.PAGO
            }
            "TRANSFER" in tipo || "BIZUM" in tipo || tipo.startsWith("CUSTOMER_IN") || tipo.startsWith("CUSTOMER_OUT") ->
                if (entra) TipoNotificacion.INGRESO else TipoNotificacion.ENVIO
            else -> null
        }
    }

    /** La persona o empresa de una transferencia: la de su columna o la de la frase, nunca un número de cuenta. */
    private fun quien(op: OperacionCsv): String? =
        limpio(op.contraparte) ?: limpio(op.nombre) ?: op.descripcion?.let { enLaFrase(it)?.first }

    /** El nombre y la cuenta que dice la frase de una transferencia; la cuenta puede ir detrás entre paréntesis o delante. */
    private fun enLaFrase(descripcion: String): Pair<String?, String?>? {
        val (nombre, detras) = TRANSFERENCIA.find(descripcion)?.destructured ?: return null
        val delante = nombre.substringBefore(' ').takeIf { NormalizarMovimientos.iban(it) != null }
        return limpio(if (delante != null) nombre.removePrefix(delante) else nombre) to (detras.ifEmpty { null } ?: delante)
    }

    /** Lo escrito en la transferencia, si no repite lo que ya se dice. */
    private fun referencia(op: OperacionCsv): String? =
        limpio(op.referencia)?.takeIf { r -> !r.equals(quien(op), ignoreCase = true) && !r.equals(op.descripcion, ignoreCase = true) }

    private fun esBizum(op: OperacionCsv): Boolean =
        "BIZUM" in op.tipo || listOfNotNull(op.descripcion, op.referencia, op.contraparte).any { "bizum" in it.lowercase() }

    private fun textoSuelto(op: OperacionCsv): String =
        (limpio(op.descripcion) ?: limpio(op.contraparte) ?: limpio(op.nombre) ?: limpio(op.referencia) ?: op.tipo).take(ConceptoDeNotificacion.MAX)

    /** El texto sin espacios de más; null si no queda nada o es un número de cuenta. */
    private fun limpio(texto: String?): String? =
        texto?.replace(ESPACIOS, " ")?.trim()?.takeIf { it.isNotEmpty() && NormalizarMovimientos.iban(it) == null }

    private const val SEPARADOR = " · "
    private val ESPACIOS = Regex("\\s+")
    private val TIPOS_PLAN = listOf("SAVINGS", "SAVING_PLAN", "SPARPLAN")
    private val TEXTOS_PLAN = listOf("savings plan", "sparplan", "plan de inversion", "plan de ahorro")

    /** «Outgoing transfer for Marta Inventada (ES91…)», «Incoming transfer from …», «Bizum to …»: el nombre y, si viene, el IBAN. */
    private val TRANSFERENCIA = Regex("(?i)\\b(?:transfer|bizum)\\s+(?:for|to|from|a|de|para)\\s+(.+?)\\s*(?:\\(([A-Z]{2}[0-9]{2}[A-Z0-9 ]{8,40})\\))?\\s*$")
}
