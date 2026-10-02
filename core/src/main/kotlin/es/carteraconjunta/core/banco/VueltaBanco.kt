package es.carteraconjunta.core.banco

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.security.MessageDigest

/**
 * Vuelta del banco a la `redirect_url`. Según la referencia (*Account information flow*) la URL trae
 * `code` y `state` si todo fue bien, o `error` y `error_description` (por ejemplo `access_denied` si el
 * usuario canceló). Sirve con cualquier esquema (`https://…` o uno propio de la app).
 */
sealed class VueltaBanco {
    /** Hay que llamar a `POST /sessions` con [code]. */
    class Autorizada(val code: String) : VueltaBanco() {
        override fun toString() = "Autorizada(oculta)"
    }

    class Cancelada(val error: String, val descripcion: String?) : VueltaBanco()

    /** El `state` no coincide con el guardado o falta: no se sigue. */
    data object StateNoValido : VueltaBanco()

    /** La URL no es una vuelta del banco. */
    data object NoValida : VueltaBanco()

    companion object {
        fun leer(url: String, stateEsperado: String): VueltaBanco {
            val consulta = try {
                URI(url).rawQuery
            } catch (e: URISyntaxException) {
                return NoValida
            } ?: return NoValida
            val parametros = consulta.split('&').filter { it.isNotEmpty() }.associate { par ->
                val nombre = par.substringBefore('=')
                val valor = par.substringAfter('=', "")
                decodificar(nombre) to decodificar(valor)
            }
            val state = parametros["state"] ?: return StateNoValido
            if (!mismoState(state, stateEsperado)) return StateNoValido
            parametros["error"]?.let { return Cancelada(it, parametros["error_description"]) }
            val code = parametros["code"]?.takeIf { it.isNotEmpty() } ?: return NoValida
            return Autorizada(code)
        }

        /** Comparación en tiempo constante. */
        fun mismoState(a: String, b: String): Boolean =
            b.isNotEmpty() && MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

        private fun decodificar(texto: String) = try {
            URLDecoder.decode(texto, Charsets.UTF_8)
        } catch (e: IllegalArgumentException) {
            texto
        }
    }
}
