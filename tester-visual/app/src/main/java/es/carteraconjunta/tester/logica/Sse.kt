package es.carteraconjunta.tester.logica

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Junta los eventos de una respuesta en streaming (server-sent events) en una [Respuesta], como la documentación los
 * describe: `message_start` (con el `usage` de entrada), `content_block_start`, `content_block_delta` (`text_delta`,
 * `input_json_delta`, `thinking_delta`…), `content_block_stop`, `message_delta` (con `stop_reason` y el `usage`
 * acumulado), `message_stop`, `ping` y `error`.
 */
class AcumuladorSse {
    private class BloqueEnCurso(val tipo: String, val id: String, val nombre: String) {
        val texto = StringBuilder()
        val json = StringBuilder()
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val bloques = sortedMapOf<Int, BloqueEnCurso>()
    private var motivoFin: String? = null
    private var tokens = Tokens()

    /** Procesa una línea del flujo. Las que no empiezan por `data:` (como `event:`) se ignoran. */
    fun linea(linea: String) {
        if (!linea.startsWith("data:")) return
        val datos = linea.removePrefix("data:").trim()
        if (datos.isEmpty()) return
        evento(json.parseToJsonElement(datos).jsonObject)
    }

    fun evento(e: JsonObject) {
        when (e.cadena("type")) {
            "message_start" -> (e["message"] as? JsonObject)?.let { m -> tokens = mezclar(tokens, Lector.tokens(m["usage"] as? JsonObject)) }
            "content_block_start" -> {
                val i = e.entero("index")
                val b = e["content_block"] as? JsonObject ?: return
                bloques[i] = BloqueEnCurso(b.cadena("type").orEmpty(), b.cadena("id").orEmpty(), b.cadena("name").orEmpty()).also {
                    b.cadena("text")?.let(it.texto::append)
                }
            }
            "content_block_delta" -> {
                val b = bloques[e.entero("index")] ?: return
                val d = e["delta"] as? JsonObject ?: return
                when (d.cadena("type")) {
                    "text_delta" -> d.cadena("text")?.let(b.texto::append)
                    "input_json_delta" -> d.cadena("partial_json")?.let(b.json::append)
                }
            }
            "message_delta" -> {
                (e["delta"] as? JsonObject)?.cadena("stop_reason")?.let { motivoFin = it }
                tokens = mezclar(tokens, Lector.tokens(e["usage"] as? JsonObject))
            }
            "error" -> {
                val err = e["error"] as? JsonObject
                val tipo = err?.cadena("type")
                val codigo = when (tipo) {
                    "overloaded_error" -> 529
                    "rate_limit_error" -> 429
                    "api_error" -> 500
                    else -> 400
                }
                throw Errores.desde(codigo, buildString { append("""{"type":"error","error":"""); append(err ?: JsonObject(emptyMap())); append("}") }, null)
            }
        }
    }

    fun respuesta(): Respuesta {
        val textos = mutableListOf<String>()
        val llamadas = mutableListOf<Llamada>()
        bloques.values.forEach { b ->
            when (b.tipo) {
                "text" -> if (b.texto.isNotBlank()) textos += b.texto.toString()
                "tool_use" -> {
                    val entrada = runCatching { json.parseToJsonElement(b.json.toString().ifBlank { "{}" }).jsonObject }
                        .getOrDefault(JsonObject(emptyMap()))
                    llamadas += Llamada(b.id, b.nombre, entrada)
                }
            }
        }
        return Respuesta(textos, llamadas, motivoFin, tokens)
    }

    /** El `usage` de `message_delta` es acumulado: cada campo se queda con el valor más alto visto. */
    private fun mezclar(a: Tokens, b: Tokens) = Tokens(
        maxOf(a.entrada, b.entrada),
        maxOf(a.salida, b.salida),
        maxOf(a.cacheEscrita, b.cacheEscrita),
        maxOf(a.cacheLeida, b.cacheLeida),
    )

    private fun JsonObject.cadena(campo: String): String? = (this[campo] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.entero(campo: String): Int = (this[campo] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0

    companion object {
        fun leer(lineas: Sequence<String>): Respuesta {
            val a = AcumuladorSse()
            lineas.forEach(a::linea)
            return a.respuesta()
        }
    }
}
