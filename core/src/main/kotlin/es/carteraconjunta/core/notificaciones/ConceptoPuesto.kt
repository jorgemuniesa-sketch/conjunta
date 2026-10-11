package es.carteraconjunta.core.notificaciones

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * El concepto que una notificación ha puesto en un movimiento. Se guarda en `shared_settings` con el id
 * [PREFIJO]`<cuenta>|<movimiento>` y viaja al otro móvil, que no recibe la notificación: con él los dos enseñan de dónde
 * salió el concepto («Según la notificación de Trade Republic del 10 oct, 13:42») y, si una lectura del banco del otro
 * móvil llegó a pisar el concepto antes de recibirlo, cualquiera de los dos lo vuelve a poner. No lleva el texto de la
 * notificación: solo lo escrito en el movimiento, su hora, la app y el tipo.
 */
@Serializable
data class ConceptoPuesto(
    @SerialName("d") val descripcion: String,
    @SerialName("h") val hora: Long,
    @SerialName("a") val fuente: String,
    @SerialName("t") val tipo: String,
) {
    fun aTexto(): String = JSON.encodeToString(serializer(), this)

    companion object {
        /** Prefijo de los ids en `shared_settings`. */
        const val PREFIJO = "notificaciones.mov:"

        fun id(cuentaId: String, movimientoId: String) = "$PREFIJO$cuentaId|$movimientoId"

        /** La cuenta y el movimiento de un id sin el prefijo; null si no lo es. */
        fun movimientoDe(idSinPrefijo: String): Pair<String, String>? {
            val corte = idSinPrefijo.indexOf('|')
            if (corte <= 0 || corte == idSinPrefijo.lastIndex) return null
            return idSinPrefijo.substring(0, corte) to idSinPrefijo.substring(corte + 1)
        }

        private val JSON = Json { ignoreUnknownKeys = true }

        fun deTexto(texto: String?): ConceptoPuesto? =
            texto?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }
                ?.takeIf { it.descripcion.isNotBlank() }
    }
}
