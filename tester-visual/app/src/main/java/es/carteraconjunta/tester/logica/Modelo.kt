package es.carteraconjunta.tester.logica

/** Lo grave que es un hallazgo. [clave] es lo que escribe Claude en `anotar`. */
enum class Gravedad(val clave: String, val nombre: String) {
    CRITICA("critica", "Crítica"),
    ALTA("alta", "Alta"),
    MEDIA("media", "Media"),
    BAJA("baja", "Baja");

    companion object {
        fun desde(clave: String?): Gravedad = entries.firstOrNull { it.clave == clave?.trim()?.lowercase() } ?: MEDIA
    }
}

/** De qué va un hallazgo. [clave] es lo que escribe Claude en `anotar`. */
enum class Categoria(val clave: String, val nombre: String) {
    COLORES("colores_contraste", "Colores y contraste"),
    LEGIBILIDAD("legibilidad", "Legibilidad"),
    USO("uso", "Uso"),
    INTUITIVO("intuitivo", "Intuitivo"),
    COHERENCIA("coherencia", "Coherencia"),
    TEXTOS("textos", "Textos"),
    ACCESIBILIDAD("accesibilidad", "Accesibilidad"),
    RENDIMIENTO("rendimiento_percibido", "Rendimiento percibido"),
    MEJORAS("mejoras", "Mejoras");

    companion object {
        fun desde(clave: String?): Categoria = entries.firstOrNull { it.clave == clave?.trim()?.lowercase() } ?: MEJORAS
    }
}

/** Lo que Claude anota de una pantalla. */
data class Hallazgo(
    val paso: Int,
    val pantalla: String,
    val gravedad: Gravedad,
    val categoria: Categoria,
    val titulo: String,
    val detalle: String,
    val esperado: String = "",
    val sugerencia: String = "",
)

/** Tokens gastados, sumados de los campos `usage` de cada respuesta de la API. */
data class Tokens(
    val entrada: Long = 0,
    val salida: Long = 0,
    val cacheEscrita: Long = 0,
    val cacheLeida: Long = 0,
) {
    val total: Long get() = entrada + salida + cacheEscrita + cacheLeida

    operator fun plus(otro: Tokens) = Tokens(
        entrada + otro.entrada,
        salida + otro.salida,
        cacheEscrita + otro.cacheEscrita,
        cacheLeida + otro.cacheLeida,
    )
}

/** Los dos paquetes que se pueden revisar, y nada más. */
object Paquetes {
    const val REAL = "es.carteraconjunta.app"
    const val PRUEBAS = "es.carteraconjunta.app.prueba"

    /** La actividad que llena «Cartera (pruebas)» de datos inventados (solo existe en la variante debug). */
    const val DEMO_ACTIVIDAD = "es.carteraconjunta.app.demo.DemoActivity"

    val PERMITIDOS: Set<String> = setOf(REAL, PRUEBAS)

    fun permitido(paquete: String?): Boolean = paquete != null && paquete in PERMITIDOS

    /** Solo se actúa si lo que hay delante es exactamente el paquete elegido, y este es uno de los dos permitidos. */
    fun esElElegido(paqueteDelante: String?, elegido: String): Boolean = permitido(elegido) && paqueteDelante == elegido

    fun nombre(paquete: String): String = when (paquete) {
        REAL -> "Cartera conjunta"
        PRUEBAS -> "Cartera (pruebas)"
        else -> paquete
    }
}
