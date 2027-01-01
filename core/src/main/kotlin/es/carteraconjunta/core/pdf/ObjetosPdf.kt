package es.carteraconjunta.core.pdf

/*
 * Las piezas de las que está hecho un PDF y cómo se leen de sus bytes. Solo lo que hace falta para sacar el texto: ver
 * [LectorPdf].
 */

internal sealed interface Objeto

internal data object Nulo : Objeto

internal class Logico(val valor: Boolean) : Objeto

internal class Numero(val valor: Double) : Objeto

internal class Nombre(val valor: String) : Objeto

internal class Cadena(val bytes: ByteArray) : Objeto

internal class Lista(val elementos: List<Objeto>) : Objeto

internal class Diccionario(val valores: Map<String, Objeto>) : Objeto

/** Un diccionario con datos detrás, en los bytes del archivo de [desde] a [hasta] tal como están (comprimidos, cifrados). */
internal class Flujo(val dic: Diccionario, val desde: Int, val hasta: Int, val numero: Int, val generacion: Int) : Objeto

internal class Referencia(val numero: Int, val generacion: Int) : Objeto

/** Una palabra suelta: un operador de una página (`Tj`) o de la estructura del archivo (`endobj`). */
internal class Orden(val texto: String) : Objeto

/** Lee objetos uno detrás de otro. Con algo que no entiende sigue adelante: un PDF a medias da lo que se pueda leer. */
internal class Analizador(private val datos: ByteArray, var pos: Int = 0, private val fin: Int = datos.size, private val conReferencias: Boolean = false) {

    /** El siguiente objeto, o null si no quedan. */
    fun siguiente(hondo: Int = 0): Objeto? {
        saltarBlancos()
        if (pos >= fin) return null
        val c = datos[pos].toInt() and 0xFF
        return when {
            c == '/'.code -> Nombre(nombre())
            c == '('.code -> Cadena(cadena())
            c == '<'.code -> if (pos + 1 < fin && datos[pos + 1].toInt() == '<'.code) { pos += 2; diccionario(hondo) } else { pos++; Cadena(hexadecimal()) }
            c == '['.code -> { pos++; lista(hondo) }
            c == ']'.code -> { pos++; Orden("]") }
            c == '>'.code -> { pos += if (pos + 1 < fin && datos[pos + 1].toInt() == '>'.code) 2 else 1; Orden(">>") }
            c == '{'.code || c == '}'.code || c == ')'.code -> { pos++; Orden(c.toChar().toString()) }
            c in DIGITOS || c == '-'.code || c == '+'.code || c == '.'.code -> numeroOReferencia()
            else -> palabra()
        }
    }

    fun saltarBlancos() {
        while (pos < fin) {
            val c = datos[pos].toInt() and 0xFF
            when {
                esBlanco(c) -> pos++
                c == '%'.code -> while (pos < fin && datos[pos].toInt() != 10 && datos[pos].toInt() != 13) pos++
                else -> return
            }
        }
    }

    private fun lista(hondo: Int): Lista {
        val elementos = mutableListOf<Objeto>()
        while (true) {
            val o = siguiente(hondo + 1) ?: break
            if (o is Orden) { if (o.texto == "]" || hondo > HONDO) break else continue }
            elementos += o
            if (elementos.size > MUCHOS) break
        }
        return Lista(elementos)
    }

    private fun diccionario(hondo: Int): Diccionario {
        val valores = LinkedHashMap<String, Objeto>()
        while (true) {
            val clave = siguiente(hondo + 1) ?: break
            if (clave is Orden && (clave.texto == ">>" || hondo > HONDO)) break
            if (clave !is Nombre) continue
            val valor = siguiente(hondo + 1) ?: break
            if (valor is Orden) { if (valor.texto == ">>") break else continue }
            valores[clave.valor] = valor
            if (valores.size > MUCHOS) break
        }
        return Diccionario(valores)
    }

    private fun nombre(): String {
        pos++
        val s = StringBuilder()
        while (pos < fin) {
            val c = datos[pos].toInt() and 0xFF
            if (esBlanco(c) || esDelimitador(c)) break
            if (c == '#'.code && pos + 2 < fin && hex(datos[pos + 1].toInt()) >= 0 && hex(datos[pos + 2].toInt()) >= 0) {
                s.append((hex(datos[pos + 1].toInt()) * 16 + hex(datos[pos + 2].toInt())).toChar())
                pos += 3
            } else {
                s.append(c.toChar())
                pos++
            }
        }
        return s.toString()
    }

    private fun cadena(): ByteArray {
        pos++
        val s = java.io.ByteArrayOutputStream()
        var abiertos = 1
        while (pos < fin) {
            val c = datos[pos++].toInt() and 0xFF
            when (c) {
                '('.code -> { abiertos++; s.write(c) }
                ')'.code -> { if (--abiertos == 0) return s.toByteArray(); s.write(c) }
                '\\'.code -> if (pos < fin) escape(s)
                else -> s.write(c)
            }
        }
        return s.toByteArray()
    }

    private fun escape(s: java.io.ByteArrayOutputStream) {
        val c = datos[pos++].toInt() and 0xFF
        when (c.toChar()) {
            'n' -> s.write(10)
            'r' -> s.write(13)
            't' -> s.write(9)
            'b' -> s.write(8)
            'f' -> s.write(12)
            '\r' -> if (pos < fin && datos[pos].toInt() == 10) pos++
            '\n' -> Unit
            in '0'..'7' -> {
                var v = c - '0'.code
                var n = 1
                while (n < 3 && pos < fin && datos[pos].toInt().toChar() in '0'..'7') { v = v * 8 + (datos[pos++].toInt() - '0'.code); n++ }
                s.write(v and 0xFF)
            }
            else -> s.write(c)
        }
    }

    private fun hexadecimal(): ByteArray {
        val s = java.io.ByteArrayOutputStream()
        var alto = -1
        while (pos < fin) {
            val c = datos[pos++].toInt()
            if (c == '>'.code) break
            val v = hex(c)
            if (v < 0) continue
            if (alto < 0) alto = v else { s.write(alto * 16 + v); alto = -1 }
        }
        if (alto >= 0) s.write(alto * 16)
        return s.toByteArray()
    }

    private fun numeroOReferencia(): Objeto {
        val n = numero()
        if (!conReferencias || n.valor < 0 || n.valor != Math.floor(n.valor)) return n
        // «12 0 R»: dos enteros y una R.
        val antes = pos
        saltarBlancos()
        if (pos < fin && (datos[pos].toInt() and 0xFF) in DIGITOS) {
            val g = numero()
            saltarBlancos()
            if (pos < fin && datos[pos].toInt() == 'R'.code && (pos + 1 >= fin || esBlancoODelimitador(datos[pos + 1].toInt() and 0xFF))) {
                pos++
                return Referencia(n.valor.toInt(), g.valor.toInt())
            }
        }
        pos = antes
        return n
    }

    private fun numero(): Numero {
        val desde = pos
        var negativo = false
        var entero = 0.0
        var escala = 0.0
        while (pos < fin) {
            val c = datos[pos].toInt() and 0xFF
            when {
                c in DIGITOS -> if (escala == 0.0) entero = entero * 10 + (c - 48) else { entero += (c - 48) * escala; escala /= 10 }
                c == '.'.code -> if (escala == 0.0) escala = 0.1 else break
                c == '-'.code -> if (pos == desde) negativo = true else if (pos > desde + 1) break
                c == '+'.code && pos == desde -> Unit
                else -> break
            }
            pos++
        }
        if (pos == desde) pos++
        return Numero(if (negativo) -entero else entero)
    }

    private fun palabra(): Objeto {
        val desde = pos
        while (pos < fin && !esBlancoODelimitador(datos[pos].toInt() and 0xFF)) pos++
        if (pos == desde) pos++
        return when (val t = String(datos, desde, pos - desde, Charsets.ISO_8859_1)) {
            "true" -> Logico(true)
            "false" -> Logico(false)
            "null" -> Nulo
            else -> Orden(t)
        }
    }

    companion object {
        private val DIGITOS = '0'.code..'9'.code
        private const val HONDO = 60
        private const val MUCHOS = 400_000

        fun esBlanco(c: Int) = c == 32 || c == 10 || c == 13 || c == 9 || c == 12 || c == 0
        fun esDelimitador(c: Int) = when (c.toChar()) { '(', ')', '<', '>', '[', ']', '{', '}', '/', '%' -> true; else -> false }
        fun esBlancoODelimitador(c: Int) = esBlanco(c) || esDelimitador(c)
        fun hex(c: Int): Int = when (c.toChar()) {
            in '0'..'9' -> c - '0'.code
            in 'a'..'f' -> c - 'a'.code + 10
            in 'A'..'F' -> c - 'A'.code + 10
            else -> -1
        }
    }
}
