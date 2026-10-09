package es.carteraconjunta.core.sincronizacion

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/*
 * La dirección del servicio del buzón tal como la escribe o la pega una persona en la app. No es secreta (sin el token,
 * que sale de la clave de emparejamiento, el servicio no deja leer ni escribir nada), pero sí tiene que ser la de un
 * servicio por HTTPS: por ella viajan el identificador del buzón y el token.
 */

/** Por qué no vale lo escrito como dirección del buzón. */
enum class FalloDireccion {
    /** No hay nada escrito. */
    VACIA,

    /** Empieza por `http://` u otro esquema: el buzón solo se usa cifrado, con `https://`. */
    SIN_HTTPS,

    /** No es una dirección de internet: le falta el dominio o lleva algo que en una dirección no va. */
    NO_ES_DIRECCION,
}

/** Lo escrito como dirección del buzón, ya leído. */
sealed interface DireccionLeida {
    /** [url] es la dirección limpia: `https://`, el nombre del servicio y, si no es el de siempre, el puerto. */
    data class Valida(val url: String) : DireccionLeida

    data class NoValida(val fallo: FalloDireccion) : DireccionLeida
}

/**
 * Lee la dirección del buzón como la pega una persona (`cartera-conjunta-buzon.ana.workers.dev`, con o sin `https://`,
 * con espacios, saltos de línea, la barra final o una ruta copiada de más) y la deja en su forma limpia,
 * `https://cartera-conjunta-buzon.ana.workers.dev`. Lo que no es una dirección de internet se rechaza.
 *
 * Reglas:
 * - Se quitan los espacios y saltos de línea (también los de dentro: una dirección no los lleva), las comillas o los
 *   ángulos de alrededor y un punto o una coma pegados al final (de copiarla de una frase).
 * - Sin esquema se le pone `https://`. Con otro esquema (`http://`, `ftp://`…) no vale: el token solo viaja cifrado.
 * - De la dirección solo queda el nombre del servicio y el puerto si no es el 443: la ruta, la consulta y el fragmento
 *   se descartan. Con usuario o contraseña no vale: lo pegado es otra cosa (un correo, por ejemplo).
 * - El nombre tiene que ser un dominio con al menos un punto y una terminación de letras (`.dev`, `.es`): ni
 *   `localhost`, ni una dirección IP, ni un nombre suelto.
 */
object DireccionBuzon {

    /** Lo más largo que se acepta: una dirección de verdad es mucho más corta. */
    private const val MAXIMO = 2048

    private val ESQUEMA = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://")
    private val ETIQUETA = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$")
    private val TERMINACION = Regex("^([a-z]{2,63}|xn--[a-z0-9-]{1,59})$")
    private const val ALREDEDOR = "<>\"'«»“”‘’"
    private const val AL_FINAL = ".,;:"

    fun leer(texto: String): DireccionLeida {
        val limpio = texto
            .filterNot { it.isWhitespace() || Character.getType(it) == Character.FORMAT.toInt() }
            .trimStart { it in ALREDEDOR }
            .trimEnd { it in ALREDEDOR || it in AL_FINAL }
        if (limpio.isEmpty()) return DireccionLeida.NoValida(FalloDireccion.VACIA)
        if (limpio.length > MAXIMO) return DireccionLeida.NoValida(FalloDireccion.NO_ES_DIRECCION)

        val esquema = ESQUEMA.find(limpio)?.groupValues?.get(1)?.lowercase()
        val completa = when {
            esquema == null -> "https://" + limpio.removePrefix("//")
            esquema == "https" -> limpio
            else -> return DireccionLeida.NoValida(FalloDireccion.SIN_HTTPS)
        }
        val url = completa.toHttpUrlOrNull() ?: return DireccionLeida.NoValida(FalloDireccion.NO_ES_DIRECCION)
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return DireccionLeida.NoValida(FalloDireccion.NO_ES_DIRECCION)
        val etiquetas = url.host.split('.')
        val dominio = etiquetas.size >= 2 && etiquetas.all { ETIQUETA.matches(it) } && TERMINACION.matches(etiquetas.last())
        if (!dominio || url.host.length > 253) return DireccionLeida.NoValida(FalloDireccion.NO_ES_DIRECCION)
        val puerto = if (url.port == 443) "" else ":${url.port}"
        return DireccionLeida.Valida("https://${url.host}$puerto")
    }

    /** La dirección sin `https://`, para enseñarla: `cartera-conjunta-buzon.ana.workers.dev`. */
    fun sinEsquema(url: String): String = url.removePrefix("https://").removeSuffix("/")
}
