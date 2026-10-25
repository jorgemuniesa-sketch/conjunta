package es.carteraconjunta.tester.logica

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Un [Resultado] a JSON y de vuelta, para guardar las últimas revisiones. Nunca lleva la clave. */
object Guardado {

    fun aJson(r: Resultado): String = buildJsonObject {
        put("version", 1)
        put("fecha", r.fecha)
        put("paquete", r.paquete)
        put("pasos", r.pasos)
        putJsonArray("pantallas") { r.pantallas.forEach { add(it) } }
        putJsonArray("hallazgos") {
            r.hallazgos.forEach { h ->
                addJsonObject {
                    put("paso", h.paso)
                    put("pantalla", h.pantalla)
                    put("gravedad", h.gravedad.clave)
                    put("categoria", h.categoria.clave)
                    put("titulo", h.titulo)
                    put("detalle", h.detalle)
                    put("esperado", h.esperado)
                    put("sugerencia", h.sugerencia)
                }
            }
        }
        put("informe", r.informe)
        put("prompt", r.promptArreglo)
        putJsonObject("tokens") {
            put("entrada", r.tokens.entrada)
            put("salida", r.tokens.salida)
            put("cache_escrita", r.tokens.cacheEscrita)
            put("cache_leida", r.tokens.cacheLeida)
        }
        put("motivo_fin", r.motivoFin)
        put("de_claude", r.deClaude)
        put("informe_local", r.informeLocal)
        put("prompt_local", r.promptLocal)
    }.toString()

    fun desdeJson(texto: String): Resultado? = try {
        val o = Json.parseToJsonElement(texto).jsonObject
        val t = o["tokens"] as? JsonObject
        Resultado(
            fecha = o.num("fecha"),
            paquete = o.txt("paquete"),
            pasos = o.num("pasos").toInt(),
            pantallas = (o["pantallas"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
            hallazgos = (o["hallazgos"] as? JsonArray)?.mapNotNull { el ->
                val h = el as? JsonObject ?: return@mapNotNull null
                Hallazgo(
                    paso = h.num("paso").toInt(),
                    pantalla = h.txt("pantalla"),
                    gravedad = Gravedad.desde(h.txt("gravedad")),
                    categoria = Categoria.desde(h.txt("categoria")),
                    titulo = h.txt("titulo"),
                    detalle = h.txt("detalle"),
                    esperado = h.txt("esperado"),
                    sugerencia = h.txt("sugerencia"),
                )
            }.orEmpty(),
            informe = o.txt("informe"),
            promptArreglo = o.txt("prompt"),
            tokens = Tokens(t.num("entrada"), t.num("salida"), t.num("cache_escrita"), t.num("cache_leida")),
            motivoFin = o.txt("motivo_fin"),
            deClaude = (o["de_claude"] as? JsonPrimitive)?.booleanOrNull ?: false,
            informeLocal = o.txt("informe_local"),
            promptLocal = o.txt("prompt_local"),
        )
    } catch (_: Exception) {
        null
    }

    private fun JsonObject?.num(campo: String): Long = (this?.get(campo) as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.txt(campo: String): String = (this[campo] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
