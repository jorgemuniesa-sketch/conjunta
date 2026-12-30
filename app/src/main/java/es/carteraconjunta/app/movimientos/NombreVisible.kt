package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.categorias.Concepto
import es.carteraconjunta.core.categorias.Marcas
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.notificaciones.ConceptoDeNotificacion

/**
 * El nombre de un movimiento como se lee en una lista: el texto del banco sin sus mayúsculas sostenidas, sin lo que pone
 * delante de una compra con tarjeta («COMPRA TARJ. 5402XXXX», «PAGO MOVIL EN», «PAYPAL *»), sin números de tarjeta ni
 * referencias y sin la forma de la sociedad del final. «COMPRA TARJ. 5402XXXX ZARA PUERTO VENECIA» es «Zara Puerto
 * Venecia»; «RESTAURANTE CASA PASCUAL», «Restaurante Casa Pascual»; «NETFLIX.COM», «Netflix».
 *
 * De un recibo de una compañía conocida (la luz, el teléfono, un seguro) queda su nombre: «ENERGIA IBERDROLA CLIENTES S A» es
 * «Iberdrola» ([Marcas]).
 *
 * Solo cambia cómo se ve: la categoría, las reglas y el buscador siguen usando el texto del banco tal cual, y el detalle
 * de un movimiento lo enseña entero. Es conservador: no quita la ciudad ni corta el nombre, y lo que dice qué operación
 * es cuando no es una compra (un Bizum, una transferencia, un traspaso, una nómina) se queda delante, porque es lo que
 * explica el movimiento. Un texto que ya trae minúsculas (lo escribió alguien o una notificación) no se toca.
 *
 * Sin Android ni efectos secundarios: se podría llevar a `core` tal cual.
 */
object NombreVisible {

    /** El nombre de [m], o null si el banco no da ningún texto (Trade Republic): cada pantalla dice «Sin concepto». */
    fun de(m: Movimiento): String? {
        val texto = Concepto.de(m) ?: return null
        return if (m.descripcion.isBlank()) de(texto) else deNotificacion(texto) ?: de(texto)
    }

    /**
     * El concepto que puso una notificación de Trade Republic ([ConceptoDeNotificacion]) como se lee en una lista: un pago
     * con tarjeta es su comercio, sin decir en cada fila que se pagó con tarjeta («Pago con tarjeta · MERCADONA» es
     * «Mercadona»), y una devolución lo sigue diciendo. null si [texto] no es de una notificación o es de otra operación.
     */
    fun deNotificacion(texto: String): String? {
        val partes = texto.trim().split(SEPARADOR, limit = 2)
        if (partes.size < 2 || partes[1].isBlank()) return null
        return when (partes[0]) {
            PAGO -> de(partes[1])
            DEVOLUCION -> partes[0] + SEPARADOR + de(partes[1])
            else -> null
        }
    }

    /** El nombre de un comercio que agrupa varios movimientos (`Comercios.texto`): lo escriba el banco, una notificación o el CSV. */
    fun deComercio(texto: String): String = deNotificacion(texto) ?: de(texto)

    /** [texto] del banco como se lee en una lista. Si no queda nada que enseñar, el texto tal cual. */
    fun de(texto: String): String {
        val limpio = texto.trim()
        Marcas.de(limpio)?.let { return it }
        if (limpio.isEmpty() || limpio.any { it.isLowerCase() }) return limpio
        var palabras = limpio.split(ESPACIOS).filter { it.isNotEmpty() }
        // Una sola palabra corta es una sigla o una marca que se escribe así (IKEA, ZARA, EUNL): se deja.
        if (palabras.size == 1 && palabras[0].count(Char::isLetterOrDigit) <= 4) return limpio
        palabras = sinPrefijoDeCompra(palabras)
        palabras = palabras.filterNot(::esReferencia).map { it.trimStart('*') }.filter { p -> p.any(Char::isLetterOrDigit) }
        palabras = sinSociedad(palabras)
        if (palabras.isEmpty()) return limpio
        return palabras.mapIndexed { i, p -> palabra(sinWeb(p, unica = palabras.size == 1), primera = i == 0) }.joinToString(" ")
    }

    /** Quita lo que pone el banco delante de una compra, si detrás queda algo. */
    private fun sinPrefijoDeCompra(palabras: List<String>): List<String> {
        val claves = palabras.map(::clave)
        val prefijo = PREFIJOS_DE_COMPRA.firstOrNull { p -> claves.size > p.size && claves.subList(0, p.size) == p } ?: return palabras
        val resto = palabras.drop(prefijo.size)
        // Si detrás no hay ningún nombre («COMPRA 12»), el prefijo es lo único que dice algo: se queda.
        return if (resto.any { p -> !esReferencia(p) && p.count(Char::isLetter) >= 2 }) resto else palabras
    }

    /** Sin la forma de la sociedad del final, también si el banco la separa: «TALLERES INVENTADOS S L». */
    private fun sinSociedad(todas: List<String>): List<String> {
        var palabras = todas
        while (true) {
            val cuantas = (1..3).firstOrNull { n -> palabras.size > n && palabras.takeLast(n).joinToString("", transform = ::clave) in SOCIEDADES } ?: return palabras
            palabras = palabras.dropLast(cuantas)
        }
    }

    /** Un número de tarjeta, una fecha o una referencia: tres cifras o más, o una tarjeta tapada con equis. */
    private fun esReferencia(p: String): Boolean {
        val c = clave(p)
        return c.count(Char::isDigit) >= 3 || TAPADA.matches(c)
    }

    /** «NETFLIX.COM» es Netflix, si es el nombre entero; dentro de un nombre más largo se deja. */
    private fun sinWeb(p: String, unica: Boolean): String = if (unica) p.replace(WEB, "").ifEmpty { p } else p

    private fun palabra(p: String, primera: Boolean): String {
        val minusculas = p.lowercase()
        return when {
            p.any(Char::isDigit) -> p
            !primera && clave(p) in ENLACES -> minusculas
            SIGLAS.matches(p) -> p
            // Sin vocales es una sigla (BP, DGT, H&M).
            p.count(Char::isLetter) <= 4 && p.none { it.lowercaseChar() in VOCALES } -> p
            else -> minusculas.replaceFirstChar { it.uppercaseChar() }
        }
    }

    /** La palabra en minúsculas y sin signos alrededor: «TARJ.» es `tarj`. */
    private fun clave(p: String): String = p.lowercase().trim { !it.isLetterOrDigit() }

    private const val SEPARADOR = " · "
    private const val PAGO = "Pago con tarjeta"
    private const val DEVOLUCION = "Devolución"
    private val ESPACIOS = Regex("\\s+")
    private val TAPADA = Regex("[0-9]*x{3,}[0-9]*")
    private val SIGLAS = Regex("([A-ZÑ]\\.)+[A-ZÑ]?\\.?")
    private val WEB = Regex("(?i)\\.(com|es|eu|net|org|de|fr|it|io)$")
    private const val VOCALES = "aeiouáéíóúü"

    /** Palabras de enlace, que van en minúsculas dentro de un nombre. */
    private val ENLACES = setOf("de", "del", "la", "las", "el", "los", "un", "una", "y", "e", "o", "u", "en", "a", "al", "con", "por", "para")

    /** Formas de sociedad que se quitan del final. */
    private val SOCIEDADES = setOf("sa", "s.a", "sl", "s.l", "slu", "s.l.u", "sau", "s.a.u", "sll", "s.l.l", "slne", "cb", "c.b")

    /** Lo que ponen los bancos delante del comercio en una compra o un recibo, de más largo a más corto. */
    private val PREFIJOS_DE_COMPRA: List<List<String>> = listOf(
        "compra tarj", "compra tarjeta", "compra con tarjeta", "compra internet en", "compra internet", "compra en", "compra",
        "pago movil en", "pago movil", "pago con tarjeta en", "pago con tarjeta", "pago tarjeta", "pago en", "pago",
        "paypal", "adeudo recibo", "adeudo directo sepa", "adeudo sepa", "adeudo directo", "adeudo", "recibo de", "recibo",
        "cargo de", "cargo", "domiciliacion de", "domiciliacion", "tarj", "tarjeta",
    ).map { it.split(' ') }.sortedByDescending { it.size }
}
