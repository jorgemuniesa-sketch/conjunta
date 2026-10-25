package es.carteraconjunta.tester.logica

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * La API de Mensajes de Anthropic, tal como la cuenta la documentación (platform.claude.com, octubre de 2026):
 * `POST /v1/messages`, cabecera `anthropic-version: 2026-10-21`, la clave en `Authorization: Bearer`, el esfuerzo en
 * `output_config.effort` y las imágenes como bloques `image` con `source` en base64.
 */
object Api {
    const val HOST = "api.anthropic.com"
    const val URL = "https://$HOST/v1/messages"
    const val VERSION = "2026-10-21"
    const val MODELO = "claude-opus-5-5"

    /** Opus 5.5 va por defecto en «medium»: se pide «high» de forma explícita. */
    const val ESFUERZO = "high"
}

/** Un bloque de contenido de un mensaje del usuario. */
sealed interface Bloque {
    data class Texto(val texto: String) : Bloque
    data class ImagenJpeg(val base64: String) : Bloque
}

/** Una herramienta que Claude puede usar, con su esquema JSON. */
data class Herramienta(val nombre: String, val descripcion: String, val esquema: JsonObject)

/** Una llamada a una herramienta que llega en la respuesta (bloque `tool_use`). */
data class Llamada(val id: String, val nombre: String, val entrada: JsonObject) {
    fun texto(campo: String): String = (entrada[campo] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    fun entero(campo: String): Int? = (entrada[campo] as? JsonPrimitive)?.let { it.longOrNull?.toInt() ?: it.contentOrNull?.trim()?.toIntOrNull() }
}

/** Lo que interesa de una respuesta: el texto, las llamadas a herramientas, por qué paró y los tokens. */
data class Respuesta(
    val textos: List<String>,
    val llamadas: List<Llamada>,
    val motivoFin: String?,
    val tokens: Tokens,
)

object Peticiones {

    /**
     * Una petición de un solo turno: el sistema (marcado para la caché de prompts, que se reutiliza en cada paso), un
     * mensaje del usuario con la captura antes del texto, y las herramientas con `tool_choice` automático (Opus 5.5
     * devuelve un 400 con `any` o `tool`). Sin `temperature` (la versión 2026-10-21 la quitó) y sin `thinking`: en
     * Opus 5.5 el pensamiento adaptativo va siempre activado y lo gobierna el esfuerzo.
     */
    fun mensaje(
        sistema: String,
        contenido: List<Bloque>,
        herramientas: List<Herramienta>,
        maxTokens: Int,
        esfuerzo: String = Api.ESFUERZO,
        modelo: String = Api.MODELO,
        /** Para respuestas largas: la documentación pide streaming con `max_tokens` grandes para no agotar la conexión. */
        enStreaming: Boolean = false,
    ): JsonObject = buildJsonObject {
        put("model", modelo)
        put("max_tokens", maxTokens)
        if (enStreaming) put("stream", true)
        putJsonArray("system") {
            addJsonObject {
                put("type", "text")
                put("text", sistema)
                putJsonObject("cache_control") { put("type", "ephemeral") }
            }
        }
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    contenido.forEach { b ->
                        when (b) {
                            is Bloque.ImagenJpeg -> addJsonObject {
                                put("type", "image")
                                putJsonObject("source") {
                                    put("type", "base64")
                                    put("media_type", "image/jpeg")
                                    put("data", b.base64)
                                }
                            }
                            is Bloque.Texto -> addJsonObject {
                                put("type", "text")
                                put("text", b.texto)
                            }
                        }
                    }
                }
            }
        }
        if (herramientas.isNotEmpty()) {
            putJsonArray("tools") {
                herramientas.forEach { h ->
                    addJsonObject {
                        put("name", h.nombre)
                        put("description", h.descripcion)
                        put("input_schema", h.esquema)
                    }
                }
            }
            putJsonObject("tool_choice") { put("type", "auto") }
        }
        putJsonObject("output_config") { put("effort", esfuerzo) }
    }

    /** La llamada mínima de «Probar la clave»: un «Hola» con pocos tokens y esfuerzo bajo. */
    fun prueba(): JsonObject = mensaje(
        sistema = "Responde solo «ok».",
        contenido = listOf(Bloque.Texto("Hola")),
        herramientas = emptyList(),
        maxTokens = 64,
        esfuerzo = "low",
    )
}

object Lector {
    private val json = Json { ignoreUnknownKeys = true }

    /** Lee el cuerpo de una respuesta correcta. Los bloques que no conoce (como `thinking`) se ignoran. */
    fun leer(cuerpo: String): Respuesta {
        val raiz = json.parseToJsonElement(cuerpo).jsonObject
        val textos = mutableListOf<String>()
        val llamadas = mutableListOf<Llamada>()
        (raiz["content"] as? JsonArray)?.forEach { el ->
            val b = el as? JsonObject ?: return@forEach
            when (b.cadena("type")) {
                "text" -> b.cadena("text")?.let { if (it.isNotBlank()) textos += it }
                "tool_use" -> llamadas += Llamada(
                    id = b.cadena("id").orEmpty(),
                    nombre = b.cadena("name").orEmpty(),
                    entrada = b["input"] as? JsonObject ?: JsonObject(emptyMap()),
                )
            }
        }
        return Respuesta(textos, llamadas, raiz.cadena("stop_reason"), tokens(raiz["usage"] as? JsonObject))
    }

    fun tokens(uso: JsonObject?): Tokens {
        if (uso == null) return Tokens()
        fun n(campo: String) = (uso[campo] as? JsonPrimitive)?.longOrNull ?: 0L
        return Tokens(n("input_tokens"), n("output_tokens"), n("cache_creation_input_tokens"), n("cache_read_input_tokens"))
    }

    /** El tipo y el mensaje de un cuerpo de error (`{"type":"error","error":{"type":…,"message":…}}`). */
    fun error(cuerpo: String?): Pair<String?, String?> = try {
        val e = json.parseToJsonElement(cuerpo.orEmpty()).jsonObject["error"]?.jsonObject
        e?.cadena("type") to e?.cadena("message")
    } catch (_: Exception) {
        null to null
    }

    private fun JsonObject.cadena(campo: String): String? = (this[campo] as? JsonPrimitive)?.contentOrNull
}

/** Un error de la API, ya dicho para la persona, y si tiene sentido volver a intentarlo. */
class ErrorApi(
    val codigo: Int,
    val tipo: String?,
    val mensajeUsuario: String,
    val reintentable: Boolean,
    val esperaSegundos: Long? = null,
) : Exception(mensajeUsuario)

object Errores {

    /** Traduce una respuesta de error a algo claro. Nunca incluye la clave (la API tampoco la devuelve). */
    fun desde(codigo: Int, cuerpo: String?, retryAfter: String?): ErrorApi {
        val (tipo, mensaje) = Lector.error(cuerpo)
        val espera = retryAfter?.trim()?.toLongOrNull()
        val detalle = mensaje?.take(200)?.let { " ($it)" }.orEmpty()
        val m = mensaje.orEmpty().lowercase()
        return when {
            codigo == 401 || tipo == "authentication_error" ->
                ErrorApi(codigo, tipo, "La clave no vale: Anthropic no la reconoce (puede estar mal copiada, revocada o caducada).", false)
            codigo == 402 || tipo == "billing_error" ->
                ErrorApi(codigo, tipo, "Sin saldo o con un problema de facturación en la cuenta de Anthropic. Revísalo en la consola.", false)
            codigo == 400 && ("credit balance" in m || "billing" in m || "spend limit" in m || "spending limit" in m) ->
                ErrorApi(codigo, tipo, "Sin saldo o con el límite de gasto alcanzado en la cuenta de Anthropic$detalle.", false)
            codigo == 403 || tipo == "permission_error" ->
                ErrorApi(codigo, tipo, "La clave no tiene permiso para usar este modelo o esta función$detalle.", false)
            codigo == 404 || tipo == "not_found_error" ->
                ErrorApi(codigo, tipo, "La API no encuentra el modelo ${Api.MODELO} o la dirección$detalle.", false)
            codigo == 413 || tipo == "request_too_large" ->
                ErrorApi(codigo, tipo, "La petición es demasiado grande para la API.", false)
            codigo == 429 || tipo == "rate_limit_error" ->
                if (espera != null) {
                    ErrorApi(codigo, tipo, "Límite de peticiones de la API: hay que esperar $espera s.", true, espera)
                } else {
                    ErrorApi(codigo, tipo, "Límite de la API alcanzado (por minuto o de gasto mensual)$detalle.", false)
                }
            codigo == 529 || tipo == "overloaded_error" ->
                ErrorApi(codigo, tipo, "La API de Anthropic está sobrecargada.", true, espera)
            codigo == 500 || codigo == 502 || codigo == 503 || codigo == 504 || tipo == "api_error" || tipo == "timeout_error" ->
                ErrorApi(codigo, tipo, "Error temporal en la API de Anthropic ($codigo).", true, espera)
            codigo == 400 ->
                ErrorApi(codigo, tipo, "La API rechazó la petición$detalle.", false)
            else -> ErrorApi(codigo, tipo, "Error inesperado de la API ($codigo)$detalle.", false)
        }
    }

    /**
     * Cuánto esperar antes del intento [intento] (1, 2, 3…) tras [e], o null si no se reintenta. Sobrecarga y errores
     * temporales: hasta 3 reintentos (10, 30 y 60 s, o lo que diga `retry-after` si es menos de 2 min). Límite con
     * `retry-after`: hasta 2.
     */
    fun espera(e: ErrorApi, intento: Int): Long? {
        if (!e.reintentable) return null
        val maximo = if (e.codigo == 429) 2 else 3
        if (intento > maximo) return null
        val pedida = e.esperaSegundos?.takeIf { it in 1..120 }
        return pedida ?: when (intento) {
            1 -> 10L
            2 -> 30L
            else -> 60L
        }
    }
}

/** Lo que se pasa al modelo: una interfaz para poder probar el agente sin red. */
fun interface Modelo {
    suspend fun enviar(peticion: JsonObject): Respuesta
}

/** Ayudas para escribir los esquemas de las herramientas. */
internal fun esquema(obligatorios: List<String>, propiedades: Map<String, JsonElement>): JsonObject = buildJsonObject {
    put("type", "object")
    put("properties", JsonObject(propiedades))
    put("required", buildJsonArray { obligatorios.forEach { add(it) } })
}

internal fun cadena(descripcion: String, valores: List<String>? = null): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", descripcion)
    if (valores != null) put("enum", buildJsonArray { valores.forEach { add(it) } })
}

internal fun entero(descripcion: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", descripcion)
}
