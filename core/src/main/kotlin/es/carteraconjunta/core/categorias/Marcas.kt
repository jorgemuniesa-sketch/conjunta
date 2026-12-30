package es.carteraconjunta.core.categorias

/**
 * El nombre por el que se conoce a quien pasa un recibo: «ENERGIA IBERDROLA CLIENTES S A» es Iberdrola, «ADEUDO RECIBO VODAFONE
 * ESPANA SAU 1234567», Vodafone y «TELEFONICA DE ESPANA», Telefónica. Solo de compañías que cobran cada mes (luz, teléfono,
 * seguros, suscripciones), que firman con su nombre de sociedad.
 *
 * Es prudente: solo acorta si, quitando la marca, lo que queda no dice nada (la sociedad, el país, «recibo», «clientes», una
 * referencia). Lo que distingue un recibo de otro de la misma compañía se queda («Endesa Luz», «Mapfre Hogar»), y con
 * cualquier otra palabra el texto se deja como está («Repsol E.S. Via Hispanidad» es una gasolinera; «Transferencia a
 * Endesa», una transferencia).
 *
 * Solo cambia cómo se ve: las categorías, las reglas y las series siguen usando el texto del banco.
 */
object Marcas {

    /** El nombre de la compañía de [texto], o null si no es solo el de una de las conocidas. */
    fun de(texto: String): String? {
        val palabras = Texto.normalizar(texto).split(NO_ES_LETRA).filter { it.isNotEmpty() }
        if (palabras.isEmpty()) return null
        val (marca, inicio) = MARCAS.firstNotNullOfOrNull { m -> m.donde(palabras)?.let { m to it } } ?: return null
        val resto = palabras.subList(0, inicio) + palabras.subList(inicio + marca.palabras.size, palabras.size)
        // La marca puede repetirse («IBERDROLA CLIENTES IBERDROLA»): la segunda vez tampoco dice nada.
        val queda = resto.filter { it !in marca.palabras && it !in NO_DICE_NADA && !esReferencia(it) }
        val distingue = queda.distinct()
        if (distingue.any { it !in DISTINGUE }) return null
        return (listOf(marca.nombre) + distingue.map { DISTINGUE.getValue(it) }).joinToString(" ")
    }

    private class Marca(val nombre: String, val palabras: List<String>) {
        /** Desde qué palabra está la marca, entera y seguida. */
        fun donde(texto: List<String>): Int? =
            (0..texto.size - palabras.size).firstOrNull { i -> texto.subList(i, i + palabras.size) == palabras }
    }

    /** Un número de contrato, una fecha o una tarjeta tapada. */
    private fun esReferencia(p: String): Boolean = p.any(Char::isDigit) || TAPADA.matches(p)

    private val NO_ES_LETRA = Regex("[^a-z0-9]+")
    private val TAPADA = Regex("x{3,}")

    /** Lo que ponen el banco o la sociedad alrededor de la marca. */
    private val NO_DICE_NADA: Set<String> = (
        "adeudo recibo recibos factura facturas directo sepa domiciliacion compra compras tarj tarjeta pago pagos cargo movil en internet " +
            "a de del la el los las y e con por para ref " +
            "s l u n v b sa sl sau slu sll ag ab bv nv se spa inc ltd llc gmbh sarl sas plc cia compania sociedad anonima limitada sucursal " +
            "espana spain espagne iberia iberica europe europa international internacional global group grupo holding corporacion " +
            "energia energias electrica electricidad comercializadora comercial clientes cliente distribucion suministro suministros " +
            "telecom telecomunicaciones comunicaciones telefonia telefonos seguros reaseguros seguro aseguradora asegurador generales " +
            "servicios digital online com es eu net www http https bill help subscription suscripcion entertainment streaming"
        ).split(' ').toSet()

    /** Lo que distingue dos recibos de la misma compañía, como se escribe. */
    private val DISTINGUE: Map<String, String> = mapOf(
        "luz" to "Luz", "gas" to "Gas", "agua" to "Agua", "fibra" to "Fibra", "fijo" to "Fijo", "hogar" to "Hogar", "auto" to "Auto",
        "coche" to "Coche", "moto" to "Moto", "vida" to "Vida", "salud" to "Salud", "dental" to "Dental", "decesos" to "Decesos",
        "mascotas" to "Mascotas", "viaje" to "Viaje", "familiar" to "Familiar", "premium" to "Premium", "music" to "Music", "tv" to "TV",
    )

    /** Las compañías, como se escriben. Las de varias palabras, antes: «HBO Max» no es solo «HBO». */
    private val MARCAS: List<Marca> = listOf(
        // Luz, gas y agua.
        "Endesa", "Iberdrola", "Naturgy", "Repsol", "TotalEnergies", "Holaluz", "Octopus Energy", "EDP", "Viesgo", "Curenergía", "Energía XXI",
        "Plenitude", "Aqualia", "Canal de Isabel II",
        // Teléfono e internet.
        "Movistar", "Telefónica", "Vodafone", "Orange", "MásMóvil", "Yoigo", "Digi", "Pepephone", "Lowi", "Simyo", "O2", "Jazztel", "Finetwork",
        "Euskaltel", "Avatel",
        // Seguros.
        "Mapfre", "Mutua Madrileña", "Allianz", "AXA", "Generali", "Línea Directa", "Sanitas", "Adeslas", "DKV", "Asisa", "Caser", "Ocaso",
        "Santalucía", "Reale", "Zurich", "Pelayo", "Verti", "Catalana Occidente", "Occident",
        // Suscripciones.
        "Netflix", "Spotify", "HBO Max", "HBO", "Disney Plus", "Amazon Prime", "DAZN", "Filmin", "YouTube", "Google One", "iCloud", "Dropbox",
        "Securitas Direct", "Prosegur", "Basic-Fit", "VivaGym",
    ).map { nombre -> Marca(nombre, Texto.normalizar(nombre).split(NO_ES_LETRA)) }.sortedByDescending { it.palabras.size }
}
