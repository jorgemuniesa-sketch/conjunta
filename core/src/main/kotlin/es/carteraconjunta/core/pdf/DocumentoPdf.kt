package es.carteraconjunta.core.pdf

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Por qué un archivo no se puede leer. Nunca lleva nada de lo que dice. */
class PdfIlegible(val motivo: Motivo) : IllegalArgumentException(motivo.name) {
    enum class Motivo { NO_ES_PDF, CON_CONTRASENA, SIN_TEXTO, DEMASIADO_GRANDE }
}

/**
 * Los objetos de un PDF, buscados uno a uno de principio a fin del archivo. No usa su índice, que es lo primero que falta en
 * uno cortado o retocado; si un objeto está dos veces vale el último, que es como se corrige un PDF sin escribirlo entero.
 */
internal class DocumentoPdf(private val datos: ByteArray) {

    private val objetos = HashMap<Int, Objeto>()
    private val final = HashMap<String, Objeto>()
    private var cifrado: CifradoPdf? = null
    private var descomprimido = 0L

    /** Los objetos que han salido de dentro de un flujo: los corrige el siguiente flujo que los traiga. */
    private val deFlujo = HashSet<Int>()

    class Pagina(val dic: Diccionario, val recursos: Diccionario?, val caja: DoubleArray)

    init {
        if (buscar("%PDF-", 0, minOf(datos.size, 2_048)) < 0) throw PdfIlegible(PdfIlegible.Motivo.NO_ES_PDF)
        recorrer()
        val cifra = resolver(final["Encrypt"]) as? Diccionario
        if (cifra != null) {
            val valores = cifra.valores.mapValues { (_, v) -> if (v is Referencia) resolver(v) ?: Nulo else v }
            val id = ((resolver(final["ID"]) as? Lista)?.elementos?.firstOrNull() as? Cadena)?.bytes ?: ByteArray(0)
            cifrado = CifradoPdf.de(valores, id) ?: throw PdfIlegible(PdfIlegible.Motivo.CON_CONTRASENA)
        }
        objetos.values.filterIsInstance<Flujo>().filter { nombreDe(it.dic, "Type") == "ObjStm" }.sortedBy { it.desde }.forEach(::sacarDelFlujo)
    }

    fun resolver(o: Objeto?): Objeto? {
        var actual = o
        repeat(20) {
            if (actual !is Referencia) return actual.takeIf { it !is Nulo }
            actual = objetos[(actual as Referencia).numero]
        }
        return null
    }

    fun valor(dic: Diccionario?, clave: String): Objeto? = resolver(dic?.valores?.get(clave))

    fun diccionario(dic: Diccionario?, clave: String): Diccionario? = comoDiccionario(valor(dic, clave))

    fun numero(dic: Diccionario?, clave: String): Double? = (valor(dic, clave) as? Numero)?.valor

    fun nombreDe(dic: Diccionario?, clave: String): String? = (valor(dic, clave) as? Nombre)?.valor

    fun comoDiccionario(o: Objeto?): Diccionario? = when (val r = resolver(o)) {
        is Diccionario -> r
        is Flujo -> r.dic
        else -> null
    }

    /** Las páginas en orden. Si el índice de páginas no se entiende, todas las que haya, por número. */
    fun paginas(): List<Pagina> {
        val raiz = comoDiccionario(final["Root"]) ?: objetos.values.firstNotNullOfOrNull { o -> (o as? Diccionario)?.takeIf { nombreDe(it, "Type") == "Catalog" } }
        val paginas = mutableListOf<Pagina>()
        val vistos = HashSet<Diccionario>()
        fun bajar(nodo: Diccionario, recursos: Diccionario?, caja: DoubleArray) {
            if (!vistos.add(nodo) || vistos.size > MAX_NODOS || paginas.size >= MAX_PAGINAS) return
            val suyos = diccionario(nodo, "Resources") ?: recursos
            val suya = cajaDe(nodo) ?: caja
            val hijos = valor(nodo, "Kids") as? Lista
            if (hijos == null) paginas += Pagina(nodo, suyos, suya) else hijos.elementos.forEach { h -> comoDiccionario(h)?.let { bajar(it, suyos, suya) } }
        }
        diccionario(raiz, "Pages")?.let { bajar(it, null, A4) }
        if (paginas.isEmpty()) {
            objetos.toSortedMap().values.forEach { o ->
                val dic = o as? Diccionario ?: return@forEach
                if (nombreDe(dic, "Type") == "Page" && paginas.size < MAX_PAGINAS) paginas += Pagina(dic, diccionario(dic, "Resources"), cajaDe(dic) ?: A4)
            }
        }
        return paginas
    }

    private fun cajaDe(dic: Diccionario): DoubleArray? =
        (valor(dic, "MediaBox") as? Lista)?.elementos?.map { (resolver(it) as? Numero)?.valor ?: return null }?.takeIf { it.size == 4 }?.toDoubleArray()

    /** Los bytes de un flujo, descifrados y descomprimidos. Vacío si usa una compresión que no es de texto (una imagen). */
    fun contenido(f: Flujo): ByteArray {
        val hasta = (valor(f.dic, "Length") as? Numero)?.valor?.toInt()?.let { f.desde + it }?.takeIf { it in f.desde..f.hasta } ?: f.hasta
        var b = datos.copyOfRange(f.desde, hasta)
        val tipo = nombreDe(f.dic, "Type")
        if (tipo != "XRef") cifrado?.let { b = it.descifrar(b, f.numero, f.generacion) }
        val filtros = when (val x = valor(f.dic, "Filter") ?: valor(f.dic, "F")) {
            is Nombre -> listOf(x.valor)
            is Lista -> x.elementos.mapNotNull { (resolver(it) as? Nombre)?.valor }
            else -> emptyList()
        }
        val parametros = when (val x = valor(f.dic, "DecodeParms") ?: valor(f.dic, "DP")) {
            is Lista -> x.elementos.map { comoDiccionario(it) }
            null -> emptyList()
            else -> listOf(comoDiccionario(x))
        }
        filtros.forEachIndexed { i, filtro ->
            b = when (filtro) {
                "FlateDecode", "Fl" -> sinPrediccion(descomprimir(b), parametros.getOrNull(i))
                "ASCIIHexDecode", "AHx" -> (Analizador(byteArrayOf('<'.code.toByte()) + b).siguiente() as? Cadena)?.bytes ?: ByteArray(0)
                "ASCII85Decode", "A85" -> ascii85(b)
                "RunLengthDecode", "RL" -> repeticiones(b)
                "LZWDecode", "LZW" -> sinPrediccion(lzw(b, numero(parametros.getOrNull(i), "EarlyChange")?.toInt() ?: 1), parametros.getOrNull(i))
                "Crypt" -> b
                else -> return ByteArray(0)
            }
        }
        return b
    }

    // --- El archivo de principio a fin ---

    private fun recorrer() {
        var i = 0
        while (i < datos.size - 3) {
            val c = datos[i].toInt()
            if (c == 'o'.code && datos[i + 1].toInt() == 'b'.code && datos[i + 2].toInt() == 'j'.code) {
                val cual = numeroAntesDe(i)
                if (cual != null) {
                    i = maxOf(i + 3, leerObjeto(cual.first, cual.second, i + 3))
                    continue
                }
            } else if (c == 't'.code && empiezaPor("trailer", i)) {
                val a = Analizador(datos, i + 7, conReferencias = true)
                (a.siguiente() as? Diccionario)?.let { alFinal(it) }
            }
            i++
        }
    }

    private fun alFinal(dic: Diccionario) = dic.valores.forEach { (k, v) -> if (k in DEL_FINAL) final[k] = v }

    /** «12 0 obj»: el número y la generación que van delante de [i], o null si no es el principio de un objeto. */
    private fun numeroAntesDe(i: Int): Pair<Int, Int>? {
        var p = i - 1
        fun blancos(): Boolean { val q = p; while (p >= 0 && Analizador.esBlanco(datos[p].toInt() and 0xFF)) p--; return p < q }
        fun cifra(): Int? {
            val q = p
            while (p >= 0 && q - p < 9 && datos[p].toInt().toChar() in '0'..'9') p--
            return if (p == q) null else String(datos, p + 1, q - p, Charsets.ISO_8859_1).toIntOrNull()
        }
        blancos()
        val generacion = cifra() ?: return null
        if (!blancos()) return null
        val numero = cifra() ?: return null
        return numero to generacion
    }

    private fun leerObjeto(numero: Int, generacion: Int, desde: Int): Int {
        val a = Analizador(datos, desde, conReferencias = true)
        val o = a.siguiente() ?: return datos.size
        if (o is Orden) return desde
        val trasElObjeto = a.pos
        a.saltarBlancos()
        if (o !is Diccionario || !empiezaPor("stream", a.pos)) {
            objetos[numero] = o
            return trasElObjeto
        }
        var inicio = a.pos + 6
        if (inicio < datos.size && datos[inicio].toInt() == 13) inicio++
        if (inicio < datos.size && datos[inicio].toInt() == 10) inicio++
        val largo = (o.valores["Length"] as? Numero)?.valor?.toInt()?.takeIf { it >= 0 && inicio + it.toLong() <= datos.size }
        val fin = largo?.let { l -> buscar("endstream", inicio + l, minOf(datos.size, inicio + l + 20)).takeIf { it >= 0 }?.let { inicio + l } }
            ?: buscar("endstream", inicio, datos.size).let { if (it < 0) datos.size else it }
        objetos[numero] = Flujo(o, inicio, fin, numero, generacion)
        if (nombreDe(o, "Type") == "XRef") alFinal(o)
        return fin
    }

    /** Los objetos que van comprimidos dentro de otro. */
    private fun sacarDelFlujo(f: Flujo) {
        val b = contenido(f)
        val cuantos = numero(f.dic, "N")?.toInt() ?: return
        val primero = numero(f.dic, "First")?.toInt() ?: return
        val indice = Analizador(b)
        val sitios = ArrayList<Pair<Int, Int>>()
        repeat(cuantos.coerceIn(0, MAX_NODOS)) {
            val n = (indice.siguiente() as? Numero)?.valor?.toInt() ?: return@repeat
            val donde = (indice.siguiente() as? Numero)?.valor?.toInt() ?: return@repeat
            sitios += n to donde
        }
        sitios.forEach { (n, donde) ->
            if (donde < 0 || primero + donde.toLong() >= b.size) return@forEach
            val o = Analizador(b, primero + donde, conReferencias = true).siguiente() ?: return@forEach
            // Un objeto escrito suelto más adelante en el archivo corrige al de dentro del flujo.
            val suelto = objetos[n]
            if (suelto == null || (suelto !is Flujo && suelto !is Orden && n in deFlujo)) { objetos[n] = o; deFlujo += n }
        }
    }

    private fun empiezaPor(texto: String, i: Int): Boolean =
        i >= 0 && i + texto.length <= datos.size && texto.indices.all { datos[i + it].toInt() == texto[it].code }

    private fun buscar(texto: String, desde: Int, hasta: Int): Int {
        val primero = texto[0].code.toByte()
        for (i in maxOf(0, desde)..hasta - texto.length) if (datos[i] == primero && empiezaPor(texto, i)) return i
        return -1
    }

    // --- Compresiones ---

    private fun contar(n: Int) {
        descomprimido += n
        if (descomprimido > MAX_DESCOMPRIMIDO) throw PdfIlegible(PdfIlegible.Motivo.DEMASIADO_GRANDE)
    }

    private fun descomprimir(b: ByteArray): ByteArray {
        val salida = ByteArrayOutputStream(b.size * 3)
        val trozo = ByteArray(32 * 1024)
        val inflador = Inflater()
        try {
            inflador.setInput(b)
            while (!inflador.finished()) {
                val n = inflador.inflate(trozo)
                if (n == 0 && (inflador.needsInput() || inflador.needsDictionary())) break
                contar(n)
                salida.write(trozo, 0, n)
            }
        } catch (_: DataFormatException) {
            // Lo que haya salido hasta el fallo.
        } finally {
            inflador.end()
        }
        return salida.toByteArray()
    }

    /** Deshace la predicción por filas (la de PNG) con la que se comprimen los índices. */
    private fun sinPrediccion(b: ByteArray, p: Diccionario?): ByteArray {
        val modo = numero(p, "Predictor")?.toInt() ?: 1
        if (modo < 10) return b
        val colores = (numero(p, "Colors")?.toInt() ?: 1).coerceIn(1, 32)
        val bits = (numero(p, "BitsPerComponent")?.toInt() ?: 8).coerceIn(1, 16)
        val columnas = (numero(p, "Columns")?.toInt() ?: 1).coerceIn(1, 100_000)
        val porPunto = maxOf(1, colores * bits / 8)
        val fila = (colores * bits * columnas + 7) / 8
        val salida = ByteArrayOutputStream(b.size)
        var anterior = ByteArray(fila)
        var i = 0
        while (i < b.size) {
            val tipo = b[i++].toInt()
            val actual = ByteArray(fila)
            val n = minOf(fila, b.size - i)
            for (k in 0 until n) {
                val izquierda = if (k >= porPunto) actual[k - porPunto].toInt() and 0xFF else 0
                val arriba = anterior[k].toInt() and 0xFF
                val esquina = if (k >= porPunto) anterior[k - porPunto].toInt() and 0xFF else 0
                val mas = when (tipo) {
                    1 -> izquierda
                    2 -> arriba
                    3 -> (izquierda + arriba) / 2
                    4 -> {
                        val e = izquierda + arriba - esquina
                        val a = Math.abs(e - izquierda)
                        val c = Math.abs(e - arriba)
                        val d = Math.abs(e - esquina)
                        if (a <= c && a <= d) izquierda else if (c <= d) arriba else esquina
                    }
                    else -> 0
                }
                actual[k] = (b[i + k].toInt() + mas).toByte()
            }
            i += n
            salida.write(actual, 0, n)
            anterior = actual
        }
        return salida.toByteArray()
    }

    private fun ascii85(b: ByteArray): ByteArray {
        val salida = ByteArrayOutputStream()
        val grupo = IntArray(5)
        var n = 0
        for (x in b) {
            val c = x.toInt() and 0xFF
            if (c == '~'.code) break
            if (c == 'z'.code && n == 0) { salida.write(ByteArray(4)); continue }
            if (c !in 33..117) continue
            grupo[n++] = c - 33
            if (n == 5) { volcar85(grupo, 4, salida); n = 0 }
        }
        if (n > 1) {
            for (k in n..4) grupo[k] = 84
            volcar85(grupo, n - 1, salida)
        }
        return salida.toByteArray()
    }

    private fun volcar85(g: IntArray, cuantos: Int, salida: ByteArrayOutputStream) {
        val v = g.fold(0L) { s, x -> s * 85 + x }
        for (k in 0 until cuantos) salida.write((v shr (24 - 8 * k)).toInt() and 0xFF)
    }

    private fun repeticiones(b: ByteArray): ByteArray {
        val salida = ByteArrayOutputStream()
        var i = 0
        while (i < b.size) {
            val n = b[i++].toInt() and 0xFF
            if (n == 128) break
            if (n < 128) {
                val cuantos = minOf(n + 1, b.size - i)
                salida.write(b, i, cuantos)
                i += cuantos
            } else if (i < b.size) {
                repeat(257 - n) { salida.write(b[i].toInt()) }
                i++
            }
            contar(1)
        }
        return salida.toByteArray()
    }

    private fun lzw(b: ByteArray, antes: Int): ByteArray {
        val salida = ByteArrayOutputStream()
        val tabla = arrayOfNulls<ByteArray>(4_097)
        for (i in 0..255) tabla[i] = byteArrayOf(i.toByte())
        var siguiente = 258
        var bits = 9
        var previa: ByteArray? = null
        var acumulado = 0
        var hay = 0
        for (x in b) {
            acumulado = (acumulado shl 8) or (x.toInt() and 0xFF)
            hay += 8
            if (hay < bits) continue
            val codigo = (acumulado ushr (hay - bits)) and ((1 shl bits) - 1)
            hay -= bits
            acumulado = acumulado and ((1 shl hay) - 1)
            if (codigo == 257) break
            if (codigo == 256) { siguiente = 258; bits = 9; previa = null; continue }
            val p = previa
            val esta = (if (codigo < siguiente) tabla[codigo] else null) ?: if (p != null) p + p[0] else break
            contar(esta.size)
            salida.write(esta)
            if (p != null && siguiente < 4_096) tabla[siguiente++] = p + esta[0]
            previa = esta
            bits = when {
                siguiente + antes > 2_048 -> 12
                siguiente + antes > 1_024 -> 11
                siguiente + antes > 512 -> 10
                else -> 9
            }
        }
        return salida.toByteArray()
    }

    private companion object {
        val A4 = doubleArrayOf(0.0, 0.0, 595.0, 842.0)
        val DEL_FINAL = setOf("Root", "Encrypt", "ID")
        const val MAX_PAGINAS = 400
        const val MAX_NODOS = 100_000

        /** Un extracto de un año entero no llega a 10 MB descomprimido. Más de esto es un archivo hecho para llenar la memoria. */
        const val MAX_DESCOMPRIMIDO = 120L * 1024 * 1024
    }
}
