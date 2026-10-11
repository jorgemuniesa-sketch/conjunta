package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Los importes con moneda de un texto: «12,50 €», «-12,50 €», «12,50 EUR», «€12.50», «EUR 1.234,56», «$3.20», «−4,00 €».
 * Un número sin moneda no es un importe (las participaciones, los porcentajes, las horas y los números de tarjeta).
 *
 * Con punto y coma, el último es el decimal; con uno solo, es decimal si lleva una o dos cifras detrás («12,5», «12.50»)
 * y de miles si lleva tres («1.234 €»). Un signo pegado al número o a la moneda («-12,50 €», «-€12.50», «€-12.50») dice
 * si sale o entra; un guion con espacios alrededor es un separador, no un signo.
 */
object ImportesEnTexto {

    /** Un importe del texto, sin signo, con el signo aparte (-1, 1 o 0 si no lo lleva) y dónde está. */
    data class Importe(val importe: Dinero, val moneda: String, val signo: Int, val rango: IntRange)

    private val SIMBOLOS = mapOf("€" to "EUR", "US$" to "USD", "$" to "USD", "£" to "GBP", "¥" to "JPY")

    /** Las monedas que se reconocen por su código. Solo estas: «ETF» o «USA» no son monedas. */
    private val CODIGOS = setOf(
        "EUR", "USD", "GBP", "CHF", "JPY", "SEK", "NOK", "DKK", "PLN", "CZK", "HUF", "RON", "BGN", "TRY", "CAD", "AUD",
        "NZD", "MXN", "BRL", "ARS", "CLP", "COP", "MAD", "ISK", "HKD", "SGD", "CNY", "INR", "THB", "AED", "ZAR", "ILS",
    )

    private val MONEDA = "(US\\$|€|\\$|£|¥|[Ee]uros?|EUROS?|" + CODIGOS.joinToString("|") + ")(?![A-Za-z])"

    // Con miles (1.234,56 · 1,234.56 · 1'234.56) o sin ellos (12,50 · 12.5 · 12).
    private const val NUMERO = "(\\d{1,3}(?:[.,']\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)(?![\\d])"

    private const val SIGNO = "(?<![\\w\\d])([-+])?"

    private val DELANTE = Regex("$SIGNO$MONEDA\\s?([-+])?$NUMERO")
    private val DETRAS = Regex("$SIGNO(?<![\\d.,])$NUMERO\\s?$MONEDA")

    /** Los importes de [texto], en el orden en que salen. */
    fun leer(texto: String): List<Importe> {
        val limpio = limpiar(texto)
        val encontrados = mutableListOf<Importe>()
        DELANTE.findAll(limpio).forEach { m ->
            val moneda = moneda(m.groupValues[2]) ?: return@forEach
            val cifra = numero(m.groupValues[4]) ?: return@forEach
            val signo = signo(m.groupValues[1].ifEmpty { m.groupValues[3] })
            encontrados += Importe(cifra, moneda, signo, m.range)
        }
        DETRAS.findAll(limpio).forEach { m ->
            val moneda = moneda(m.groupValues[3]) ?: return@forEach
            val cifra = numero(m.groupValues[2]) ?: return@forEach
            // Si ya está como «moneda delante» (por ejemplo «€ 12,50 EUR»), no cuenta dos veces.
            if (encontrados.any { it.rango.first <= m.range.last && m.range.first <= it.rango.last }) return@forEach
            encontrados += Importe(cifra, moneda, signo(m.groupValues[1]), m.range)
        }
        return encontrados.sortedBy { it.rango.first }
    }

    /** El texto con los espacios raros como espacios y los signos menos tipográficos como guiones. */
    fun limpiar(texto: String): String =
        texto.replace(' ', ' ').replace(' ', ' ').replace(' ', ' ')
            .replace('−', '-').replace('–', '-').replace('‒', '-')

    /**
     * Un número escrito con decimales de coma o de punto a céntimos. null si no se entiende. Admite también más
     * decimales (los de un precio o unas participaciones) con [cifra].
     */
    internal fun numero(texto: String): Dinero? {
        val valor = cifra(texto) ?: return null
        return Dinero(valor.setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact())
    }

    /** Un número escrito con coma o punto decimal y puntos, comas o apóstrofos de miles. */
    fun cifra(texto: String): BigDecimal? {
        val t = texto.replace("'", "").trim()
        val puntos = t.count { it == '.' }
        val comas = t.count { it == ',' }
        val normal = when {
            puntos > 0 && comas > 0 -> {
                val decimal = if (t.lastIndexOf('.') > t.lastIndexOf(',')) '.' else ','
                t.replace(if (decimal == '.') "," else ".", "").replace(decimal, '.')
            }
            puntos > 1 -> t.replace(".", "")
            comas > 1 -> t.replace(",", "")
            puntos == 1 -> if (t.length - t.indexOf('.') - 1 == 3) t.replace(".", "") else t
            comas == 1 -> if (t.length - t.indexOf(',') - 1 == 3) t.replace(",", "") else t.replace(',', '.')
            else -> t
        }
        return normal.toBigDecimalOrNull()
    }

    private fun moneda(texto: String): String? {
        val mayusculas = texto.uppercase()
        if (mayusculas.startsWith("EURO")) return "EUR"
        return SIMBOLOS[texto] ?: mayusculas.takeIf { it in CODIGOS }
    }

    private fun signo(texto: String): Int = when (texto) {
        "-" -> -1
        "+" -> 1
        else -> 0
    }
}
