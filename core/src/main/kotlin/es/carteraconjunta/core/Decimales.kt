package es.carteraconjunta.core

import java.math.BigDecimal

/** Números escritos a la española (`1.234,56`) o con punto decimal (`1234.56`), sin `Double`. */
object Decimales {

    /**
     * Devuelve null si el texto no es un número.
     * Con coma, la coma es el decimal y los puntos son de miles. Sin coma, un único punto es decimal
     * salvo que lleve exactamente tres cifras detrás y haya más de un grupo (`1.234.567`). Los espacios, también los que
     * no se parten de un importe copiado de la app (`12,50 €`), y el `€` o el `%` se ignoran.
     */
    fun parsear(texto: String): BigDecimal? {
        val t = sinEspacios(texto).replace("€", "").replace("%", "")
        if (t.isEmpty()) return null
        val normal = when {
            ',' in t -> {
                if (t.count { it == ',' } > 1) return null
                val (entera, decimal) = t.split(',')
                if (!milesValidos(entera)) return null
                entera.replace(".", "") + "." + decimal
            }
            t.count { it == '.' } > 1 -> if (milesValidos(t)) t.replace(".", "") else return null
            else -> t
        }
        if (!Regex("-?\\d+(\\.\\d+)?").matches(normal)) return null
        return BigDecimal(normal)
    }

    /** [texto] sin ningún espacio: los normales, los que no se parten (U+00A0, U+202F) y los de otro ancho. */
    fun sinEspacios(texto: String): String = texto.filterNot { it.isWhitespace() }

    private fun milesValidos(entera: String): Boolean {
        if ('.' !in entera) return true
        val grupos = entera.removePrefix("-").split('.')
        return grupos.first().length in 1..3 && grupos.drop(1).all { it.length == 3 }
    }

    /** `1234.5` → `1.234,5`; mantiene los decimales que tenga el número. */
    fun formatear(valor: BigDecimal): String {
        val texto = valor.stripTrailingZeros().let { if (it.scale() < 0) it.setScale(0) else it }.toPlainString()
        val negativo = texto.startsWith("-")
        val sinSigno = texto.removePrefix("-")
        val entera = sinSigno.substringBefore('.')
        val decimal = sinSigno.substringAfter('.', "")
        val miles = entera.reversed().chunked(3).joinToString(".").reversed()
        return (if (negativo) "-" else "") + miles + if (decimal.isEmpty()) "" else ",$decimal"
    }
}
