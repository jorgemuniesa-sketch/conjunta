package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.cartera.Isin
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Lo que dice el concepto de una salida de inversión de Trade Republic, cuando el banco lo da (ver *Compras automáticas
 * de ETF*, punto 3, en docs/PLAN.md): el ISIN, si es la ejecución de un plan o una compra, y a veces las participaciones
 * y el precio. Prevé los textos de Trade Republic en español, inglés y alemán, por ejemplo:
 *
 * - `Savings plan execution IE00B4L5Y983 iShares Core MSCI World USD (Acc), quantity: 0.270833`
 * - `Sparplanausführung IE00B4L5Y983 iShares Core MSCI World, Menge 0,270833, Kurs 92,31 EUR`
 * - `Ejecución del plan de ahorro IE00B4L5Y983 · 0,270833 participaciones a 92,31 €`
 * - `Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR`, `Buy trade IE00B5BMR087 3 × 512.40`, `Compra IE00B5BMR087`
 *
 * Funciones puras: los dos móviles leen lo mismo del mismo texto.
 */
object ConceptoInversion {

    /** Qué operación dice el concepto que es. */
    enum class Tipo { PLAN, COMPRA, VENTA }

    /** Por qué parte del concepto se sabe el ETF. */
    enum class Via { ISIN, TICKER, NOMBRE }

    /** Lo leído del concepto. */
    data class Leido(
        /** Los ISIN con formato y dígito de control válidos, en el orden en que salen y sin repetir. */
        val isins: List<String>,
        val tipo: Tipo?,
        /** Las participaciones que dice el concepto, si las dice. */
        val participaciones: BigDecimal?,
        /** El precio de cada participación, si lo dice. */
        val precio: BigDecimal?,
        /** Lo que sigue al ISIN hasta la primera coma: el nombre del ETF tal como lo escribe el bróker, si lo hay. */
        val nombre: String?,
    ) {
        /**
         * Si el concepto dice que es una compra de un valor: trae un ISIN válido y no dice que sea una venta. Sirve a las
         * categorías (regla 3) para tener por inversión una salida como `Kauf IE00B5BMR087` o `Buy trade IE00B5BMR087`.
         */
        val esCompraDeValores: Boolean get() = isins.isNotEmpty() && tipo != Tipo.VENTA
    }

    /** El ETF de una salida según su concepto. [dadoDeAlta] dice si ya está en Cartera; si no, solo puede ser por su ISIN. */
    data class EtfDelConcepto(val isin: String, val via: Via, val dadoDeAlta: Boolean)

    private val NADA = Leido(emptyList(), null, null, null, null)

    // El ISIN va en mayúsculas en los textos de los bancos; no puede ir pegado a otra letra o cifra.
    private val ISIN = Regex("(?<![A-Z0-9])[A-Z]{2}[A-Z0-9]{9}[0-9](?![A-Z0-9])")

    // Un número con decimales de punto o de coma, con o sin miles: 0.270833, 0,270833, 1.234,56, 1,234.56.
    private const val NUM = "(?<![\\d.,])(\\d{1,3}(?:[.,]\\d{3})+(?:[.,]\\d+)?(?!\\d)|\\d+(?:[.,]\\d+)?)"
    private const val EUR = "(?:eur|€)"

    private val PALABRAS_CANTIDAD = "quantity|qty|menge|anzahl|stuckzahl|cantidad|participaciones|titulos|unidades|shares|anteile"
    private val CANTIDAD_DELANTE = Regex("\\b(?:$PALABRAS_CANTIDAD)\\s*[:=]?\\s*$NUM")
    private val CANTIDAD_DETRAS = Regex(
        "$NUM\\s*(?:stk\\b\\.?|stuck\\b|stueck\\b|shares?\\b|participaciones\\b|part\\.|titulos\\b|acciones\\b|uds?\\b\\.?|unidades\\b|anteile\\b|units?\\b|pcs\\b)",
    )
    private val CANTIDAD_POR_PRECIO = Regex("$NUM\\s*[x×*]\\s*$EUR?\\s*$NUM")
    private val PRECIO_DELANTE = Regex(
        "\\b(?:price|preis|kurs|ausfuhrungskurs|precio|cotizacion|cours|prezzo)\\s*[:=]?\\s*$EUR?\\s*$NUM",
    )
    private val PRECIO_ARROBA = Regex("@\\s*$EUR?\\s*$NUM")
    private val PRECIO_CON_MONEDA = Regex("(?:\\bat|\\bzu|\\ba|\\bje|\\bpor)\\s+(?:$EUR\\s*$NUM|$NUM\\s*$EUR)")

    private val PLAN = listOf(
        "savings plan", "sparplan", "plan de ahorro", "plan de inversion", "ejecucion del plan", "piano di accumulo",
        "plan d'investissement", "plan d epargne", "plan d'epargne",
    )
    private val VENTA = listOf("sell", "verkauf", "venta", "vente", "vendita")
    private val COMPRA = listOf("buy", "kauf", "wertpapierkauf", "compra", "achat", "acquisto", "purchase")

    /** Lo que dice el concepto (descripción y contraparte) de la salida [m]. */
    fun leer(m: Movimiento): Leido = leer(m.descripcion, m.contraparte)

    fun leer(descripcion: String, contraparte: String?): Leido {
        val original = listOfNotNull(descripcion, contraparte).filter { it.isNotBlank() }.joinToString(" ")
        if (original.isBlank()) return NADA
        // Letra a letra, para que las posiciones sirvan en el original: «ß».uppercase() es «SS» y descuadraba el resto.
        val mayusculas = String(CharArray(original.length) { original[it].uppercaseChar() })
        val coincidencias = ISIN.findAll(mayusculas).filter { Isin.esValido(it.value) }.toList()
        val isins = coincidencias.map { it.value }.distinct()
        // Sin los ISIN, para que sus cifras no se lean como participaciones o precios.
        val sinIsin = coincidencias.fold(original) { texto, c -> texto.replaceRange(c.range, " ".repeat(c.value.length)) }
        // Los espacios que no se parten («92,31 €» copiado de la app) cuentan como espacios: el \s de las expresiones no los ve.
        val normal = Texto.normalizar(sinIsin).replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2007', ' ')
        val (participaciones, precio) = cifras(normal)
        return Leido(
            isins = isins,
            tipo = tipo(normal),
            participaciones = participaciones,
            precio = precio,
            nombre = coincidencias.singleOrNull()?.let { nombreTrasElIsin(original, it.range.last + 1) },
        )
    }

    private fun tipo(normal: String): Tipo? = when {
        PLAN.any { normal.contains(it) } -> Tipo.PLAN
        // Antes que la compra: «verkauf» lleva dentro «kauf».
        VENTA.any { Texto.contiene(normal, it, completa = true) } || normal.contains("verkauf") -> Tipo.VENTA
        COMPRA.any { Texto.contiene(normal, it, completa = true) } -> Tipo.COMPRA
        else -> null
    }

    /** Las participaciones y el precio, si el concepto los dice. Cada uno es null si no sale o si sale más de una vez distinto. */
    private fun cifras(normal: String): Pair<BigDecimal?, BigDecimal?> {
        val cantidades = mutableListOf<BigDecimal>()
        val precios = mutableListOf<BigDecimal>()
        CANTIDAD_POR_PRECIO.findAll(normal).forEach { m ->
            numero(m.groupValues[1])?.let(cantidades::add)
            numero(m.groupValues[2])?.let(precios::add)
        }
        CANTIDAD_DELANTE.findAll(normal).forEach { m -> numero(m.groupValues[1])?.let(cantidades::add) }
        CANTIDAD_DETRAS.findAll(normal).forEach { m -> numero(m.groupValues[1])?.let(cantidades::add) }
        PRECIO_DELANTE.findAll(normal).forEach { m -> numero(m.groupValues[1])?.let(precios::add) }
        PRECIO_ARROBA.findAll(normal).forEach { m -> numero(m.groupValues[1])?.let(precios::add) }
        PRECIO_CON_MONEDA.findAll(normal).forEach { m ->
            numero(m.groupValues[1].ifEmpty { m.groupValues[2] })?.let(precios::add)
        }
        return unico(cantidades) to unico(precios)
    }

    private fun unico(valores: List<BigDecimal>): BigDecimal? =
        valores.filter { it.signum() > 0 }.distinctBy { it.stripTrailingZeros() }.singleOrNull()

    /**
     * Un número del concepto. Con punto y coma, el último es el decimal y el otro de miles; con varios del mismo, son de
     * miles; con uno solo, es el decimal (`0.270833`, `0,270833`).
     */
    internal fun numero(texto: String): BigDecimal? {
        val puntos = texto.count { it == '.' }
        val comas = texto.count { it == ',' }
        val limpio = when {
            puntos > 0 && comas > 0 -> {
                val decimal = if (texto.lastIndexOf('.') > texto.lastIndexOf(',')) '.' else ','
                val miles = if (decimal == '.') "," else "."
                texto.replace(miles, "").replace(decimal, '.')
            }
            puntos > 1 -> texto.replace(".", "")
            comas > 1 -> texto.replace(",", "")
            else -> texto.replace(',', '.')
        }
        return limpio.toBigDecimalOrNull()
    }

    private val CORTE_NOMBRE = Regex("[,;|\\n·]|\\b(?:quantity|qty|menge|cantidad|anzahl|stk|shares|participaciones|price|preis|kurs|precio)\\b", RegexOption.IGNORE_CASE)

    /** Lo que sigue al ISIN hasta la primera coma o la primera cifra que dice: el nombre del ETF, si parece un nombre. */
    private fun nombreTrasElIsin(texto: String, desde: Int): String? {
        val resto = texto.substring(desde)
        val corte = CORTE_NOMBRE.find(resto)?.range?.first ?: resto.length
        val nombre = resto.substring(0, corte).trim().trim('-', ':', '.', ' ').replace(Regex("\\s+"), " ")
        return nombre.takeIf { it.length in 3..80 && it.count(Char::isLetter) >= 3 }
    }

    /**
     * El ETF de la salida [m] según su concepto: primero por un ISIN válido (aunque el ETF aún no esté dado de alta),
     * luego por el ticker o por el nombre de un ETF de [fondos]. null si no dice ninguno o si dice varios.
     */
    fun etf(m: Movimiento, fondos: Collection<Fondo>, suyos: Collection<Fondo>? = null): EtfDelConcepto? = etf(leer(m), m, fondos, suyos)

    /**
     * [suyos] son los ETF de la persona de la salida (con partida, cuadre, compras o planes); null si no se saben, y entonces
     * cuentan todos. Solo sirven para la última regla: el nombre de Trade Republic dentro del de un ETF de Cartera.
     */
    fun etf(leido: Leido, m: Movimiento, fondos: Collection<Fondo>, suyos: Collection<Fondo>? = null): EtfDelConcepto? {
        val dados = fondos.mapTo(HashSet()) { it.isin }
        when (leido.isins.size) {
            0 -> Unit
            1 -> return leido.isins.single().let { EtfDelConcepto(it, Via.ISIN, it in dados) }
            // Varios ISIN: vale si solo uno de ellos está en Cartera.
            else -> return leido.isins.filter { it in dados }.singleOrNull()?.let { EtfDelConcepto(it, Via.ISIN, true) }
        }
        val original = listOfNotNull(m.descripcion, m.contraparte).joinToString(" ")
        if (original.isBlank()) return null
        porTicker(original, fondos)?.let { return EtfDelConcepto(it, Via.TICKER, true) }
        porNombre(original, fondos)?.let { return EtfDelConcepto(it, Via.NOMBRE, true) }
        nombreDeTradeRepublic(original, suyos ?: fondos)?.let { return EtfDelConcepto(it, Via.NOMBRE, true) }
        return null
    }

    /** El ticker de Xetra de un solo ETF de [fondos] como palabra suelta del texto (`EUNL`, `SXR8`). */
    private fun porTicker(texto: String, fondos: Collection<Fondo>): String? {
        val palabras = texto.uppercase().split(Regex("[^A-Z0-9]+")).filter { it.length >= 3 }.toSet()
        return fondos.filter { it.ticker.length >= 3 && it.ticker.uppercase() in palabras }.map { it.isin }.distinct().singleOrNull()
    }

    /** El nombre de un ETF de [fondos] dentro del texto, como palabras completas; si encajan varios, el más largo. */
    private fun porNombre(texto: String, fondos: Collection<Fondo>): String? {
        val normal = " " + soloPalabras(texto) + " "
        val encajan = fondos.mapNotNull { f ->
            val nombre = soloPalabras(f.nombre)
            if (nombre.length >= 5 && normal.contains(" $nombre ")) f.isin to nombre.length else null
        }
        val largo = encajan.maxOfOrNull { it.second } ?: return null
        return encajan.filter { it.second == largo }.map { it.first }.distinct().singleOrNull()
    }

    /**
     * Al revés que [porNombre]: el nombre que pone Trade Republic («Core S&P 500 USD (Acc)») dentro del nombre de un ETF
     * de Cartera («iShares Core S&P 500 UCITS ETF USD (Acc)»), con sus palabras en el mismo orden aunque haya otras en
     * medio. El nombre de Trade Republic es un trozo del texto (entre « · », comas o rayas) sin las palabras de la
     * operación de delante («Plan de inversión», «Savings plan execution»), y con dos palabras como mínimo. Vale solo si
     * encaja con un único ETF de [suyos], los de la persona: «MSCI World» puede ser el de una y el SRI de la otra.
     */
    private fun nombreDeTradeRepublic(texto: String, suyos: Collection<Fondo>): String? {
        val candidatos = texto.split(SEPARADORES).map { trozo ->
            soloPalabras(trozo).split(' ').filter { it.isNotEmpty() }.dropWhile { it in PALABRAS_OPERACION }
        }.filter { palabras -> palabras.size >= 2 && palabras.sumOf { it.length } >= 5 }
        if (candidatos.isEmpty()) return null
        return suyos.filter { f ->
            val nombre = soloPalabras(f.nombre).split(' ').filter { it.isNotEmpty() }
            candidatos.any { enOrden(it, nombre) }
        }.map { it.isin }.distinct().singleOrNull()
    }

    /** Si todas las [palabras] están en [nombre], en el mismo orden. */
    private fun enOrden(palabras: List<String>, nombre: List<String>): Boolean {
        var i = 0
        for (palabra in nombre) if (i < palabras.size && palabras[i] == palabra) i++
        return i == palabras.size
    }

    private val SEPARADORES = Regex("[·,;|\\n]| - ")

    /** Las palabras de una operación que van delante del nombre del valor en los textos de Trade Republic. */
    private val PALABRAS_OPERACION = setOf(
        "plan", "planes", "de", "del", "la", "el", "inversion", "ahorro", "ejecucion", "ejecutado", "ejecutada",
        "savings", "execution", "sparplan", "sparplanausfuhrung", "ausfuhrung", "compra", "venta", "valores", "kauf",
        "verkauf", "wertpapierkauf", "buy", "sell", "trade", "order", "orden", "redondeo", "round", "up", "saveback",
    )

    private fun soloPalabras(texto: String) = Texto.normalizar(texto).replace(Regex("[^a-z0-9&]+"), " ").trim()

    /**
     * Las participaciones y el precio de la compra según el concepto, si se pueden creer: lo que dicen, con 6 decimales las
     * participaciones. Con las dos cifras, su producto tiene que ser lo que salió de la cuenta ([importe]) o eso sin la
     * comisión ([comprado]), con un 2 % de margen; con una sola, el precio que sale tiene que estar a un 20 % del [cierre]
     * de Xetra, si lo hay. Con solo las participaciones, el precio es lo comprado entre ellas; con solo el precio, las
     * participaciones son lo comprado entre él. null si el concepto no dice nada o no cuadra.
     */
    fun cifrasDeLaCompra(leido: Leido, importe: Dinero, comprado: Dinero, cierre: BigDecimal?): Pair<BigDecimal, BigDecimal>? {
        val partes = leido.participaciones
        val precio = leido.precio
        val euros = comprado.aEuros()
        return when {
            partes != null && precio != null -> {
                val producto = partes * precio
                val cuadra = listOf(importe.aEuros(), euros).any { cerca(producto, it, MARGEN_PRODUCTO) }
                if (cuadra) redondear(partes) to precio else null
            }
            partes != null -> {
                val implicito = euros.divide(partes, DECIMALES_PRECIO, RoundingMode.HALF_UP)
                if (cierre == null || cerca(implicito, cierre, MARGEN_CIERRE)) redondear(partes) to implicito else null
            }
            precio != null -> {
                if (cierre == null || cerca(precio, cierre, MARGEN_CIERRE)) ComprasAutomaticas.participaciones(euros, precio) to precio else null
            }
            else -> null
        }
    }

    private fun redondear(partes: BigDecimal) = partes.setScale(ComprasAutomaticas.DECIMALES_PARTICIPACIONES, ComprasAutomaticas.REDONDEO_PARTICIPACIONES)

    private fun cerca(valor: BigDecimal, referencia: BigDecimal, margen: BigDecimal): Boolean {
        if (referencia.signum() <= 0) return false
        return (valor - referencia).abs() <= referencia * margen
    }

    private val MARGEN_PRODUCTO = BigDecimal("0.02")
    private val MARGEN_CIERRE = BigDecimal("0.20")
    private const val DECIMALES_PRECIO = 4
}
