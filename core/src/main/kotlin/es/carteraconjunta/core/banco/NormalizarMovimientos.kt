package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException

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
            val descripcion = descripcion(t.concepto)
            val contraparte = limpiar(if (t.indicador == "DBIT") t.creditor?.name else t.debtor?.name)
            val id = idEstable(t, fecha, importe, descripcion, contraparte, repeticiones)
            Movimiento(
                cuentaId = cuentaId,
                id = id,
                fecha = fecha,
                importe = importe,
                descripcion = descripcion,
                contraparte = contraparte,
                origen = OrigenMovimiento.BANCO,
                categoria = null,
                origenCategoria = null,
                parId = null,
                mcc = mcc(t.mcc),
                codigoBanco = CodigoBanco.leer(t.codigoBanco)?.texto,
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

    /** El concepto (`remittance_information`) en una sola línea, con los espacios juntos. */
    internal fun descripcion(lineas: List<String>): String =
        lineas.joinToString(" ") { it.trim() }.replace(ESPACIOS, " ").trim()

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
    private val CUATRO_CIFRAS = Regex("[0-9]{4}")
    private val UNA_A_CUATRO_CIFRAS = Regex("[0-9]{1,4}")

    /** Separador que no aparece en textos normales, para que ("a b", "c") y ("a", "b c") no den lo mismo. */
    private const val SEPARADOR = "\u001f"
}
