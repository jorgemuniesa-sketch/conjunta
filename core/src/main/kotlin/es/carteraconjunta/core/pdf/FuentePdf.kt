package es.carteraconjunta.core.pdf

/** Una letra (o varias juntas, «fi») y lo que avanza, en tamaño 1. [espacio] es el código 32, que es al que se le suma `Tw`. */
internal class Glifo(val texto: String, val ancho: Double, val espacio: Boolean)

/**
 * Una fuente de un PDF: qué letra es cada código y cuánto ocupa. Lo que dice qué letra es, por orden: la tabla `ToUnicode`,
 * que llevan todos los PDF de los que se puede copiar el texto; los nombres de las letras cambiadas (`Differences`), y la
 * codificación de Windows. Un código que no dice qué letra es cuenta su ancho y no escribe nada.
 */
internal class FuentePdf(private val doc: DocumentoPdf, dic: Diccionario) {

    private val compuesta = doc.nombreDe(dic, "Subtype") == "Type0"
    private val letras = HashMap<Int, String>()
    private val rangos = ArrayList<IntArray>()
    private val anchos = HashMap<Int, Double>()
    private var anchoNormal: Double
    private val nombres: Map<Int, String>

    init {
        (doc.valor(dic, "ToUnicode") as? Flujo)?.let { leerTabla(doc.contenido(it)) }
        if (compuesta) {
            val descendiente = (doc.valor(dic, "DescendantFonts") as? Lista)?.elementos?.firstOrNull()?.let(doc::comoDiccionario)
            anchoNormal = (doc.numero(descendiente, "DW") ?: 1000.0) / 1000
            (doc.valor(descendiente, "W") as? Lista)?.let(::leerAnchos)
            nombres = emptyMap()
        } else {
            val escala = if (doc.nombreDe(dic, "Subtype") == "Type3") {
                ((doc.valor(dic, "FontMatrix") as? Lista)?.elementos?.firstOrNull() as? Numero)?.valor ?: 0.001
            } else {
                0.001
            }
            val primero = doc.numero(dic, "FirstChar")?.toInt() ?: 0
            (doc.valor(dic, "Widths") as? Lista)?.elementos?.forEachIndexed { i, w -> (doc.resolver(w) as? Numero)?.let { anchos[primero + i] = it.valor * escala } }
            anchoNormal = doc.numero(doc.diccionario(dic, "FontDescriptor"), "MissingWidth")?.times(0.001)?.takeIf { it > 0 } ?: if (anchos.isEmpty()) ANCHO_TIPICO else 0.0
            nombres = leerDiferencias(doc.diccionario(dic, "Encoding"))
        }
    }

    fun glifos(bytes: ByteArray): List<Glifo> {
        val salida = ArrayList<Glifo>(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val largo = largoDe(bytes, i)
            var codigo = 0
            for (k in 0 until largo) codigo = (codigo shl 8) or (bytes[i + k].toInt() and 0xFF)
            i += largo
            val texto = letras[codigo] ?: if (compuesta) "" else nombres[codigo] ?: DE_WINDOWS[codigo and 0xFF].toString()
            salida += Glifo(texto, anchos[codigo] ?: anchoNormal, largo == 1 && codigo == 32)
        }
        return salida
    }

    /** Cuántos bytes ocupa el código que empieza en [i]: dos en una fuente compuesta, salvo que su tabla diga otra cosa. */
    private fun largoDe(b: ByteArray, i: Int): Int {
        if (!compuesta) return 1
        val quedan = b.size - i
        if (rangos.isNotEmpty()) {
            var codigo = 0
            for (n in 1..minOf(4, quedan)) {
                codigo = (codigo shl 8) or (b[i + n - 1].toInt() and 0xFF)
                if (rangos.any { it[0] == n && codigo in it[1]..it[2] }) return n
            }
        }
        return minOf(2, quedan)
    }

    /** `ToUnicode`: qué letra es cada código, suelto (`bfchar`) o por tramos (`bfrange`). */
    private fun leerTabla(b: ByteArray) {
        val a = Analizador(b)
        val pila = ArrayList<Objeto>()
        while (true) {
            val o = a.siguiente() ?: break
            if (o !is Orden) {
                pila += o
                if (pila.size > MAX_PILA) pila.clear()
                continue
            }
            when (o.texto) {
                "endcodespacerange" -> pila.filterIsInstance<Cadena>().chunked(2).forEach { par ->
                    if (par.size == 2) rangos += intArrayOf(par[0].bytes.size, codigo(par[0].bytes), codigo(par[1].bytes))
                }
                "endbfchar" -> pila.filterIsInstance<Cadena>().chunked(2).forEach { par -> if (par.size == 2) letras[codigo(par[0].bytes)] = unicode(par[1].bytes) }
                "endbfrange" -> tramos(pila)
            }
            pila.clear()
        }
    }

    private fun tramos(pila: List<Objeto>) {
        var i = 0
        while (i + 2 < pila.size) {
            val desde = (pila[i] as? Cadena)?.let { codigo(it.bytes) }
            val hasta = (pila[i + 1] as? Cadena)?.let { codigo(it.bytes) }
            val destino = pila[i + 2]
            i += 3
            if (desde == null || hasta == null || hasta - desde !in 0..0xFFFF) continue
            when (destino) {
                is Lista -> destino.elementos.forEachIndexed { k, d -> if (d is Cadena && desde + k <= hasta) letras[desde + k] = unicode(d.bytes) }
                is Cadena -> {
                    val base = unicode(destino.bytes)
                    if (base.isEmpty()) continue
                    for (c in desde..hasta) letras[c] = base.dropLast(1) + (base.last() + (c - desde))
                }
                else -> Unit
            }
        }
    }

    private fun leerAnchos(w: Lista) {
        val e = w.elementos.map(doc::resolver)
        var i = 0
        while (i + 1 < e.size) {
            val desde = (e[i] as? Numero)?.valor?.toInt() ?: return
            when (val x = e[i + 1]) {
                is Lista -> {
                    x.elementos.forEachIndexed { k, v -> (doc.resolver(v) as? Numero)?.let { anchos[desde + k] = it.valor / 1000 } }
                    i += 2
                }
                is Numero -> {
                    val ancho = (e.getOrNull(i + 2) as? Numero)?.valor ?: return
                    for (c in desde..minOf(x.valor.toInt(), desde + 0xFFFF)) anchos[c] = ancho / 1000
                    i += 3
                }
                else -> return
            }
        }
    }

    private fun leerDiferencias(codificacion: Diccionario?): Map<Int, String> {
        val lista = doc.valor(codificacion, "Differences") as? Lista ?: return emptyMap()
        val salida = HashMap<Int, String>()
        var codigo = 0
        lista.elementos.map(doc::resolver).forEach { o ->
            when (o) {
                is Numero -> codigo = o.valor.toInt()
                is Nombre -> { letraDe(o.valor)?.let { salida[codigo] = it }; codigo++ }
                else -> Unit
            }
        }
        return salida
    }

    private fun codigo(b: ByteArray): Int = b.fold(0) { s, x -> (s shl 8) or (x.toInt() and 0xFF) }

    private fun unicode(b: ByteArray): String = if (b.size == 1) (b[0].toInt() and 0xFF).toChar().toString() else String(b, Charsets.UTF_16BE)

    private companion object {
        /** Lo que ocupa de media una letra de las fuentes de siempre, que pueden venir sin anchos. */
        const val ANCHO_TIPICO = 0.53
        const val MAX_PILA = 200_000

        /** La codificación de Windows, letra a letra: la de las fuentes que no dicen otra. */
        val DE_WINDOWS: CharArray = CharArray(256) { it.toChar() }.also { t ->
            ("\u20AC\u0081\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\u008D\u017D\u008F\u0090\u2018\u2019\u201C\u201D\u2022" +
                "\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\u009D\u017E\u0178").forEachIndexed { i, c -> t[0x80 + i] = c }
        }

        /** La letra que dice un nombre de Adobe (`eacute`, `uni00E9`); null si no se conoce. */
        fun letraDe(nombre: String): String? {
            NOMBRES[nombre]?.let { return it }
            if (nombre.length == 1) return nombre
            val hex = if (nombre.startsWith("uni")) nombre.substring(3).take(4) else if (nombre.startsWith("u")) nombre.substring(1) else return acentuada(nombre)
            return hex.toIntOrNull(16)?.takeIf { it in 1..0xFFFF }?.toChar()?.toString() ?: acentuada(nombre)
        }

        private val ACENTOS = mapOf("acute" to "\u0301", "grave" to "\u0300", "circumflex" to "\u0302", "dieresis" to "\u0308", "tilde" to "\u0303", "cedilla" to "\u0327", "ring" to "\u030A")

        /** «eacute» es la «e» con su acento. */
        private fun acentuada(nombre: String): String? =
            ACENTOS[nombre.drop(1)]?.let { java.text.Normalizer.normalize(nombre.take(1) + it, java.text.Normalizer.Form.NFC) }

        private val NOMBRES: Map<String, String> = (
            "space:  exclam:! quotedbl:\" numbersign:# dollar:$ percent:% ampersand:& quotesingle:' parenleft:( parenright:) asterisk:* plus:+ comma:, " +
                "hyphen:- minus:- period:. slash:/ zero:0 one:1 two:2 three:3 four:4 five:5 six:6 seven:7 eight:8 nine:9 colon:: semicolon:; less:< " +
                "equal:= greater:> question:? at:@ bracketleft:[ backslash:\\ bracketright:] underscore:_ braceleft:{ bar:| braceright:} Euro:€ euro:€ " +
                "exclamdown:¡ questiondown:¿ ordfeminine:ª ordmasculine:º degree:° periodcentered:· bullet:• endash:– emdash:— quoteright:’ quoteleft:‘ " +
                "quotedblleft:“ quotedblright:” guillemotleft:« guillemotright:» germandbls:ß ae:æ AE:Æ oslash:ø Oslash:Ø fi:fi fl:fl ff:ff ellipsis:…"
            ).split(' ').filter { it.isNotEmpty() }.associate { it.substringBefore(':') to it.substringAfter(':').ifEmpty { " " } } + mapOf("space" to " ", "nbspace" to " ", "nonbreakingspace" to " ")
    }
}
