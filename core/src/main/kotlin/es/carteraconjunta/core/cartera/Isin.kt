package es.carteraconjunta.core.cartera

/** Código ISIN (ISO 6166): 2 letras de país, 9 caracteres alfanuméricos y un dígito de control. */
object Isin {

    private val FORMATO = Regex("[A-Z]{2}[A-Z0-9]{9}[0-9]")

    /** Mayúsculas y sin espacios, como se guarda. */
    fun normalizar(texto: String): String = texto.filterNot { it.isWhitespace() }.uppercase()

    fun esValido(texto: String): Boolean {
        val isin = normalizar(texto)
        if (!FORMATO.matches(isin)) return false
        // Las letras pasan a números (A=10 … Z=35) y se aplica Luhn a la cadena de dígitos resultante.
        val digitos = isin.dropLast(1).map { c -> if (c.isDigit()) c.toString() else (c - 'A' + 10).toString() }.joinToString("")
        return digitoControl(digitos) == isin.last().digitToInt()
    }

    private fun digitoControl(digitos: String): Int {
        var suma = 0
        // Desde la derecha, se duplica el primero y luego uno sí y otro no.
        digitos.reversed().forEachIndexed { i, c ->
            var d = c.digitToInt()
            if (i % 2 == 0) {
                d *= 2
                if (d > 9) d -= 9
            }
            suma += d
        }
        return (10 - suma % 10) % 10
    }
}
