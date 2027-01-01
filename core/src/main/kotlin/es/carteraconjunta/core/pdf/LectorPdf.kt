package es.carteraconjunta.core.pdf

import kotlin.math.abs
import kotlin.math.hypot

/** Una palabra de una página: de [x0] a [x1] desde la izquierda y con su línea a [y] desde arriba, en puntos. */
data class Palabra(val texto: String, val x0: Double, val x1: Double, val y: Double, val alto: Double)

/** El texto de una página, por líneas de arriba abajo y cada una de izquierda a derecha. */
class PaginaPdf(val ancho: Double, val alto: Double, val lineas: List<List<Palabra>>)

/**
 * El texto de un PDF y dónde está cada palabra, para leer las columnas de un extracto (ver *Extracto en PDF* en
 * docs/PLAN.md). Android solo lo da desde la versión 15 y las bibliotecas que lo hacen pesan más que la app entera, así que
 * se lee aquí lo justo: la estructura del archivo ([DocumentoPdf]), sus fuentes ([FuentePdf]) y las órdenes que escriben
 * texto. No lee imágenes: de un extracto escaneado no sale nada.
 *
 * Todo lo que llega es de fuera: cada bucle tiene un tope, y un archivo mal hecho da menos texto o un [PdfIlegible], nunca
 * otra cosa. Los errores no llevan nada de lo que dice el archivo.
 */
object LectorPdf {

    /** Si los bytes son los de un PDF, por su cabecera. */
    fun loParece(datos: ByteArray): Boolean = String(datos, 0, minOf(datos.size, 1_024), Charsets.ISO_8859_1).contains("%PDF-")

    /** @throws PdfIlegible si no es un PDF, pide contraseña o no tiene texto. */
    fun leer(datos: ByteArray): List<PaginaPdf> {
        try {
            val doc = DocumentoPdf(datos)
            val fuentes = HashMap<Diccionario, FuentePdf>()
            val paginas = doc.paginas().map { p -> PaginaPdf(p.caja[2] - p.caja[0], p.caja[3] - p.caja[1], lineas(Escritura(doc, fuentes).de(p), p.caja)) }
            if (paginas.all { it.lineas.isEmpty() }) throw PdfIlegible(PdfIlegible.Motivo.SIN_TEXTO)
            return paginas
        } catch (e: PdfIlegible) {
            throw e
        } catch (_: RuntimeException) {
            throw PdfIlegible(PdfIlegible.Motivo.SIN_TEXTO)
        } catch (_: java.security.GeneralSecurityException) {
            throw PdfIlegible(PdfIlegible.Motivo.CON_CONTRASENA)
        } catch (_: StackOverflowError) {
            throw PdfIlegible(PdfIlegible.Motivo.SIN_TEXTO)
        } catch (_: OutOfMemoryError) {
            throw PdfIlegible(PdfIlegible.Motivo.DEMASIADO_GRANDE)
        }
    }

    /** Junta las letras en palabras y las palabras en líneas, por dónde están y no por el orden en que se escribieron. */
    private fun lineas(letras: List<Letra>, caja: DoubleArray): List<List<Palabra>> {
        val dentro = letras.filter { it.x1 > caja[0] - 1 && it.x0 < caja[2] + 1 && it.y > caja[1] - 1 && it.y < caja[3] + 1 }.sortedByDescending { it.y }
        val salida = ArrayList<List<Palabra>>()
        var i = 0
        while (i < dentro.size) {
            val y = dentro[i].y
            val margen = MISMA_LINEA * dentro[i].alto
            var j = i
            while (j < dentro.size && y - dentro[j].y <= margen) j++
            palabras(dentro.subList(i, j), caja).takeIf { it.isNotEmpty() }?.let { salida += it }
            i = j
        }
        return salida
    }

    private fun palabras(linea: List<Letra>, caja: DoubleArray): List<Palabra> {
        val salida = ArrayList<Palabra>()
        val s = StringBuilder()
        var x0 = 0.0
        var previa: Letra? = null
        fun cerrar() {
            val p = previa
            if (s.isNotEmpty() && p != null) salida += Palabra(s.toString(), x0 - caja[0], p.x1 - caja[0], caja[3] - p.y, p.alto)
            s.setLength(0)
        }
        for (l in linea.sortedBy { it.x0 }) {
            val p = previa
            // La negrita de mentira: la misma letra escrita dos veces en el mismo sitio.
            if (p != null && p.texto == l.texto && abs(l.x0 - p.x0) < 0.06 * l.alto) continue
            if (l.texto.isBlank()) { cerrar(); previa = null; continue }
            if (p != null && l.x0 - p.x1 > OTRA_PALABRA * l.alto) cerrar()
            if (s.isEmpty()) x0 = l.x0
            s.append(l.texto)
            previa = l
        }
        cerrar()
        return salida
    }

    /** Hasta cuánto, en altos de letra, puede subir o bajar una letra de su línea. */
    private const val MISMA_LINEA = 0.2

    /** El hueco, en altos de letra, que separa dos palabras cuando no hay un espacio escrito. */
    private const val OTRA_PALABRA = 0.17
}

/** Una letra puesta en la página, en las coordenadas del PDF (la [y] crece hacia arriba). */
internal class Letra(val texto: String, val x0: Double, val x1: Double, val y: Double, val alto: Double)

/** Sigue las órdenes de una página y apunta cada letra donde cae. */
private class Escritura(private val doc: DocumentoPdf, private val fuentes: HashMap<Diccionario, FuentePdf>) {

    private class Estado(
        var ctm: DoubleArray = IDENTIDAD, var entreLetras: Double = 0.0, var entrePalabras: Double = 0.0, var anchura: Double = 1.0,
        var interlinea: Double = 0.0, var fuente: FuentePdf? = null, var cuerpo: Double = 0.0, var subida: Double = 0.0,
    ) {
        fun copia() = Estado(ctm, entreLetras, entrePalabras, anchura, interlinea, fuente, cuerpo, subida)
    }

    private val letras = ArrayList<Letra>()
    private var ordenes = 0

    fun de(p: DocumentoPdf.Pagina): List<Letra> {
        val trozos = when (val c = doc.valor(p.dic, "Contents")) {
            is Flujo -> listOf(doc.contenido(c))
            is Lista -> c.elementos.mapNotNull { (doc.resolver(it) as? Flujo)?.let(doc::contenido) }
            else -> emptyList()
        }
        // Una orden puede empezar en un trozo y acabar en el siguiente.
        val todo = java.io.ByteArrayOutputStream().apply { trozos.forEach { write(it); write(10) } }.toByteArray()
        seguir(todo, p.recursos, Estado(), 0)
        return letras
    }

    private fun seguir(contenido: ByteArray, recursos: Diccionario?, inicial: Estado, hondo: Int) {
        val a = Analizador(contenido)
        var e = inicial
        val guardados = ArrayList<Estado>()
        var texto = IDENTIDAD
        var linea = IDENTIDAD
        val pila = ArrayList<Objeto>()
        fun n(i: Int): Double = (pila.getOrNull(pila.size - i) as? Numero)?.valor ?: 0.0
        fun escribir(b: ByteArray) {
            val f = e.fuente ?: return
            for (g in f.glifos(b)) {
                val m = por(por(doubleArrayOf(e.cuerpo * e.anchura, 0.0, 0.0, e.cuerpo, 0.0, e.subida), texto), e.ctm)
                val alto = hypot(m[2], m[3])
                // Solo el texto derecho: el que va en vertical por el margen no es de ninguna tabla.
                if (g.texto.isNotEmpty() && m[0] > 0 && abs(m[1]) < 0.05 * m[0] && alto > 0 && letras.size < MAX_LETRAS) {
                    letras += Letra(g.texto, m[4], m[4] + g.ancho * m[0], m[5], alto)
                }
                val avance = (g.ancho * e.cuerpo + e.entreLetras + if (g.espacio) e.entrePalabras else 0.0) * e.anchura
                texto = por(doubleArrayOf(1.0, 0.0, 0.0, 1.0, avance, 0.0), texto)
            }
        }
        fun otraLinea(dx: Double, dy: Double) {
            linea = por(doubleArrayOf(1.0, 0.0, 0.0, 1.0, dx, dy), linea)
            texto = linea
        }
        while (true) {
            val o = a.siguiente() ?: break
            if (o !is Orden) {
                pila += o
                if (pila.size > MAX_PILA) pila.clear()
                continue
            }
            if (++ordenes > MAX_ORDENES) return
            when (o.texto) {
                "q" -> if (guardados.size < 500) guardados += e.copia()
                "Q" -> guardados.removeLastOrNull()?.let { e = it }
                "cm" -> e.ctm = por(matriz(::n), e.ctm)
                "BT" -> { texto = IDENTIDAD; linea = IDENTIDAD }
                "Tf" -> {
                    e.cuerpo = n(1)
                    val nombre = (pila.getOrNull(pila.size - 2) as? Nombre)?.valor
                    e.fuente = nombre?.let { doc.diccionario(doc.diccionario(recursos, "Font"), it) }?.let { d -> fuentes.getOrPut(d) { FuentePdf(doc, d) } }
                }
                "Tc" -> e.entreLetras = n(1)
                "Tw" -> e.entrePalabras = n(1)
                "Tz" -> e.anchura = n(1) / 100
                "TL" -> e.interlinea = n(1)
                "Ts" -> e.subida = n(1)
                "Td" -> otraLinea(n(2), n(1))
                "TD" -> { e.interlinea = -n(1); otraLinea(n(2), n(1)) }
                "Tm" -> { linea = matriz(::n); texto = linea }
                "T*" -> otraLinea(0.0, -e.interlinea)
                "Tj" -> (pila.lastOrNull() as? Cadena)?.let { escribir(it.bytes) }
                "'" -> { otraLinea(0.0, -e.interlinea); (pila.lastOrNull() as? Cadena)?.let { escribir(it.bytes) } }
                "\"" -> {
                    e.entrePalabras = n(3)
                    e.entreLetras = n(2)
                    otraLinea(0.0, -e.interlinea)
                    (pila.lastOrNull() as? Cadena)?.let { escribir(it.bytes) }
                }
                "TJ" -> (pila.lastOrNull() as? Lista)?.elementos?.forEach { x ->
                    when (x) {
                        is Cadena -> escribir(x.bytes)
                        is Numero -> texto = por(doubleArrayOf(1.0, 0.0, 0.0, 1.0, -x.valor / 1000 * e.cuerpo * e.anchura, 0.0), texto)
                        else -> Unit
                    }
                }
                "Do" -> (pila.lastOrNull() as? Nombre)?.let { dibujar(it.valor, recursos, e, hondo) }
                "BI" -> saltarImagen(a, contenido)
            }
            pila.clear()
        }
    }

    /** Un trozo de página guardado aparte (un `Form`), con su propio sitio y sus recursos. */
    private fun dibujar(nombre: String, recursos: Diccionario?, e: Estado, hondo: Int) {
        val f = doc.valor(doc.diccionario(recursos, "XObject"), nombre) as? Flujo ?: return
        if (hondo > 10 || doc.nombreDe(f.dic, "Subtype") != "Form") return
        val m = (doc.valor(f.dic, "Matrix") as? Lista)?.elementos?.map { (doc.resolver(it) as? Numero)?.valor ?: 0.0 }?.takeIf { it.size == 6 }?.toDoubleArray()
        val dentro = e.copia()
        if (m != null) dentro.ctm = por(m, e.ctm)
        seguir(doc.contenido(f), doc.diccionario(f.dic, "Resources") ?: recursos, dentro, hondo + 1)
    }

    /** Una imagen metida entre las órdenes: sus bytes no son órdenes. Acaba en «EI» entre blancos. */
    private fun saltarImagen(a: Analizador, b: ByteArray) {
        var i = a.pos
        while (i + 2 < b.size) {
            val antes = b[i].toInt() and 0xFF
            if (Analizador.esBlanco(antes) && b[i + 1].toInt() == 'E'.code && b[i + 2].toInt() == 'I'.code &&
                (i + 3 >= b.size || Analizador.esBlanco(b[i + 3].toInt() and 0xFF))
            ) {
                a.pos = i + 3
                return
            }
            i++
        }
        a.pos = b.size
    }

    private fun matriz(n: (Int) -> Double) = doubleArrayOf(n(6), n(5), n(4), n(3), n(2), n(1))

    private companion object {
        val IDENTIDAD = doubleArrayOf(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        const val MAX_LETRAS = 400_000
        const val MAX_ORDENES = 6_000_000
        const val MAX_PILA = 100_000

        /** [a] y después [b]. */
        fun por(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
            a[0] * b[0] + a[1] * b[2], a[0] * b[1] + a[1] * b[3],
            a[2] * b[0] + a[3] * b[2], a[2] * b[1] + a[3] * b[3],
            a[4] * b[0] + a[5] * b[2] + b[4], a[4] * b[1] + a[5] * b[3] + b[5],
        )
    }
}
