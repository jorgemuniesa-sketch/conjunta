package es.carteraconjunta.core.banco

/**
 * Cabeceras `Psu-*` que indican a Enable Banking que el usuario está delante (lectura "online").
 * Según la FAQ, una lectura sin ellas cuenta como de fondo y muchos bancos solo permiten unas 4 al día;
 * con ellas no cuenta para ese límite. Se mandan solo en las lecturas al abrir la app o al tocar *Actualizar*.
 *
 * La referencia exige mandar todas las que pide el banco (`required_psu_headers`) o ninguna; si no,
 * responde `PSU_HEADER_NOT_PROVIDED`. Por eso [paraBanco] devuelve todas o ninguna.
 */
data class CabecerasPsu(
    val ipAddress: String? = null,
    val userAgent: String? = null,
    val acceptLanguage: String? = null,
    /** `latitud,longitud` sin espacios. */
    val geoLocation: String? = null,
) {
    fun todas(): Map<String, String> = buildMap {
        ipAddress?.takeIf { it.isNotBlank() }?.let { put("Psu-Ip-Address", it) }
        userAgent?.takeIf { it.isNotBlank() }?.let { put("Psu-User-Agent", it) }
        acceptLanguage?.takeIf { it.isNotBlank() }?.let { put("Psu-Accept-language", it) }
        geoLocation?.takeIf { it.isNotBlank() }?.let { put("Psu-Geo-Location", it) }
    }

    /** Todas las cabeceras si están las que pide el banco; ninguna (lectura de fondo) si falta alguna. */
    fun paraBanco(requeridas: List<String>): Map<String, String> {
        val todas = todas()
        val claves = todas.keys.map { it.lowercase() }.toSet()
        return if (requeridas.all { it.lowercase() in claves }) todas else emptyMap()
    }
}
