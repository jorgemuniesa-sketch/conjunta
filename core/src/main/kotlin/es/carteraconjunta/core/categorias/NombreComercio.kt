package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Movimiento

/**
 * El comercio de un movimiento, sacado del texto del banco (ver *Categorías* en docs/PLAN.md): sin lo que pone el banco
 * delante («COMPRA TARJ.», «PAGO MOVIL EN», «RECIBO», «TRANSF. A FAVOR DE», «BIZUM DE»…), sin números de tarjeta,
 * fechas ni referencias, sin la forma de la sociedad (S.A., S.L.…) y sin la ciudad o el país del final:
 * «COMPRA TARJ. 5402XXXX MERCADONA VALENCIA 02/10» es Mercadona.
 *
 * Sirve para dos cosas: el [Reconocido.nombre] para decirlo a una persona («A partir de ahora, Mercadona irá a
 * Supermercado») y la [Reconocido.palabra] con la que una regla encuentra ese comercio en los movimientos que lleguen
 * después. La palabra es siempre un trozo seguido del texto normalizado del movimiento ([Categorizador.textoDe]), así que
 * la regla que se cree con ella lo encuentra seguro.
 *
 * Sin efectos secundarios.
 */
object NombreComercio {

    /** Lo que se reconoce: cómo se dice el comercio y la palabra clave que lo encuentra. */
    data class Reconocido(val nombre: String, val palabra: String)

    /** Lo más corto que puede ser una palabra clave aprendida: con menos se confundiría con otros comercios. */
    const val LARGO_MINIMO = 3

    /** Lo más largo de una palabra clave (el de `category_rules`). */
    const val LARGO_MAXIMO = 40

    /** Palabras del comercio, como mucho: lo que sigue suele ser la calle o el detalle de la compra. */
    private const val PALABRAS_MAXIMAS = 4

    /**
     * El comercio de [m]: de su contraparte si es un nombre (no un IBAN) y, si de ella no sale, de su descripción.
     * null si ninguno de los dos da un comercio (un movimiento sin texto, o con un texto que solo dice qué operación es).
     */
    fun de(m: Movimiento): Reconocido? {
        val textoCompleto = Texto.normalizar(Categorizador.textoDe(m))
        return listOfNotNull(m.contraparte?.takeIf { !pareceCuenta(it) }, m.descripcion)
            .firstNotNullOfOrNull { de(it) }
            ?.takeIf { Texto.contiene(textoCompleto, it.palabra, completa = false) }
    }

    /** El comercio de un texto del banco, o null si no queda nada que lo nombre. */
    fun de(texto: String): Reconocido? {
        val trozos = TROZO.findAll(texto).map { Trozo(it.value, it.range, clave(it.value)) }.filter { it.clave.isNotEmpty() || it.original.any(Char::isLetterOrDigit) }.toList()
        var inicio = 0
        // Delante: lo que pone el banco (puede haber varias cosas seguidas: «COMPRA TARJ. 5402XXXX») y lo que no es nombre.
        while (inicio < trozos.size) {
            val prefijo = PREFIJOS.firstOrNull { p -> p.indices.all { i -> trozos.getOrNull(inicio + i)?.clave == p[i] } && inicio + p.size < trozos.size }
            when {
                prefijo != null -> inicio += prefijo.size
                esRuido(trozos[inicio]) || trozos[inicio].clave in RELLENO -> inicio++
                // «Transferencia enviada · NEREA», «TRANSF. INTERNA 0000…»: lo que dice de qué clase es la operación.
                trozos[inicio].clave in CLASES_DE_OPERACION && inicio + 1 < trozos.size -> inicio++
                else -> break
            }
        }
        if (inicio >= trozos.size) return null
        // El nombre llega hasta el primer número de tarjeta, fecha o referencia.
        var fin = inicio
        while (fin < trozos.size && !esRuido(trozos[fin])) fin++
        var nombre = trozos.subList(inicio, fin).toMutableList()
        // Detrás: la forma de la sociedad, la ciudad, el país y lo que no es nombre, mientras quede algo delante.
        var cambia = true
        while (cambia && nombre.size > 1) {
            cambia = false
            val ultimo = nombre.last()
            val anterior = nombre[nombre.size - 2].clave
            val quitar = ultimo.clave in SOCIEDADES || ultimo.clave in RELLENO || ultimo.clave in DETRAS || ultimo.clave in CLASES_DE_OPERACION ||
                (ultimo.clave in PAISES && ultimo.original.all { !it.isLetter() || it.isUpperCase() }) ||
                // «AYUNTAMIENTO DE ZARAGOZA» es el nombre entero; «MERCADONA ZARAGOZA», no.
                (ultimo.clave in CIUDADES && anterior !in setOf("de", "del"))
            if (quitar) {
                nombre.removeAt(nombre.lastIndex)
                cambia = true
            } else {
                val ciudad = CIUDADES_DOBLES.firstOrNull { c -> nombre.size > c.size && nombre.takeLast(c.size).map { it.clave } == c }
                if (ciudad != null && nombre[nombre.size - ciudad.size - 1].clave !in setOf("de", "del")) {
                    repeat(ciudad.size) { nombre.removeAt(nombre.lastIndex) }
                    cambia = true
                }
            }
        }
        // Una sociedad o una palabra de relleno sola no es un comercio.
        nombre = nombre.take(PALABRAS_MAXIMAS).toMutableList()
        while (nombre.size > 1 && (nombre.last().clave in RELLENO || nombre.last().clave in SOCIEDADES)) nombre.removeAt(nombre.lastIndex)
        if (nombre.none { t -> t.clave.count { it.isLetter() } >= 2 && t.clave !in SOCIEDADES && t.clave !in RELLENO }) return null
        // Lo que solo dice qué operación es («RECIBO», «TRANSFERENCIA») no es un comercio.
        if (nombre.all { it.clave in GENERICAS || it.clave in RELLENO }) return null
        val palabra = Texto.normalizar(texto.substring(nombre.first().rango.first, nombre.last().rango.last + 1))
            .replace(WEB_DELANTE, "")
            .replace(WEB_DETRAS, "")
            .trimEnd('.', ',', ':', ';', '-', '*', '/')
            .let { recortar(it) }
        if (palabra.length < LARGO_MINIMO) return null
        return Reconocido(bonito(nombre), palabra)
    }

    /** Si [texto] parece un número de cuenta (un IBAN) y no un nombre. */
    fun pareceCuenta(texto: String): Boolean {
        val junto = texto.filter { !it.isWhitespace() }.uppercase()
        return IBAN.matches(junto)
    }

    private class Trozo(val original: String, val rango: IntRange, val clave: String)

    /** El trozo normalizado y sin signos alrededor: «TARJ.» es `tarj`, «(MADRID)» es `madrid`. */
    private fun clave(trozo: String): String = Texto.normalizar(trozo).trim { !it.isLetterOrDigit() && it != '&' }

    /** Un número de tarjeta, una fecha, una hora o una referencia: tres cifras o más, o equis de una tarjeta tapada. */
    private fun esRuido(t: Trozo): Boolean {
        val c = t.clave
        if (c.isEmpty()) return t.original.any { it == '*' } || t.original.none(Char::isLetter)
        val cifras = c.count(Char::isDigit)
        if (cifras >= 3) return true
        if (TAPADO.matches(c)) return true
        // El principio de un IBAN («ES12» de «ES12 3456 …»): el país y los dígitos de control.
        if (INICIO_IBAN.matches(c)) return true
        return c.none { it.isLetter() } && cifras > 0
    }

    /** Como mucho [LARGO_MAXIMO] caracteres, sin partir una palabra si se puede. */
    private fun recortar(palabra: String): String {
        if (palabra.length <= LARGO_MAXIMO) return palabra
        val corte = palabra.lastIndexOf(' ', LARGO_MAXIMO).takeIf { it >= LARGO_MINIMO } ?: LARGO_MAXIMO
        return palabra.substring(0, corte).trim()
    }

    /**
     * El nombre como se escribe: «MERCADONA» es Mercadona y «FRUTERIA EL HUERTO», Fruteria el Huerto. Lo que va en
     * minúsculas en el banco se deja; las siglas sin vocales (BP, DGT, H&M) siguen en mayúsculas; de una dirección web
     * queda el nombre («AMAZON.ES» es Amazon).
     */
    private fun bonito(trozos: List<Trozo>): String =
        trozos.mapIndexed { i, t ->
            val sinWeb = t.original.trim { !it.isLetterOrDigit() && it != '&' && it != '\'' }
                .replace(WEB_DELANTE, "")
                .replace(WEB_DETRAS, "")
                .ifEmpty { t.original }
            val letras = sinWeb.filter(Char::isLetter)
            when {
                letras.isEmpty() -> sinWeb
                SIGLAS_CON_PUNTOS.matches(t.original) -> t.original.trimEnd(',', ';', ':')
                letras.any { it.isLowerCase() } -> sinWeb
                letras.none { it.lowercaseChar() in VOCALES } -> sinWeb
                i > 0 && t.clave in MINUSCULAS -> sinWeb.lowercase()
                else -> sinWeb.lowercase().replaceFirstChar(Char::uppercaseChar)
            }
        }.joinToString(" ").let { nombre -> ALIAS[Texto.normalizar(nombre)] ?: nombre }

    private val TROZO = Regex("[^\\s*/|;·]+")
    private val SIGLAS_CON_PUNTOS = Regex("([A-Z]\\.)+[A-Z]?[,;:]?")
    private val TAPADO = Regex("[x*]{3,}[0-9]*|[0-9]*[x*]{3,}")
    private val INICIO_IBAN = Regex("[a-z]{2}[0-9]{2}")
    private val IBAN = Regex("[A-Z]{2}[0-9]{2}[A-Z0-9]{8,30}")
    private val WEB_DELANTE = Regex("^(?i)www\\.")
    private val WEB_DETRAS = Regex("(?i)\\.(com|es|eu|net|org|de|fr|it|co\\.uk|io)$")
    private const val VOCALES = "aeiouáéíóúü"

    /** Palabras que van en minúsculas dentro de un nombre. */
    private val MINUSCULAS = setOf("de", "del", "la", "las", "el", "los", "y", "e", "en", "a", "al")

    /** Nombres de comercio que el banco escribe de una forma que nadie reconoce. */
    private val ALIAS = mapOf(
        "amzn mktp" to "Amazon", "amzn" to "Amazon", "amzn digital" to "Amazon", "amazon mktplace" to "Amazon",
        "amazon marketplace" to "Amazon", "amz" to "Amazon", "google *youtube" to "YouTube",
    )

    /** Lo que ponen los bancos delante del comercio, de más largo a más corto (cada trozo ya normalizado). */
    private val PREFIJOS: List<List<String>> = listOf(
        "compra tarj", "compra tarjeta", "compra con tarjeta", "compra tarjeta credito", "compra tarjeta debito",
        "compra internet en", "compra internet", "compra en", "compra", "compras",
        "pago movil en", "pago movil", "pago con tarjeta en", "pago con tarjeta", "pago tarjeta en", "pago tarjeta",
        "pago con movil en", "pago con movil", "pago contactless", "pago en", "pago a", "pago de", "pago",
        "recibo de", "recibo", "recibos", "adeudo directo sepa", "adeudo sepa", "adeudo directo", "adeudo de", "adeudo",
        "adeudo recibo", "cargo por", "cargo de", "cargo", "cargo tarjeta", "domiciliacion de", "domiciliacion",
        "transferencia inmediata a favor de", "transf inmediata a favor de", "transferencia a favor de",
        "transf a favor de", "transf favor de", "transferencia inmediata de", "transf inmediata de",
        "transferencia inmediata a", "transf inmediata a", "transferencia emitida a", "transferencia recibida de",
        "transferencia emitida", "transferencia recibida", "transferencia de", "transferencia a", "transferencia",
        "transf de", "transf a", "transf", "trf", "trans",
        "bizum enviado a", "bizum recibido de", "bizum a favor de", "bizum de", "bizum a", "bizum",
        "liquidacion de", "liquidacion", "devolucion de", "devolucion compra", "devolucion", "anulacion de", "anulacion",
        "abono de", "abono", "ingreso de", "ingreso", "reintegro", "disposicion",
        "tarjeta", "tarj", "contactless", "apple pay", "google pay", "samsung pay", "visa", "mastercard", "maestro",
        "card transaction", "card payment", "kartenzahlung", "lastschrift", "paypal", "sumup", "zettle", "izettle", "sq",
        "op", "operacion", "en", "e.s", "estacion de servicio", "estacion servicio",
    ).map { it.split(' ') }.sortedByDescending { it.size }

    /** Palabras de enlace y de relleno de los bancos que nunca son el comercio por sí solas. */
    private val RELLENO = setOf(
        "de", "del", "el", "la", "los", "las", "en", "a", "al", "y", "e", "con", "por", "para", "ref", "referencia", "num",
        "numero", "n", "no", "nº", "fecha", "fec", "concepto", "tarj", "tarjeta", "card", "pos", "tpv", "op", "oper",
    )

    /**
     * Lo que los bancos ponen detrás de «Transferencia» para decir de qué clase es: «Transferencia Interna» (Ibercaja se
     * lo pone a todo), «enviada», «emitida», «inmediata», «SEPA»… No nombra a nadie: no es un comercio ni una palabra
     * clave que se pueda aprender.
     */
    val CLASES_DE_OPERACION: Set<String> = setOf(
        "interna", "internas", "interno", "externa", "externas", "enviada", "enviadas", "enviado", "emitida", "emitidas",
        "emitido", "recibida", "recibidas", "recibido", "inmediata", "inmediatas", "instantanea", "nacional", "nacionales",
        "internacional", "internacionales", "periodica", "periodicas", "ordinaria", "ordinarias", "urgente", "sepa",
        "ordenada",
    )

    /** Palabras de los bancos que dicen qué operación es y no quién cobra: solas no son un comercio. */
    private val GENERICAS = setOf(
        "compra", "compras", "pago", "pagos", "recibo", "recibos", "adeudo", "cargo", "abono", "ingreso", "transferencia",
        "transf", "traspaso", "bizum", "devolucion", "anulacion", "liquidacion", "reintegro", "retirada", "efectivo",
        "cajero", "operacion", "movimiento", "domiciliacion", "tarjeta", "traspasos", "transferencias", "favor", "cuenta",
    ) + CLASES_DE_OPERACION

    /** Formas de sociedad. */
    private val SOCIEDADES = setOf(
        "sa", "s.a", "s.a.", "sl", "s.l", "s.l.", "slu", "s.l.u", "sau", "s.a.u", "s.coop", "coop", "sociedad",
        "limitada", "anonima", "sarl", "s.a.r.l", "inc", "ltd", "llc", "gmbh", "bv", "b.v", "ag", "s.p.a", "cb", "c.b",
        "scp", "s.c.p", "sll", "s.l.l", "slne", "unipersonal", "s.c", "sc",
    )

    /** Lo que algunos bancos ponen detrás del comercio y no lo nombra. */
    private val DETRAS = setOf("bill", "help", "payments", "pagos", "payment", "online", "web", "app", "tienda")

    /** Países, en sus códigos y en palabra: solo se quitan si van en mayúsculas («ES», no «es»). */
    private val PAISES = setOf(
        "es", "esp", "spain", "espana", "de", "deu", "ie", "irl", "nl", "lu", "lux", "gb", "us", "usa", "fr", "pt", "it",
        "be", "eu",
    )

    /** Capitales de provincia, ciudades grandes y comunidades: se quitan del final de un comercio. */
    private val CIUDADES = setOf(
        "madrid", "barcelona", "valencia", "sevilla", "zaragoza", "malaga", "murcia", "palma", "bilbao", "alicante",
        "alacant", "cordoba", "valladolid", "vigo", "gijon", "hospitalet", "vitoria", "gasteiz", "coruna", "granada",
        "elche", "elx", "oviedo", "badalona", "cartagena", "terrassa", "jerez", "sabadell", "mostoles", "pamplona",
        "iruna", "almeria", "fuenlabrada", "leganes", "donostia", "getafe", "burgos", "albacete", "santander",
        "castellon", "alcorcon", "logrono", "badajoz", "salamanca", "huelva", "marbella", "lleida", "lerida", "tarragona",
        "leon", "cadiz", "jaen", "ourense", "orense", "girona", "gerona", "lugo", "caceres", "melilla", "ceuta",
        "guadalajara", "toledo", "pontevedra", "palencia", "zamora", "avila", "cuenca", "huesca", "segovia", "soria",
        "teruel", "ibiza", "eivissa", "benidorm", "torrejon", "alcobendas", "pozuelo", "majadahonda", "mataro", "reus",
        "utebo", "calatayud", "ejea", "monzon", "barbastro", "jaca", "alcaniz", "fraga", "tudela", "torrevieja",
        "gandia", "sagunto", "alcira", "alzira", "ponferrada", "ferrol", "santiago", "compostela", "aviles", "algeciras",
        "estepona", "fuengirola", "benalmadena", "mijas", "manresa", "granollers", "rubi", "castelldefels", "sitges",
        "aragon", "cataluna", "catalunya", "andalucia", "galicia", "asturias", "cantabria", "navarra", "rioja",
        "extremadura", "canarias", "baleares", "euskadi",
    )

    /** Ciudades de dos o tres palabras, ya normalizadas. */
    private val CIUDADES_DOBLES: List<List<String>> = listOf(
        "las palmas", "santa cruz", "san sebastian", "ciudad real", "a coruna", "la coruna", "las rozas", "sant cugat",
        "san cugat", "alcala de henares", "rivas vaciamadrid", "palma de mallorca", "vilanova i la geltru",
        "villanueva de gallego", "cuarte de huerva", "la muela", "el puerto", "puerto de santa maria", "dos hermanas",
        "torrejon de ardoz", "san fernando", "el ejido", "santiago de compostela",
    ).map { it.split(' ') }.sortedByDescending { it.size }
}
