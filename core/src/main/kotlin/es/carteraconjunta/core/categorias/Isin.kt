package es.carteraconjunta.core.categorias

/**
 * Un ISIN dentro del texto de un movimiento («Buy trade IE00B4L5Y983 iShares Core MSCI World»): una salida que lo lleva
 * es la compra de un valor (regla 3 de *Categorías*). Se reconoce por su forma (país, nueve letras o cifras y un dígito
 * de control), su dígito de control (ISO 6166) y un país de los que emiten fondos y acciones, para no confundirlo con una
 * referencia del banco.
 */
object Isin {

    private val CANDIDATO = Regex("(?<![a-z0-9])([a-z]{2}[a-z0-9]{9}[0-9])(?![a-z0-9])", RegexOption.IGNORE_CASE)

    /** Países de los ISIN que se compran desde España: Irlanda y Luxemburgo (casi todos los ETF), y los de las bolsas. */
    private val PAISES = setOf(
        "IE", "LU", "US", "DE", "FR", "NL", "ES", "GB", "IT", "BE", "AT", "CH", "SE", "DK", "FI", "NO", "PT", "JP", "CA",
        "AU", "XS", "KY", "JE", "GG", "BM",
    )

    /** Si [texto] lleva algún ISIN válido. */
    fun aparece(texto: String): Boolean = CANDIDATO.findAll(texto).any { valido(it.groupValues[1]) }

    /** Si [codigo] es un ISIN: forma, país y dígito de control. */
    fun valido(codigo: String): Boolean {
        val isin = codigo.uppercase()
        if (isin.length != 12 || isin.take(2) !in PAISES || !isin.last().isDigit()) return false
        // Cada letra pasa a su número (A = 10 … Z = 35) y al resultado se le aplica el algoritmo de Luhn.
        val cifras = buildString {
            for (c in isin) {
                when {
                    c.isDigit() -> append(c)
                    c in 'A'..'Z' -> append(c - 'A' + 10)
                    else -> return false
                }
            }
        }
        var suma = 0
        var doble = false
        for (i in cifras.indices.reversed()) {
            var d = cifras[i] - '0'
            if (doble) {
                d *= 2
                if (d > 9) d -= 9
            }
            suma += d
            doble = !doble
        }
        return suma % 10 == 0
    }
}
