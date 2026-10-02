package es.carteraconjunta.core.inversiones

/** Lector mínimo de CSV (RFC 4180): campos entre comillas, comillas dobladas y saltos de línea dentro de comillas. */
internal object Csv {

    /** Coma o punto y coma: el que más aparezca en la cabecera fuera de comillas (a igualdad, coma). */
    fun detectarSeparador(texto: String): Char {
        var comas = 0
        var puntoYComas = 0
        var entreComillas = false
        for (c in texto) {
            when {
                c == '"' -> entreComillas = !entreComillas
                entreComillas -> Unit
                c == '\n' || c == '\r' -> break
                c == ',' -> comas++
                c == ';' -> puntoYComas++
            }
        }
        return if (puntoYComas > comas) ';' else ','
    }

    /** Filas del texto, sin las líneas vacías. */
    fun filas(texto: String, separador: Char): List<List<String>> {
        val filas = mutableListOf<List<String>>()
        var fila = mutableListOf<String>()
        val campo = StringBuilder()
        var entreComillas = false
        var i = 0

        fun cerrarFila() {
            fila += campo.toString()
            campo.clear()
            if (fila.any { it.isNotBlank() }) filas += fila
            fila = mutableListOf()
        }

        while (i < texto.length) {
            val c = texto[i]
            if (entreComillas) {
                if (c == '"' && i + 1 < texto.length && texto[i + 1] == '"') {
                    campo.append('"')
                    i++
                } else if (c == '"') {
                    entreComillas = false
                } else {
                    campo.append(c)
                }
            } else when (c) {
                '"' -> entreComillas = true
                separador -> {
                    fila += campo.toString()
                    campo.clear()
                }
                '\r' -> if (i + 1 < texto.length && texto[i + 1] == '\n') Unit else cerrarFila()
                '\n' -> cerrarFila()
                else -> campo.append(c)
            }
            i++
        }
        if (campo.isNotEmpty() || fila.isNotEmpty()) cerrarFila()
        return filas
    }
}
