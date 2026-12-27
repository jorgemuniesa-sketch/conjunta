package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.cartera.FormularioPlan
import es.carteraconjunta.core.modelo.Plan
import java.math.BigDecimal

/*
 * Cómo se escriben en la pestaña Cartera los precios, el TER y los planes. Funciones puras, sin Android.
 */

/** Un precio en euros con dos decimales como poco y los que tenga de más: `110,50 €`, `112,4567 €`, `1.204,00 €`. */
internal fun precioEnEuros(valor: BigDecimal): String = conDecimales(valor, 2) + "\u00A0€"

/**
 * Un precio de un ETF como se ve en la pestaña Cartera, en la pantalla de un ETF y en Inicio: al céntimo (`112,46 €`).
 * Todos sus decimales solo en el detalle de la compra (el del movimiento) y al cuadrar.
 */
internal fun precioRedondo(valor: BigDecimal): String = precioEnEuros(valor.setScale(2, java.math.RoundingMode.HALF_UP))

/**
 * Unas participaciones como se ven en la pestaña Cartera, en la pantalla de un ETF y en Inicio: con tres decimales como
 * mucho (`4,596`, `142,5`), que se leen de un vistazo. Las exactas, con todos sus decimales, van solo en el detalle de la
 * compra (el del movimiento) y al cuadrar.
 */
internal fun participacionesEnLista(valor: BigDecimal): String = conDecimales(valor.setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros(), 0)

/** Lo que llevan en el nombre todos los ETF que se venden en Europa y no distingue a ninguno. */
private val DE_TODOS = Regex("""\s+UCITS(\s+ETF)?(?=\s|$)""", RegexOption.IGNORE_CASE)

/**
 * El nombre de un ETF sin el «UCITS ETF» de todos, para que en una fila o un título quepa lo que sí lo distingue (la clase,
 * la divisa), que va al final: `iShares Core MSCI Emerging Markets IMI USD (Acc)`. El entero va en su pantalla, con el ISIN.
 */
internal fun nombreCorto(nombre: String): String = nombre.replace(DE_TODOS, "").trim()

/** Un tanto por ciento con dos decimales como poco: `0,20 %`, `0,07 %`, `0,125 %`. */
internal fun porcentajeCorto(valor: BigDecimal): String = conDecimales(valor, 2) + "\u00A0%"

/** A la española, con [minimo] decimales como poco y sin ceros de sobra más allá. */
private fun conDecimales(valor: BigDecimal, minimo: Int): String {
    val limpio = valor.stripTrailingZeros()
    val plano = limpio.setScale(maxOf(minimo, limpio.scale())).toPlainString()
    val negativo = plano.startsWith("-")
    val entera = plano.removePrefix("-").substringBefore('.')
    val decimal = plano.substringAfter('.', "")
    val miles = entera.reversed().chunked(3).joinToString(".").reversed()
    return (if (negativo) "-" else "") + miles + if (decimal.isEmpty()) "" else ",$decimal"
}

/** `50,00 € los lunes desde el 27/07/2026`, con su fin si lo tiene. */
internal fun cuandoPlan(plan: Plan): String = buildString {
    append(plan.importe.formatear()).append(" ").append(FormularioPlan.cuando(plan.diaSemana))
    append(" desde el ").append(Fechas.corta(plan.inicio))
    plan.fin?.let { append(" hasta el ").append(Fechas.corta(it)) }
}
