package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.cartera.Isin
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.inversiones.ConceptoInversion
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Lee una notificación de Trade Republic o de Google Wallet: qué ha pasado, cuánto y dónde. No se conocen los textos
 * exactos que usa Trade Republic, así que se prevén los razonables en español, inglés y alemán, con importes escritos a
 * la española («12,50 €», «-12,50 €», «12,50 EUR») o a la inglesa («€12.50»):
 *
 * - «Has pagado 12,50 € en MERCADONA», «Pago con tarjeta · MERCADONA · -12,50 €», «Du hast 12,50 € bei REWE bezahlt»,
 *   «You paid €12.50 at Tesco»;
 * - «Devolución de 12,50 € de ZARA», «Refund of €12.50 from Amazon», «Erstattung: 12,50 € von Zalando»;
 * - «Tu plan de inversión se ha ejecutado: 25,00 € en iShares Core MSCI World», «Sparplan ausgeführt: 25,00 € in …»;
 * - «Orden de compra ejecutada: 3 participaciones de Vanguard FTSE All-World a 105,20 €», «Kauforder ausgeführt …».
 *
 * Funciona con [REGLAS] ordenadas: gana la primera cuyo texto encaja (sin mayúsculas ni tildes). Para entender un
 * formato nuevo basta con añadir sus palabras a la regla de su tipo, o una regla nueva en su sitio. Antes que ninguna,
 * lo que dice que no ha pasado nada ([NO_PASO]: un pago rechazado, una orden cancelada) se ignora; y si nada encaja, lo
 * que avisa sin mover dinero ([AVISOS]: alertas de precio, noticias, documentos) también. Lo demás con un importe se
 * queda «sin entender», con su texto, para añadir su formato.
 *
 * Es una función pura: no guarda nada ni sabe de Android.
 */
object LectorNotificaciones {

    /** Una regla: si el texto normalizado encaja con [patron] (y con [ademas], si la lleva), es de [tipo]. */
    class Regla(val tipo: TipoNotificacion, patron: String, val ademas: ((String) -> Boolean)? = null) {
        val patron = Regex(patron)
        fun encaja(normal: String): Boolean = patron.containsMatchIn(normal) && ademas?.invoke(normal) != false
    }

    private val VALORES = Regex("participacion|accion|titulo|\\bshares?\\b|\\bstk\\b|\\bstuck|anteil|\\bisin\\b|[a-z]{2}[a-z0-9]{9}\\d")

    /** Las reglas, de la más concreta a la más general. El orden importa: gana la primera. */
    val REGLAS: List<Regla> = listOf(
        Regla(TipoNotificacion.SAVEBACK, "saveback"),
        Regla(TipoNotificacion.REDONDEO, "redondeo|round ?-?ups?\\b|aufrund|aufgerundet"),
        Regla(
            TipoNotificacion.DEVOLUCION,
            "devolucion|devuelt|devolvi|reembols|\\brefund|erstattung|erstattet|ruckbuchung|anulacion de (la |una )?compra|abono de (la |una )?compra",
        ),
        Regla(TipoNotificacion.RETIRADA, "retirada|retiraste|has retirado|sacaste|has sacado|reintegro|cajero|\\batm\\b|cash withdrawal|withdrew|withdrawal|bargeld|abhebung|geldautomat"),
        Regla(TipoNotificacion.PLAN, "plan de inversion|plan de ahorro|savings ?plan|sparplan|plan d.investissement|piano di accumulo"),
        Regla(
            TipoNotificacion.VENTA,
            "orden de venta|venta ejecutada|venta de valores|has vendido|\\bvendiste|\\bsell order|\\bsold\\b|verkauf|verkauft",
        ),
        Regla(
            TipoNotificacion.COMPRA,
            "orden de compra|compra ejecutada|compra de valores|wertpapierkauf|kauforder|\\bbuy order|\\bkauf\\b|limit ?order|market ?order|" +
                "orden (limitada|de mercado)",
        ),
        // «Has comprado» o «gekauft» solo son una orden si hablan de participaciones o de un valor; si no, es un pago.
        Regla(TipoNotificacion.COMPRA, "has comprado|\\bcompraste|\\bbought\\b|gekauft", ademas = { VALORES.containsMatchIn(it) }),
        Regla(TipoNotificacion.DIVIDENDO, "dividend|ausschuttung"),
        Regla(TipoNotificacion.INTERESES, "intereses|\\binteres\\b|\\binterest\\b|zinsen|zinszahlung"),
        Regla(
            TipoNotificacion.PAGO,
            "pago con (la )?tarjeta|compra con (la )?tarjeta|card payment|card transaction|kartenzahlung|kartenumsatz|" +
                "has pagado|\\bpagado|\\bpagaste|you paid|you spent|\\bpaid\\b|bezahlt|zahlung bei|\\bpago en\\b|\\bpago de\\b|" +
                "\\bcompra en\\b|has gastado|\\bgastado|\\bgastaste|\\bcompraste|payment (at|to)|purchase at|einkauf bei|\\bhas comprado",
        ),
        Regla(
            TipoNotificacion.ENVIO,
            "transferencia enviada|has enviado|\\benviaste|enviado a|you sent|sent to|uberweisung an|gesendet|uberwiesen|transferencia a\\b|bizum enviado",
        ),
        Regla(
            TipoNotificacion.INGRESO,
            "has recibido|recibid|\\brecibiste|transferencia recibida|\\bingreso|\\babono|deposito|you received|received|\\bdeposit|top ?-?up|" +
                "erhalten|eingang|eingegangen|gutschrift|einzahlung|bizum recibido",
        ),
    )

    /** Lo que dice que un Saveback ya se ha invertido («Tu Saveback de 1,23 € se ha invertido», «… was invested»). */
    private val SAVEBACK_INVERTIDO = Regex("invertid|invertimos|ejecutad|\\binvested|\\bexecuted|investiert|ausgefuhrt|angelegt")

    /** Lo que dice que se invertirá más adelante: aún no es una compra. */
    private val SAVEBACK_FUTURO = Regex("invertira|ejecutara|will be|\\bwird\\b|proxim|\\bnext\\b|\\bsoon\\b|\\bbald\\b")

    /** Lo que dice que no ha pasado: no se guarda nada. */
    private val NO_PASO = Regex(
        "rechazad|denegad|cancelad|caducad|expirad|fallid|no se ha podido|no se pudo|\\bdeclined|\\brejected|cancell?ed|\\bexpired|" +
            "\\bfailed|abgelehnt|storniert|verfallen|fehlgeschlagen|nicht ausgefuhrt|insuficiente|insufficient|nicht gedeckt",
    )

    /** Lo que avisa sin mover dinero: si ninguna regla encaja, no se guarda nada. */
    private val AVISOS = Regex(
        "alerta|\\balert|kursalarm|preisalarm|ha subido|ha bajado|sube un|baja un|gestiegen|gefallen|rentabilidad|cotiza|" +
            "noticia|\\bnews\\b|informe|documento|dokument|\\breport\\b|codigo|verificacion|\\bcode\\b|iniciar sesion|\\blogin\\b|" +
            "anmeld|dispositivo|\\bdevice\\b|actualiza|update|aktualis|precio objetivo|limit erreicht",
    )

    /**
     * Lee la notificación de [fuente] con [titulo] y [texto]. El texto de una notificación «sin entender» es el título y
     * el texto juntos, con « · » entre ellos.
     */
    fun leer(fuente: FuenteNotificacion, titulo: String?, texto: String?): Lectura {
        val partes = listOfNotNull(titulo, texto).map { ImportesEnTexto.limpiar(it).replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }.distinct()
        if (partes.isEmpty()) return Lectura.Ignorada
        val completo = partes.joinToString(" · ")
        val normal = Texto.normalizar(completo)
        if (NO_PASO.containsMatchIn(normal)) return Lectura.Ignorada
        if (fuente == FuenteNotificacion.GOOGLE_WALLET && deOtroBanco(normal)) return Lectura.Ignorada
        val importes = ImportesEnTexto.leer(completo)
        val porReglas = REGLAS.firstOrNull { it.encaja(normal) }?.tipo
        // En Google Wallet, un importe con el comercio de título es un pago aunque no lo diga (o una devolución, con un +).
        val tipo = porReglas ?: when {
            importes.isEmpty() -> null
            fuente == FuenteNotificacion.GOOGLE_WALLET && !AVISOS.containsMatchIn(normal) ->
                if (importes.first().signo > 0) TipoNotificacion.DEVOLUCION else TipoNotificacion.PAGO
            // Un importe con su signo y un comercio separado por « · » («MERCADONA · -12,50 €»).
            importes.first().signo != 0 && !AVISOS.containsMatchIn(normal) && comercioPorPartes(partes) != null ->
                if (importes.first().signo < 0) TipoNotificacion.PAGO else TipoNotificacion.DEVOLUCION
            else -> null
        }
        if (tipo == null) {
            return if (importes.isEmpty() || AVISOS.containsMatchIn(normal)) Lectura.Ignorada else Lectura.SinEntender(completo)
        }
        if (tipo == TipoNotificacion.SAVEBACK) {
            // El Saveback no mueve dinero de la cuenta: no se empareja con nada. Solo cuenta el que dice que ya se ha
            // invertido, que la cartera puede apuntar como compra (`SavebackYRedondeos`); el que se acumula o se invertirá
            // más adelante no es aún una compra y se ignora.
            if (!SAVEBACK_INVERTIDO.containsMatchIn(normal) || SAVEBACK_FUTURO.containsMatchIn(normal)) return Lectura.Ignorada
            val importe = importes.firstOrNull() ?: return Lectura.Ignorada
            return Lectura.Entendida(NotificacionLeida(fuente, tipo, importe.importe, importe.moneda, null))
        }
        return when (tipo) {
            TipoNotificacion.PLAN, TipoNotificacion.COMPRA, TipoNotificacion.VENTA, TipoNotificacion.REDONDEO,
            TipoNotificacion.DIVIDENDO -> deValores(fuente, tipo, completo, partes, importes)
            else -> deDinero(fuente, tipo, completo, partes, importes)
        } ?: Lectura.SinEntender(completo)
    }

    /**
     * Bancos cuyas tarjetas pueden ir en Google Wallet junto a la de Trade Republic. Una notificación de Google Wallet que
     * nombra una de ellas (y no a Trade Republic) es de otra tarjeta y se ignora. Si no nombra ninguna, no se sabe de qué
     * tarjeta es: se guarda, y solo se usa si encaja con un movimiento sin texto de Trade Republic.
     */
    val OTROS_BANCOS: List<String> = listOf(
        "ibercaja", "bbva", "santander", "caixabank", "caixa", "ing", "revolut", "n26", "sabadell", "bankinter", "openbank",
        "unicaja", "kutxabank", "kutxa", "abanca", "cajamar", "evo", "imagin", "wise", "paypal", "myinvestor", "bunq", "vivid",
        "deutsche bank", "sparkasse", "volksbank", "commerzbank", "dkb", "comdirect", "c24", "lydia", "cajasur", "laboral kutxa",
        "ruralvia", "caja rural", "bancamarch", "banca march", "pibank", "hello bank", "wizink", "carrefour pass", "cetelem",
    )

    /** Si el texto (normalizado) nombra la tarjeta de otro banco y no la de Trade Republic. */
    internal fun deOtroBanco(normal: String): Boolean =
        !normal.contains("trade republic") && OTROS_BANCOS.any { Texto.contiene(normal, it, completa = true) }

    // ---- Pagos, devoluciones, transferencias, retiradas e intereses ----

    private fun deDinero(
        fuente: FuenteNotificacion,
        tipo: TipoNotificacion,
        completo: String,
        partes: List<String>,
        importes: List<ImportesEnTexto.Importe>,
    ): Lectura? {
        // Si dice el importe en dos monedas («10,00 $ (9,20 €)»), vale el de euros, que es el que sale de la cuenta.
        val importe = importes.firstOrNull { it.moneda == EUROS } ?: importes.firstOrNull() ?: return null
        // Un pago con un + delante es lo que vuelve; una devolución con un - delante, no se sabe qué es.
        val tipoFinal = when {
            tipo == TipoNotificacion.PAGO && importe.signo > 0 -> TipoNotificacion.DEVOLUCION
            tipo.signo > 0 && importe.signo < 0 -> return null
            else -> tipo
        }
        val comercio = if (tipoFinal == TipoNotificacion.INTERESES) {
            null
        } else {
            importes.firstNotNullOfOrNull { comercioTrasImporte(completo, it) } ?: comercioDelante(completo, importes.first())
                ?: comercioPorPartes(partes)
        }
        return Lectura.Entendida(NotificacionLeida(fuente, tipoFinal, importe.importe, importe.moneda, comercio))
    }

    // Lo que va detrás del importe: «… 12,50 € en MERCADONA», «… €12.50 at Tesco», «… 12,50 € bei REWE bezahlt».
    private val TRAS_IMPORTE = Regex(
        "^\\s*\\)?\\s*(?:(?:con tu tarjeta|con la tarjeta|with your card|mit deiner karte)\\s+)?" +
            "(?:en|en el|en la|a|al|at|bei|in|to|an|de|del|from|von|por|para|desde)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )

    // Lo que va delante: «Has pagado en MERCADONA 12,50 €», «Pago en MERCADONA por 12,50 €».
    private val ANTES_DEL_IMPORTE = Regex("\\b(?:en|at|bei|a|to|de|from|von)\\s+(.+?)\\s+(?:por\\s+|for\\s+|über\\s+|de\\s+)?$", RegexOption.IGNORE_CASE)

    /** Donde acaba el nombre de un comercio: lo que viene después ya no es su nombre. */
    private val FIN_COMERCIO = Regex(
        "\\s+(?:con (?:tu |la )?(?:tarjeta|visa|mastercard|google pay|apple pay)|with (?:your )?(?:card|visa|mastercard)|mit (?:deiner )?karte|" +
            "bezahlt|gezahlt|erhalten|gesendet|uberwiesen|überwiesen|ausgegeben|ha sido|se ha|was\\b|has been|wurde|el d[ií]a|on\\b|am\\b|um\\b|a las|" +
            "por (?:un )?importe|for (?:an )?amount)|\\s*[·•|(\\n]|\\s+-\\s+|[.!:;,]\\s|[.!:;,]$|\\s*$",
        RegexOption.IGNORE_CASE,
    )

    private fun comercioTrasImporte(texto: String, importe: ImportesEnTexto.Importe): String? {
        val resto = ImportesEnTexto.limpiar(texto).substring(importe.rango.last + 1)
        val m = TRAS_IMPORTE.find(resto) ?: return null
        return limpiarComercio(cortar(m.groupValues[1]))
    }

    private fun comercioDelante(texto: String, importe: ImportesEnTexto.Importe): String? {
        val antes = ImportesEnTexto.limpiar(texto).substring(0, importe.rango.first)
        // Solo dentro de la misma frase: lo de antes de un « · » es otra parte.
        val frase = antes.split('·', '|', '•', '\n').last()
        val m = ANTES_DEL_IMPORTE.find(frase) ?: return null
        return limpiarComercio(m.groupValues[1])
    }

    /** El nombre hasta donde acaba ([FIN_COMERCIO]). */
    private fun cortar(texto: String): String {
        val fin = FIN_COMERCIO.find(texto)?.range?.first ?: texto.length
        return texto.substring(0, fin)
    }

    /**
     * El comercio de una notificación hecha de partes («Pago con tarjeta · MERCADONA · -12,50 €», o el título «MERCADONA»
     * con el texto «12,50 € con Visa ••1234»): la primera parte que no es el importe, una etiqueta, una fecha ni una tarjeta.
     */
    private fun comercioPorPartes(partes: List<String>): String? =
        partes.asSequence()
            .flatMap { it.split(Regex("\\s*[·•|\\n]\\s*|\\s+-\\s+")).asSequence() }
            .map { it.trim() }
            .filter { it.isNotEmpty() && ImportesEnTexto.leer(it).isEmpty() }
            .map { parte -> TRAS_ETIQUETA.find(parte)?.groupValues?.get(1) ?: parte }
            .filterNot { esEtiqueta(it) }
            .mapNotNull { limpiarComercio(cortar(it)) }
            .firstOrNull { it.split(' ').size <= 6 }

    // «Kartenzahlung bei REWE», «Pago con tarjeta en MERCADONA»: lo que va tras la etiqueta.
    private val TRAS_ETIQUETA = Regex(
        "^(?:pago con (?:la )?tarjeta|compra con (?:la )?tarjeta|kartenzahlung|card payment|pago|compra|zahlung|payment|purchase|" +
            "devoluci[oó]n|reembolso|refund|erstattung)\\s+(?:en|at|bei|in|a|de|from|von)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )

    /** Lo que pone una app delante o alrededor del comercio, y no es el comercio. */
    private val ETIQUETAS = setOf(
        "trade republic", "traderepublic", "google wallet", "google pay", "wallet", "pago con tarjeta", "pago", "compra",
        "compra con tarjeta", "pago con la tarjeta", "card payment", "payment", "card transaction", "transaction", "kartenzahlung",
        "zahlung", "devolucion", "reembolso", "refund", "erstattung", "transaccion", "movimiento", "nuevo movimiento",
        "has pagado", "you paid", "tarjeta", "card", "karte", "visa", "mastercard", "debit", "debito", "credito", "ingreso",
        "transferencia", "transferencia recibida", "transferencia enviada", "retirada de efectivo", "cajero", "hoy", "ahora",
        "today", "now", "heute", "jetzt",
    )

    private fun esEtiqueta(parte: String): Boolean {
        val normal = Texto.normalizar(parte).trim(' ', '.', ':', '!')
        return normal in ETIQUETAS || TARJETA.containsMatchIn(normal) || HORA_O_FECHA.matches(normal) ||
            REGLAS.any { it.tipo != TipoNotificacion.PAGO && it.encaja(normal) && normal.split(' ').size > 2 } ||
            FRASE.containsMatchIn(normal)
    }

    private val TARJETA = Regex("[•*·x]{2,}\\s*\\d{2,4}|\\b(?:visa|mastercard|maestro|amex)\\b.*\\d{4}|terminada en|ending in|endet auf")
    private val HORA_O_FECHA = Regex("[\\d:/.\\- ]+(?:h|hrs|uhr)?")
    private val FRASE = Regex("^(?:has |you |du |tu |your |dein |se ha |el pago|la compra)")

    /** Sin comillas, signos ni espacios de más alrededor; null si no parece un nombre. */
    private fun limpiarComercio(texto: String): String? {
        val limpio = texto.replace(Regex("\\s+"), " ")
            .trim(' ', '.', ',', ';', ':', '!', '¡', '"', '\'', '«', '»', '“', '”', '-', '·')
        return limpio.takeIf { it.length in 2..MAX_COMERCIO && it.any(Char::isLetter) }
    }

    // ---- Planes, órdenes, redondeos y dividendos ----

    private val ISIN = Regex("(?<![A-Z0-9])[A-Z]{2}[A-Z0-9]{9}[0-9](?![A-Z0-9])")
    private val TOTAL = Regex("\\b(?:total|importe|betrag|gesamt|amount|summe|por valor de|im wert von)\\b\\s*:?\\s*$", RegexOption.IGNORE_CASE)

    // El nombre de un valor: «3 participaciones de Vanguard FTSE All-World a 105,20 €», «3 Stk. Apple zu 180 €».
    private val NOMBRE_ORDEN = Regex(
        "\\d[\\d.,]*\\s*(?:participaciones|participación|acciones|acción|títulos|titulos|shares?|stk\\.?|stück|stueck|anteile|x)\\s+" +
            "(?:de |del |of |von |en |in )?(.+?)\\s+(?:a|at|zu|@|por|for|für|je)\\s",
        RegexOption.IGNORE_CASE,
    )

    // «… plan for iShares Core MSCI World was executed», «… plan de inversión en iShares … se ha ejecutado».
    private val NOMBRE_PLAN = Regex(
        "(?:plan|sparplan)\\s+(?:de inversión\\s+|de inversion\\s+|de ahorro\\s+)?(?:for|für|fur|para|en|in|de|of)\\s+" +
            // «Plan de inversión ejecutado»: el «de» es el del plan, no el del valor.
            "(?!inversi[oó]n\\b|ahorro\\b)(.+?)" +
            "(?:\\s+(?:was|has|wurde|ist|se ha|ha sido|executed|ejecutado|ausgeführt)\\b|[:(·|]|$)",
        RegexOption.IGNORE_CASE,
    )

    private fun deValores(
        fuente: FuenteNotificacion,
        tipo: TipoNotificacion,
        completo: String,
        partes: List<String>,
        importes: List<ImportesEnTexto.Importe>,
    ): Lectura? {
        if (importes.isEmpty()) return null
        val isin = ISIN.findAll(completo.uppercase()).map { it.value }.filter(Isin::esValido).distinct().singleOrNull()
        val cifras = ConceptoInversion.leer(completo, null)
        val participaciones = cifras.participaciones
        val precio = cifras.precio
        val limpio = ImportesEnTexto.limpiar(completo)
        // El importe: el que dice que es el total; si no, el que no es el precio; si solo está el precio, lo que suman.
        val total = importes.firstOrNull { TOTAL.containsMatchIn(limpio.substring(0, it.rango.first)) }
        val noPrecio = importes.firstOrNull { precio == null || it.importe.aEuros().compareTo(precio.setScale(2, RoundingMode.HALF_UP)) != 0 }
        val importe = total?.importe ?: noPrecio?.importe ?: if (participaciones != null && precio != null) {
            Dinero.deEuros(participaciones.multiply(precio))
        } else {
            importes.first().importe
        }
        val moneda = (total ?: noPrecio ?: importes.first()).moneda
        val nombre = nombreDeValor(tipo, limpio, importes, partes)?.let { quitarIsin(it) }
        return Lectura.Entendida(
            NotificacionLeida(fuente, tipo, importe, moneda, nombre, isin, participaciones, precio),
        )
    }

    private fun nombreDeValor(tipo: TipoNotificacion, texto: String, importes: List<ImportesEnTexto.Importe>, partes: List<String>): String? {
        if (tipo == TipoNotificacion.COMPRA || tipo == TipoNotificacion.VENTA) {
            NOMBRE_ORDEN.find(texto)?.let { m -> limpiarComercio(m.groupValues[1])?.let { return it } }
        }
        // Detrás del importe: «… 25,00 € en iShares Core MSCI World».
        importes.forEach { imp -> comercioTrasImporte(texto, imp)?.takeIf(::pareceValor)?.let { return it } }
        NOMBRE_PLAN.find(texto)?.let { m -> limpiarComercio(cortar(m.groupValues[1]))?.takeIf(::pareceValor)?.let { return it } }
        // Tras el ISIN: «Sparplan IE00B4L5Y983 iShares Core MSCI World».
        ConceptoInversion.leer(texto, null).nombre?.let { nombre ->
            limpiarComercio(cortar(nombre.split(Regex("\\s[\\d+-]")).first()))?.takeIf(::pareceValor)?.let { return it }
        }
        return comercioPorPartes(partes)?.takeIf(::pareceValor)
    }

    /** Un nombre de valor tiene letras y no es una palabra de las notificaciones («tu plan», «participaciones»). */
    private fun pareceValor(nombre: String): Boolean {
        val normal = Texto.normalizar(nombre)
        return normal.count(Char::isLetter) >= 3 && !normal.startsWith("tu ") && !normal.startsWith("your ") &&
            normal !in PALABRAS_DE_AVISO &&
            REGLAS.none { it.tipo != TipoNotificacion.PAGO && it.encaja(normal) }
    }

    /** Palabras sueltas de las notificaciones que nunca son el nombre de un valor. */
    private val PALABRAS_DE_AVISO = setOf("inversion", "inversiones", "ahorro", "plan", "ejecutado", "ejecutada", "savings plan", "sparplan")

    private fun quitarIsin(nombre: String): String? =
        limpiarComercio(nombre.replace(ISIN, " ").replace(Regex("\\(\\s*\\)"), " ").replace(Regex("\\s+"), " "))

    private const val EUROS = "EUR"

    /** Lo más largo que se guarda de un comercio o del nombre de un valor. */
    const val MAX_COMERCIO = 60

    /** Una cantidad de participaciones o un precio a texto, como lo escribe la app (`0,270833`, `105,2`). */
    internal fun cifraATexto(cifra: BigDecimal): String = cifra.stripTrailingZeros().toPlainString().replace('.', ',')
}
