package es.carteraconjunta.tester.logica

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** La petición que se manda y la lectura de las respuestas grabadas (inventadas), sin red. */
class ApiTest {

    private fun grabada(nombre: String): String =
        requireNotNull(javaClass.getResource("/respuestas/$nombre")) { "falta $nombre" }.readText()

    @Test
    fun laPeticionLlevaModeloEsfuerzoAltoImagenYHerramientas() {
        val p = Peticiones.mensaje(
            sistema = "Sistema de prueba",
            contenido = listOf(Bloque.ImagenJpeg("QUJD"), Bloque.Texto("Elementos visibles")),
            herramientas = Herramientas.RECORRIDO,
            maxTokens = 16_000,
        )
        assertEquals("claude-opus-5-5", p["model"]!!.jsonPrimitive.content)
        assertEquals(16_000, p["max_tokens"]!!.jsonPrimitive.content.toInt())
        assertEquals("high", p["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        // Ni temperature (quitada en 2026-10-21) ni thinking (en Opus 5.5 siempre adaptativo).
        assertFalse("temperature" in p)
        assertFalse("thinking" in p)

        val sistema = p["system"]!!.jsonArray.single().jsonObject
        assertEquals("text", sistema["type"]!!.jsonPrimitive.content)
        assertEquals("ephemeral", sistema["cache_control"]!!.jsonObject["type"]!!.jsonPrimitive.content)

        val mensaje = p["messages"]!!.jsonArray.single().jsonObject
        assertEquals("user", mensaje["role"]!!.jsonPrimitive.content)
        val contenido = mensaje["content"]!!.jsonArray
        // La imagen, antes que el texto.
        val imagen = contenido[0].jsonObject
        assertEquals("image", imagen["type"]!!.jsonPrimitive.content)
        val fuente = imagen["source"]!!.jsonObject
        assertEquals("base64", fuente["type"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", fuente["media_type"]!!.jsonPrimitive.content)
        assertEquals("QUJD", fuente["data"]!!.jsonPrimitive.content)
        assertEquals("text", contenido[1].jsonObject["type"]!!.jsonPrimitive.content)

        val herramientas = p["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertEquals(listOf("pulsar", "desplazar", "atras", "anotar", "terminar"), herramientas)
        p["tools"]!!.jsonArray.forEach { t ->
            val nombre = t.jsonObject["name"]!!.jsonPrimitive.content
            assertTrue(nombre, Regex("^[a-zA-Z0-9_-]{1,128}$").matches(nombre))
            assertEquals("object", t.jsonObject["input_schema"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        }
        // Opus 5.5 devuelve 400 con tool_choice «any» o «tool».
        assertEquals("auto", p["tool_choice"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun anotarPideGravedadYCategoriaDeLaLista() {
        val anotar = Herramientas.RECORRIDO.first { it.nombre == "anotar" }.esquema
        val props = anotar["properties"]!!.jsonObject
        val gravedades = props["gravedad"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        val categorias = props["categoria"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("critica", "alta", "media", "baja"), gravedades)
        assertTrue("colores_contraste" in categorias && "rendimiento_percibido" in categorias && "mejoras" in categorias)
        assertEquals(9, categorias.size)
    }

    @Test
    fun laPruebaDeLaClaveEsMinimaYSinHerramientas() {
        val p = Peticiones.prueba()
        assertEquals(64, p["max_tokens"]!!.jsonPrimitive.content.toInt())
        assertEquals("low", p["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertFalse("tools" in p)
        assertFalse("tool_choice" in p)
    }

    @Test
    fun leeUnaRespuestaConPensamientoTextoYHerramientas() {
        val r = Lector.leer(grabada("paso_con_herramientas.json"))
        assertEquals("tool_use", r.motivoFin)
        assertEquals(listOf("Anoto lo de Inicio y bajo para ver el resto."), r.textos)
        assertEquals(listOf("anotar", "anotar", "desplazar"), r.llamadas.map { it.nombre })
        assertEquals("toolu_01Inventado0001", r.llamadas[0].id)
        assertEquals("alta", r.llamadas[0].texto("gravedad"))
        assertEquals("abajo", r.llamadas[2].texto("direccion"))
        assertEquals(Tokens(entrada = 5120, salida = 812, cacheEscrita = 2048, cacheLeida = 0), r.tokens)
        assertEquals(7980, r.tokens.total)
    }

    @Test
    fun leeUnFlujoCompletoYUnoCortado() {
        val completa = AcumuladorSse.leer(grabada("final_completa.sse").lineSequence())
        assertEquals("end_turn", completa.motivoFin)
        // El pensamiento no sale; el texto llega entero, juntando los trozos.
        assertEquals(
            listOf("Contexto: revisión visual de Cartera conjunta.\n\nFase 1\nA1. Interruptores sin nombre (Ajustes, Avisos). Hecho cuando: TalkBack los lee."),
            completa.textos,
        )
        assertEquals(Tokens(entrada = 3000, salida = 1500, cacheEscrita = 0, cacheLeida = 200), completa.tokens)

        val cortada = AcumuladorSse.leer(grabada("final_cortada.sse").lineSequence())
        assertEquals("max_tokens", cortada.motivoFin)
        assertTrue(cortada.textos.single().endsWith("Hecho cuando: Tal"))
    }

    @Test
    fun juntaLaEntradaDeUnaHerramientaPorTrozos() {
        val a = AcumuladorSse()
        listOf(
            """data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"pulsar","input":{}}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"elemento\": 3,"}}""",
            """data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":" \"pantalla\": \"Inicio\"}"}}""",
            """data: {"type":"content_block_stop","index":0}""",
            """data: {"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":20}}""",
        ).forEach(a::linea)
        val ll = a.respuesta().llamadas.single()
        assertEquals("pulsar", ll.nombre)
        assertEquals(3, ll.entero("elemento"))
        assertEquals("Inicio", ll.texto("pantalla"))
    }

    @Test
    fun unErrorAMitadDelFlujoEsUnErrorApi() {
        try {
            AcumuladorSse.leer(grabada("error_en_flujo.sse").lineSequence())
            fail()
        } catch (e: ErrorApi) {
            assertEquals(529, e.codigo)
            assertTrue(e.reintentable)
        }
    }

    @Test
    fun elClienteLeeEnStreamingYReintentaUnErrorDelFlujo() = runTest {
        val vistas = mutableListOf<Request>()
        val flujos = ArrayDeque(listOf(grabada("error_en_flujo.sse"), grabada("final_completa.sse")))
        val http = OkHttpClient.Builder()
            .addInterceptor(ClienteAnthropic.soloAnthropic)
            .addInterceptor { cadena ->
                vistas += cadena.request()
                Response.Builder()
                    .request(cadena.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(flujos.removeFirst().toResponseBody("text/event-stream".toMediaType()))
                    .build()
            }
            .build()
        val esperas = mutableListOf<Long>()
        val cliente = ClienteAnthropic({ "sk-ant-inventada-0000000000000000" }, http, { esperas += it })
        val peticion = Peticiones.mensaje("s", listOf(Bloque.Texto("t")), emptyList(), maxTokens = 64_000, enStreaming = true)
        assertEquals(true, peticion["stream"]!!.jsonPrimitive.content.toBoolean())

        val r = cliente.enviar(peticion)

        assertEquals("end_turn", r.motivoFin)
        assertEquals(2, vistas.size)
        assertEquals(listOf(10_000L), esperas)
        assertEquals("text/event-stream", vistas.first().header("accept"))
    }

    @Test
    fun elNumeroDeElementoSeLeeAunqueVengaComoTexto() {
        val ll = Llamada("t", "pulsar", JsonObject(mapOf("elemento" to kotlinx.serialization.json.JsonPrimitive("7"))))
        assertEquals(7, ll.entero("elemento"))
        assertNull(ll.entero("otro"))
    }

    @Test
    fun erroresDichosClaros() {
        val clave = Errores.desde(401, """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}""", null)
        assertTrue(clave.mensajeUsuario.startsWith("La clave no vale"))
        assertFalse(clave.reintentable)

        val saldo = Errores.desde(400, """{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API."}}""", null)
        assertTrue(saldo.mensajeUsuario.startsWith("Sin saldo"))
        assertFalse(saldo.reintentable)

        val factura = Errores.desde(402, """{"type":"error","error":{"type":"billing_error","message":"x"}}""", null)
        assertTrue(factura.mensajeUsuario.startsWith("Sin saldo"))

        val limite = Errores.desde(429, """{"type":"error","error":{"type":"rate_limit_error","message":"x"}}""", "20")
        assertTrue(limite.reintentable)
        assertEquals(20L, Errores.espera(limite, 1))
        assertEquals(20L, Errores.espera(limite, 2))
        assertNull(Errores.espera(limite, 3))

        val tope = Errores.desde(429, """{"type":"error","error":{"type":"rate_limit_error","message":"spend cap"}}""", null)
        assertFalse(tope.reintentable)

        val sobrecarga = Errores.desde(529, grabada("error_sobrecarga.json"), null)
        assertTrue(sobrecarga.mensajeUsuario.contains("sobrecargada"))
        assertEquals(listOf(10L, 30L, 60L, null), (1..4).map { Errores.espera(sobrecarga, it) })

        val raro = Errores.desde(500, "esto no es JSON", null)
        assertTrue(raro.reintentable)
    }

    @Test
    fun elClienteMandaLasCabecerasYReintentaLaSobrecarga() = runTest {
        val vistas = mutableListOf<Request>()
        val respuestas = ArrayDeque(listOf(529 to grabada("error_sobrecarga.json"), 200 to grabada("paso_con_herramientas.json")))
        val http = OkHttpClient.Builder()
            .addInterceptor(ClienteAnthropic.soloAnthropic)
            .addInterceptor { cadena ->
                vistas += cadena.request()
                val (codigo, cuerpo) = respuestas.removeFirst()
                Response.Builder()
                    .request(cadena.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(codigo)
                    .message("x")
                    .body(cuerpo.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val esperas = mutableListOf<Long>()
        val avisos = mutableListOf<String>()
        val cliente = ClienteAnthropic({ "sk-ant-inventada-0000000000000000" }, http, { esperas += it }, { avisos += it })

        val r = cliente.enviar(Peticiones.prueba())

        assertEquals(3, r.llamadas.size)
        assertEquals(listOf(10_000L), esperas)
        assertEquals(1, avisos.size)
        assertEquals(2, vistas.size)
        val p = vistas.first()
        assertEquals("https://api.anthropic.com/v1/messages", p.url.toString())
        assertEquals("2026-10-21", p.header("anthropic-version"))
        assertEquals("Bearer sk-ant-inventada-0000000000000000", p.header("Authorization"))
        // Ningún aviso lleva la clave.
        assertTrue(avisos.none { "sk-ant" in it })
    }

    @Test
    fun elClienteNoSaleAOtraDireccion() {
        val http = OkHttpClient.Builder().addInterceptor(ClienteAnthropic.soloAnthropic).build()
        try {
            http.newCall(Request.Builder().url("https://ejemplo.invalid/").build()).execute()
            fail("Debería haberse cortado")
        } catch (e: java.io.IOException) {
            assertEquals("Dirección no permitida", e.message)
        }
    }

    @Test
    fun sinClaveNoHayPeticion() = runTest {
        val cliente = ClienteAnthropic({ null }, OkHttpClient.Builder().addInterceptor { error("no debería llamar") }.build())
        try {
            cliente.enviar(Peticiones.prueba())
            fail()
        } catch (e: ErrorApi) {
            assertEquals("No hay clave de Anthropic guardada.", e.mensajeUsuario)
        }
    }
}
