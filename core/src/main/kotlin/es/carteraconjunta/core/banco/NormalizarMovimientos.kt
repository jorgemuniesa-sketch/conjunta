package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.security.MessageDigest
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

/** Convierte los movimientos de Enable Banking en [Movimiento] según *Movimientos de los bancos* (docs/PLAN.md). */
object NormalizarMovimientos {

    /**
     * Normaliza una descarga completa (todas las páginas juntas, en el orden en que llegaron).
     * Descarta los no contabilizados y los que no traen ninguna fecha. Devuelve los movimientos sin categoría.
     *
     * El tipo de comercio ([mcc]) y el código de operación del banco ([CodigoBanco]) van aparte: no entran en el
     * identificador, así que un movimiento es el mismo los traiga el banco o no.
     */
    fun normalizar(cuentaId: String, transacciones: List<TransaccionBanco>): List<Movimiento> {
        val repeticiones = HashMap<String, Int>()
        return transacciones.mapNotNull { t ->
            if (t.status != "BOOK") return@mapNotNull null
            val fecha = fecha(t) ?: return@mapNotNull null
            val importe = importe(t)
            val nombre = limpiar(if (t.indicador == "DBIT") t.creditor?.name else t.debtor?.name)
            // El identificador se calcula siempre con el concepto y el nombre como se leían antes: si se calculara con
            // la descripción de ahora, los movimientos ya guardados volverían como nuevos y se duplicarían.
            val id = idEstable(t, fecha, importe, descripcion(t.concepto), nombre, repeticiones)
            val codigo = CodigoBanco.leer(t.codigoBanco)
            val descripcion = descripcionCompleta(t, codigo)
            val otraCuenta = cuentaDeLaOtraParte(t)
            Movimiento(
                cuentaId = cuentaId,
                id = id,
                fecha = fecha,
                importe = importe,
                descripcion = descripcion,
                contraparte = nombre ?: otraCuenta.takeIf { descripcion.isEmpty() },
                origen = OrigenMovimiento.BANCO,
                categoria = null,
                origenCategoria = null,
                parId = null,
                mcc = mcc(t.mcc),
                codigoBanco = codigo?.texto,
                cuentaOtraParte = otraCuenta,
            )
        }
    }

    /**
     * El tipo de comercio (MCC, ISO 18245) si son cuatro cifras. Como número pierde los ceros de delante, así que un
     * número de una a cuatro cifras se completa (`742` es `0742`, los veterinarios); un texto tiene que traer las
     * cuatro. `0000` no es ningún comercio. Cualquier otra cosa se ignora.
     */
    fun mcc(json: JsonElement?): String? {
        val valor = (json as? JsonPrimitive)?.takeIf { it !is JsonNull } ?: return null
        val texto = valor.content.trim()
        val mcc = when {
            valor.isString -> texto
            UNA_A_CUATRO_CIFRAS.matches(texto) -> texto.padStart(4, '0')
            else -> return null
        }
        return mcc.takeIf { CUATRO_CIFRAS.matches(it) && it != "0000" }
    }

    /** Positivo si entra (`CRDT`), negativo si sale (`DBIT`). Algunos bancos mandan el importe ya con signo: se ignora. */
    internal fun importe(t: TransaccionBanco): Dinero {
        val valor = try {
            BigDecimal(t.importe.amount.trim()).abs()
        } catch (e: NumberFormatException) {
            throw ErrorBanco.RespuestaNoValida("importe")
        }
        val absoluto = Dinero.deEuros(valor)
        return when (t.indicador) {
            "CRDT" -> absoluto
            "DBIT" -> -absoluto
            else -> throw ErrorBanco.RespuestaNoValida("credit_debit_indicator")
        }
    }

    /** Contabilización; si falta, valor; si falta, operación. */
    internal fun fecha(t: TransaccionBanco): LocalDate? =
        listOf(t.fechaContable, t.fechaValor, t.fechaOperacion).firstNotNullOfOrNull { texto ->
            texto?.takeIf { it.isNotBlank() }?.let {
                try {
                    LocalDate.parse(it.trim().take(10))
                } catch (e: DateTimeParseException) {
                    null
                }
            }
        }

    /**
     * El concepto (`remittance_information`) en una sola línea, con los espacios juntos, tal como se leía hasta la
     * versión 3: es lo que entra en el identificador de un movimiento sin `entry_reference` ([idEstable]) y no puede
     * cambiar nunca. Lo que se guarda y se enseña es [descripcionCompleta].
     */
    internal fun descripcion(lineas: List<String>): String =
        lineas.joinToString(" ") { it.trim() }.replace(ESPACIOS, " ").trim()

    /**
     * Todo el texto útil que da el banco, en una línea y sin repetir (ver *Movimientos de los bancos* en docs/PLAN.md):
     *
     * 1. El concepto (`remittance_information`), con sus líneas juntas como siempre. Las líneas repetidas se cuentan una
     *    vez, una línea sin ninguna letra (una referencia) se quita si hay otras con texto, y de los conceptos SEPA con
     *    etiquetas (`EREF+…`, `MREF+…`, `SVWZ+…`) solo queda lo que dice para qué es el pago y quién lo hace.
     * 2. Detrás, con « · », la nota del banco (`note`), si tiene letras y dice algo que el concepto no dice.
     * 3. Si no hay ninguna de las dos, la descripción de la operación (`bank_transaction_code.description`) si dice algo
     *    más que el tipo de operación: hay bancos que ponen ahí el comercio o el recibo («RECIBO IBERDROLA CLIENTES»).
     *    Una que solo dice qué operación es («Card transaction», «Compra de valores», «Abono de intereses») no se copia:
     *    ya se guarda aparte ([CodigoBanco]) y un movimiento sin texto tiene que seguir siéndolo, porque así se
     *    reconocen las ejecuciones de los planes de Trade Republic.
     *
     * Vacía si el banco no da ningún texto (Trade Republic).
     */
    fun descripcionCompleta(t: TransaccionBanco, codigo: CodigoBanco? = CodigoBanco.leer(t.codigoBanco)): String {
        val lineas = ArrayList<String>()
        for (linea in t.concepto.flatMap(::trozosDelConcepto)) {
            val normal = normalizada(linea)
            if (lineas.none { normalizada(it) == normal }) lineas += linea
        }
        val conLetras = lineas.filter { linea -> linea.any { it.isLetter() } }
        val concepto = (conLetras.ifEmpty { lineas }).joinToString(" ")
        // Una nota sin letras (un número) no dice nada que sirva.
        val nota = limpiar(textoDe(t.nota))?.takeIf { n -> n.any(Char::isLetter) && !normalizada(concepto).contains(normalizada(n)) }
        val texto = listOfNotNull(concepto.takeIf { it.isNotEmpty() }, nota).joinToString(SEPARADOR_TEXTOS)
        return texto.ifEmpty { codigo?.descripcion?.takeIf(::diceMasQueLaOperacion).orEmpty() }
    }

    /**
     * Si una descripción de la operación dice algo más que el tipo de operación: le queda alguna palabra de tres letras o
     * más que no es de las que usan los bancos para nombrar operaciones ([PALABRAS_DE_OPERACION]).
     */
    internal fun diceMasQueLaOperacion(descripcion: String): Boolean =
        PALABRA.findAll(Normalizer.normalize(descripcion, Normalizer.Form.NFD).replace(MARCAS, "").lowercase(Locale.ROOT))
            .map { it.value }
            .any { it.length >= 3 && it !in PALABRAS_DE_OPERACION }

    /**
     * Las partes útiles de una línea del concepto. Los conceptos SEPA de los bancos alemanes van con etiquetas: de ellas
     * quedan el para qué (`SVWZ+`) y el nombre de quien paga o cobra de verdad (`ABWA+`, `ABWE+`); las referencias,
     * mandatos e identificadores (`EREF+`, `MREF+`, `CRED+`, `KREF+`…) se quitan.
     */
    private fun trozosDelConcepto(linea: String): List<String> {
        val limpia = limpiar(linea) ?: return emptyList()
        val etiquetas = ETIQUETA_SEPA.findAll(limpia).toList()
        if (etiquetas.isEmpty()) return listOf(limpia)
        val antes = limpiar(limpia.substring(0, etiquetas.first().range.first))
        val utiles = etiquetas.mapIndexedNotNull { i, etiqueta ->
            val fin = etiquetas.getOrNull(i + 1)?.range?.first ?: limpia.length
            limpiar(limpia.substring(etiqueta.range.last + 1, fin)).takeIf { etiqueta.groupValues[1] in ETIQUETAS_UTILES }
        }
        return listOfNotNull(antes) + utiles
    }

    /**
     * La cuenta de la otra parte, para enseñarla si el banco no da ni su nombre ni ningún concepto: si sale dinero, la
     * del acreedor; si entra, la del deudor. Solo un IBAN, en grupos de cuatro (`ES91 2100 0418 4502 0005 1332`): otra
     * identificación (un número interno del banco) no dice nada a nadie. null si no viene o no es un IBAN.
     */
    fun cuentaDeLaOtraParte(t: TransaccionBanco): String? {
        val cuenta = (if (t.indicador == "DBIT") t.cuentaAcreedor else t.cuentaDeudor) as? JsonObject ?: return null
        return textoDe(cuenta["iban"])?.let(::iban)
    }

    /** Un IBAN en grupos de cuatro, o null si no lo parece. */
    internal fun iban(texto: String): String? {
        val junto = texto.filter { it.isLetterOrDigit() }.uppercase()
        if (!IBAN.matches(junto)) return null
        return junto.chunked(4).joinToString(" ")
    }

    private fun textoDe(json: JsonElement?): String? = (json as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun normalizada(texto: String): String = texto.lowercase().filter { it.isLetterOrDigit() }

    private fun limpiar(texto: String?): String? = texto?.replace(ESPACIOS, " ")?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Orden: `entry_reference` y, si no viene, un hash. Nunca `transaction_id`.
     *
     * La referencia de Enable Banking dice de `transaction_id` que "can not be used to uniquely identify transactions
     * and may change if the list of transactions is retrieved again" (con Trade Republic cambia en cada lectura y
     * duplicaba los movimientos), y de `entry_reference` que es "unique and immutable for accounts with the same
     * identification hashes". No es único entre cuentas distintas: la clave es (cuenta, id).
     *
     * El hash usa fecha, importe, descripción, contraparte y el número de repetición de esos mismos datos dentro
     * de la descarga, para que dos cafés iguales el mismo día sean dos movimientos. Los dos móviles calculan lo mismo.
     */
    internal fun idEstable(
        t: TransaccionBanco,
        fecha: LocalDate,
        importe: Dinero,
        descripcion: String,
        contraparte: String?,
        repeticiones: MutableMap<String, Int>,
    ): String {
        t.entryReference?.trim()?.takeIf { it.isNotEmpty() }?.let { return "er:$it" }
        val datos = listOf(fecha.toString(), importe.centimos.toString(), descripcion, contraparte.orEmpty())
            .joinToString(SEPARADOR)
        val n = repeticiones.merge(datos, 1, Int::plus)!!
        return idPorHash(fecha, importe, descripcion, contraparte, n)
    }

    /** Identificador de un movimiento sin `entry_reference`: el [n]-ésimo con esos datos en la descarga (desde 1). */
    fun idPorHash(fecha: LocalDate, importe: Dinero, descripcion: String, contraparte: String?, n: Int): String {
        val datos = listOf(fecha.toString(), importe.centimos.toString(), descripcion, contraparte.orEmpty())
            .joinToString(SEPARADOR)
        return "h:" + sha256(datos + SEPARADOR + n).take(32)
    }

    private fun sha256(texto: String): String =
        MessageDigest.getInstance("SHA-256").digest(texto.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private val ESPACIOS = Regex("\\s+")
    private val ETIQUETA_SEPA = Regex("\\b(EREF|KREF|MREF|CRED|DEBT|SVWZ|ABWA|ABWE|IBAN|BIC|COAM|OAMT|SQTP|PURP)\\+")
    private val ETIQUETAS_UTILES = setOf("SVWZ", "ABWA", "ABWE")
    private val IBAN = Regex("[A-Z]{2}[0-9]{2}[A-Z0-9]{8,30}")
    private const val SEPARADOR_TEXTOS = " · "
    private val PALABRA = Regex("[a-z]+")
    private val MARCAS = Regex("\\p{M}+")

    /** Palabras con las que los bancos nombran el tipo de operación, sin tildes, en español, inglés y alemán. */
    private val PALABRAS_DE_OPERACION = setOf(
        "compra", "compras", "venta", "ventas", "pago", "pagos", "cobro", "cobros", "recibo", "recibos", "adeudo",
        "adeudos", "cargo", "cargos", "abono", "abonos", "ingreso", "ingresos", "reintegro", "retirada", "efectivo",
        "cajero", "transferencia", "transferencias", "transf", "traspaso", "emitida", "recibida", "enviada", "enviado",
        "recibido", "inmediata", "sepa", "nacional", "internacional", "periodica", "tarjeta", "tarj", "debito",
        "credito", "domiciliacion", "domiciliado", "movimiento", "operacion", "devolucion", "devuelto", "anulacion",
        "liquidacion", "interes", "intereses", "dividendo", "dividendos", "comision", "comisiones", "impuesto",
        "impuestos", "retencion", "nomina", "valores", "inversion", "plan", "ahorro", "bizum", "card", "cards",
        "transaction", "transactions", "payment", "payments", "transfer", "transfers", "incoming", "outgoing",
        "direct", "debit", "credit", "withdrawal", "cash", "atm", "interest", "dividend", "dividends", "fee", "fees",
        "tax", "taxes", "salary", "securities", "savings", "execution", "executed", "order", "buy", "sell", "trade",
        "round", "saveback", "refund", "reversal", "deposit", "instant", "the", "and", "for", "from",
        "kartenzahlung", "kartentransaktion", "lastschrift", "uberweisung", "gutschrift", "zinsen", "steuer",
        "steuern", "wertpapier", "wertpapiere", "wertpapierkauf", "wertpapierverkauf", "sparplan", "ausfuhrung",
        "kauf", "verkauf", "bargeld", "bargeldabhebung", "einzahlung", "auszahlung", "der", "die", "das", "und", "con",
        "por", "del", "las", "los", "para",
    )
    private val CUATRO_CIFRAS = Regex("[0-9]{4}")
    private val UNA_A_CUATRO_CIFRAS = Regex("[0-9]{1,4}")

    /** Separador que no aparece en textos normales, para que ("a b", "c") y ("a", "b c") no den lo mismo. */
    private const val SEPARADOR = "\u001f"
}
