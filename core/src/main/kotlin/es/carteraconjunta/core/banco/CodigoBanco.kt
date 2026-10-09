package es.carteraconjunta.core.banco

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * El tipo de operación que da el banco para un movimiento (`bank_transaction_code` de Enable Banking): [codigo] es la
 * familia de la operación (en los códigos ISO 20022, `CCRD` son los pagos con tarjeta), [subcodigo] la subfamilia
 * (`POSD`, el pago en un comercio) y [descripcion] un texto libre del banco. Cualquiera puede faltar, y hay bancos que
 * ponen sus propios códigos o el dominio entero en un solo campo (`PMNT-CCRD-POSD`).
 *
 * Se guarda en `movements.bank_code` como [texto] y se vuelve a leer con [deTexto]. No forma parte del identificador
 * del movimiento: el mismo movimiento leído con y sin este dato es el mismo.
 */
data class CodigoBanco(val codigo: String?, val subcodigo: String?, val descripcion: String?) {

    /**
     * `código/subcódigo: descripción`, sin lo que falte: `PMNT/CCRD: Pago con tarjeta`, `CCRD`, `/POSD` (solo el
     * subcódigo) o `: Intereses` (solo la descripción). Los códigos no llevan `/` ni `:`, así que se lee sin dudas.
     */
    val texto: String
        get() {
            val codigos = codigo.orEmpty() + (subcodigo?.let { "/$it" } ?: "")
            return if (descripcion == null) codigos else "$codigos: $descripcion"
        }

    /** Los trozos de letras y cifras de los dos códigos, en mayúsculas: `PMNT-CCRD` y `POSD` dan PMNT, CCRD y POSD. */
    val partes: List<String>
        get() = listOfNotNull(codigo, subcodigo).flatMap { c -> TROZO.findAll(c).map { it.value.uppercase() } }

    companion object {
        /** Lo más largo que se guarda; lo que sobra de la descripción se corta. */
        const val LARGO_MAXIMO = 120

        /** Lo más largo de cada código (como el código propio del banco en el estándar Berlin Group). */
        const val LARGO_CODIGO = 35

        private val TROZO = Regex("[A-Za-z0-9]+")
        private val ESPACIOS = Regex("\\s+")
        private val CONTROL = Regex("\\p{Cntrl}")
        private const val SEPARADOR = ": "

        /**
         * Lee el campo tal como llega del banco. Lo normal es un objeto con `code`, `sub_code` y `description`; un texto
         * suelto se toma por un código si no tiene espacios y por una descripción si los tiene. Un número vale como
         * texto. Cualquier otra cosa (una lista, un objeto sin nada útil) es como si no viniera: nunca hace fallar la
         * lectura. null si no queda nada.
         */
        fun leer(json: JsonElement?): CodigoBanco? = when (json) {
            null, JsonNull -> null
            is JsonObject -> crear(texto(json["code"]), texto(json["sub_code"]), texto(json["description"]))
            is JsonPrimitive -> limpiar(texto(json))?.let { suelto ->
                if (suelto.contains(' ')) crear(null, null, suelto) else crear(suelto, null, null)
            }
            else -> null
        }

        /** Lo guardado en `movements.bank_code` ([texto]), o null si no hay nada. */
        fun deTexto(texto: String?): CodigoBanco? {
            if (texto.isNullOrBlank()) return null
            val corte = texto.indexOf(SEPARADOR)
            val codigos = if (corte < 0) texto else texto.substring(0, corte)
            val descripcion = if (corte < 0) null else texto.substring(corte + SEPARADOR.length)
            val barra = codigos.indexOf('/')
            val codigo = if (barra < 0) codigos else codigos.substring(0, barra)
            val subcodigo = if (barra < 0) null else codigos.substring(barra + 1)
            return crear(codigo, subcodigo, descripcion)
        }

        /** Con los textos ya limpios y recortados; null si no queda ninguno. */
        fun crear(codigo: String?, subcodigo: String?, descripcion: String?): CodigoBanco? {
            val c = limpiarCodigo(codigo)
            val s = limpiarCodigo(subcodigo)
            val sitio = LARGO_MAXIMO - (c.orEmpty().length + (s?.let { it.length + 1 } ?: 0) + SEPARADOR.length)
            val d = limpiar(descripcion)?.let { recortar(it, sitio) }?.takeIf { it.isNotEmpty() }
            if (c == null && s == null && d == null) return null
            return CodigoBanco(c, s, d)
        }

        private fun texto(json: JsonElement?): String? =
            (json as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

        private fun limpiar(texto: String?): String? =
            texto?.replace(CONTROL, " ")?.replace(ESPACIOS, " ")?.trim()?.takeIf { it.isNotEmpty() }

        /** Sin `/` ni `:`, que separan las partes de [texto], y como mucho [LARGO_CODIGO] caracteres. */
        private fun limpiarCodigo(texto: String?): String? =
            limpiar(texto)?.replace('/', '-')?.replace(':', '-')?.let { recortar(it, LARGO_CODIGO) }?.trim()?.takeIf { it.isNotEmpty() }

        /** Como mucho [largo] caracteres, con «…» al final si se corta, sin partir un carácter doble (un emoji). */
        private fun recortar(texto: String, largo: Int): String {
            if (texto.length <= largo) return texto
            if (largo < 2) return ""
            var fin = largo - 1
            if (Character.isHighSurrogate(texto[fin - 1])) fin--
            return texto.substring(0, fin).trimEnd() + "…"
        }
    }
}
