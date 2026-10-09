package es.carteraconjunta.core.sincronizacion

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * El cliente HTTP del buzón contra un servidor de mentira en este mismo equipo, que responde como el servicio de
 * verdad (`buzon/src/servicio.mjs`). Identificadores, tokens y bloques inventados.
 */
class ClienteBuzonTest {

    private val idBuzon = "A".repeat(43)
    private val token = "t".repeat(43)

    private lateinit var servidor: HttpServer
    // El servidor atiende en su propio hilo: lo que comparte con la prueba aguanta dos hilos.
    private val bloques = ConcurrentHashMap<String, Pair<String, ByteArray>>()
    private val vistas = CopyOnWriteArrayList<String>()

    @Volatile
    private var serie = 0

    /** Si no es null, el servidor responde siempre con este código. */
    @Volatile
    private var forzar: Int? = null

    /** Si no es null, lo que el servidor manda en `ETag` en vez de la etiqueta normal, y sin la cabecera propia. */
    @Volatile
    private var etagRaro: String? = null

    /** Si no es null, la dirección que el servidor manda en `Location`. */
    @Volatile
    private var destino: String? = null

    /** Cómo contesta la raíz del servidor: como el buzón de ahora, como uno antiguo o como otra web. */
    private enum class Raiz { BUZON, BUZON_ANTIGUO, OTRA_WEB, NADA }

    @Volatile
    private var raiz = Raiz.BUZON

    @Before
    fun arrancar() {
        servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        servidor.createContext("/") { x -> atender(x) }
        servidor.start()
    }

    @After
    fun parar() {
        // Alguna prueba ya lo ha parado: pararlo dos veces no debe hacer fallar a ninguna.
        runCatching { servidor.stop(0) }
    }

    private fun atender(x: HttpExchange) {
        val cuerpo = x.requestBody.readBytes()
        val ruta = x.requestURI.path
        vistas += "${x.requestMethod} $ruta ${x.requestHeaders.getFirst("Authorization")}"
        val forzado = forzar
        when {
            forzado != null -> responder(x, forzado)
            ruta == "/" && x.requestMethod == "GET" -> responderRaiz(x)
            x.requestHeaders.getFirst("Authorization") != "Bearer $token" -> responder(x, 401)
            x.requestMethod == "PUT" -> {
                serie++
                bloques[ruta] = "e$serie" to cuerpo
                responder(x, 200, "{\"etag\":\"e$serie\"}".toByteArray(), "e$serie")
            }
            x.requestMethod == "GET" -> {
                val guardado = bloques[ruta]
                when {
                    guardado == null -> responder(x, 404)
                    x.requestHeaders.getFirst("If-None-Match") == "\"${guardado.first}\"" -> responder(x, 304, etag = guardado.first)
                    else -> responder(x, 200, guardado.second, guardado.first)
                }
            }
            x.requestMethod == "DELETE" -> {
                bloques.keys.removeAll { it.startsWith(ruta) }
                responder(x, 204)
            }
            else -> responder(x, 405)
        }
    }

    private fun responderRaiz(x: HttpExchange) = when (raiz) {
        Raiz.BUZON -> {
            x.responseHeaders.add("X-Buzon-Servicio", "cartera-conjunta")
            x.responseHeaders.add("X-Buzon-Version", "1")
            responder(x, 200, "Buzón de Cartera conjunta: en marcha.\n".toByteArray())
        }
        Raiz.BUZON_ANTIGUO -> responder(x, 200, "Buzón de Cartera conjunta: en marcha.\n".toByteArray())
        Raiz.OTRA_WEB -> responder(x, 200, "<!doctype html><title>Otra web</title>".toByteArray())
        Raiz.NADA -> responder(x, 404, "Not found".toByteArray())
    }

    private fun responder(x: HttpExchange, codigo: Int, cuerpo: ByteArray? = null, etag: String? = null) {
        destino?.let { x.responseHeaders.add("Location", it) }
        if (etag != null) {
            val raro = etagRaro
            if (raro != null) {
                x.responseHeaders.add("ETag", raro)
            } else {
                x.responseHeaders.add("ETag", "\"$etag\"")
                x.responseHeaders.add("X-Buzon-Etiqueta", etag)
            }
        }
        if (cuerpo == null) {
            x.sendResponseHeaders(codigo, -1)
        } else {
            x.sendResponseHeaders(codigo, cuerpo.size.toLong())
            x.responseBody.use { it.write(cuerpo) }
        }
        x.close()
    }

    private fun cliente(base: String = "http://127.0.0.1:${servidor.address.port}/") = ClienteBuzon(OkHttpClient(), base)

    private inline fun <reified E : Throwable> fallaCon(bloque: () -> Unit): E {
        try {
            bloque()
        } catch (e: Throwable) {
            assertTrue("Se esperaba ${E::class.simpleName} y llegó ${e::class.simpleName}", e is E)
            return e as E
        }
        fail("No lanzó ${E::class.simpleName}")
        throw AssertionError()
    }

    @Test
    fun subeBajaYPreguntaSiHaCambiado() {
        val c = cliente()
        assertTrue(c.bajar(idBuzon, token, "a", null) is Bajada.Vacio)

        val bloque = ByteArray(3000) { (it * 5).toByte() }
        val etag = c.subir(idBuzon, token, "a", bloque)
        assertEquals("e1", etag)

        val bajada = c.bajar(idBuzon, token, "a", null)
        assertTrue(bajada is Bajada.Nuevo)
        bajada as Bajada.Nuevo
        assertEquals("e1", bajada.etag)
        assertTrue(bloque.contentEquals(bajada.sobre))

        assertTrue(c.bajar(idBuzon, token, "a", "e1") is Bajada.SinCambios)
        assertTrue(c.bajar(idBuzon, token, "a", "otra") is Bajada.Nuevo)
        assertTrue(c.bajar(idBuzon, token, "b", null) is Bajada.Vacio)

        c.borrar(idBuzon, token)
        assertTrue(c.bajar(idBuzon, token, "a", "e1") is Bajada.Vacio)
    }

    @Test
    fun pideAlHuecoDelBuzonConElTokenEnLaCabecera() {
        val c = cliente()
        c.subir(idBuzon, token, "b", ByteArray(4))
        c.bajar(idBuzon, token, "b", null)
        c.borrar(idBuzon, token)
        assertEquals(
            listOf(
                "PUT /v1/buzones/$idBuzon/b Bearer $token",
                "GET /v1/buzones/$idBuzon/b Bearer $token",
                "DELETE /v1/buzones/$idBuzon Bearer $token",
            ),
            vistas,
        )
    }

    @Test
    fun laDireccionBaseValeConBarraFinalYSinElla() {
        val sinBarra = cliente("http://127.0.0.1:${servidor.address.port}")
        sinBarra.subir(idBuzon, token, "a", ByteArray(4))
        assertEquals("PUT /v1/buzones/$idBuzon/a Bearer $token", vistas.single())
    }

    @Test
    fun entiendeUnaEtiquetaDebilOSinLaCabeceraPropia() {
        val c = cliente()
        c.subir(idBuzon, token, "a", ByteArray(4))
        etagRaro = "W/\"e1\""
        assertEquals("e1", (c.bajar(idBuzon, token, "a", null) as Bajada.Nuevo).etag)
        etagRaro = "\"e1\""
        assertEquals("e1", (c.bajar(idBuzon, token, "a", null) as Bajada.Nuevo).etag)
        // Sin etiqueta que se entienda no hay forma de saber si el bloque cambia: es un fallo del servicio.
        etagRaro = "\"con espacio\""
        assertEquals(200, fallaCon<ErrorBuzon.Servicio> { c.bajar(idBuzon, token, "a", null) }.codigo)
    }

    @Test
    fun cadaRespuestaDeErrorTieneSuFallo() {
        val c = cliente()
        fallaCon<ErrorBuzon.NoAutorizado> { c.subir(idBuzon, "x".repeat(43), "a", ByteArray(4)) }
        fallaCon<ErrorBuzon.NoAutorizado> { c.bajar(idBuzon, "x".repeat(43), "a", null) }
        forzar = 507
        fallaCon<ErrorBuzon.Lleno> { c.subir(idBuzon, token, "a", ByteArray(4)) }
        forzar = 413
        fallaCon<ErrorBuzon.DemasiadoGrande> { c.subir(idBuzon, token, "a", ByteArray(4)) }
        forzar = 500
        assertEquals(500, fallaCon<ErrorBuzon.Servicio> { c.bajar(idBuzon, token, "a", null) }.codigo)
        assertEquals(500, fallaCon<ErrorBuzon.Servicio> { c.borrar(idBuzon, token) }.codigo)
    }

    @Test
    fun noSigueRedireccionesParaQueElTokenNoSalgaAOtraDireccion() {
        val c = ClienteBuzon(ClienteBuzon.httpPorDefecto(), "http://127.0.0.1:${servidor.address.port}/")
        forzar = 302
        destino = "http://127.0.0.1:${servidor.address.port}/otra"
        assertEquals(302, fallaCon<ErrorBuzon.Servicio> { c.bajar(idBuzon, token, "a", null) }.codigo)
        assertEquals(302, fallaCon<ErrorBuzon.Servicio> { c.subir(idBuzon, token, "a", ByteArray(4)) }.codigo)
        // Una petición por llamada: ninguna a la dirección a la que mandaba la respuesta.
        assertEquals(2, vistas.size)
        assertTrue(vistas.none { it.contains("/otra") })
    }

    @Test
    fun unBloqueQueNoCabeNoSeEnvia() {
        val c = cliente()
        fallaCon<ErrorBuzon.DemasiadoGrande> { c.subir(idBuzon, token, "a", ByteArray(LimitesBuzon.MAXIMO_BLOQUE + 1)) }
        assertTrue(vistas.isEmpty())
    }

    @Test
    fun sinServidorEsUnFalloDeRedQueNoCitaElBuzonNiElToken() {
        val c = cliente()
        servidor.stop(0)
        val e = fallaCon<ErrorBuzon.Red> { c.bajar(idBuzon, token, "a", null) }
        assertNull(e.cause)
        assertFalse(e.toString().contains(idBuzon))
        assertFalse(e.toString().contains(token))
    }

    @Test
    fun laPruebaReconoceAlBuzonSinEnsenarleNada() {
        val c = cliente()
        assertEquals(PruebaBuzon.EsElBuzon, c.probar())
        // Un buzón desplegado antes de que la raíz llevara su cabecera también vale: lo dice su texto.
        raiz = Raiz.BUZON_ANTIGUO
        assertEquals(PruebaBuzon.EsElBuzon, c.probar())
        // Sin token ni identificador del buzón: solo la raíz.
        assertEquals(listOf("GET / null", "GET / null"), vistas)
    }

    @Test
    fun otraWebUnErrorOUnaRedireccionNoSonElBuzon() {
        val c = ClienteBuzon(ClienteBuzon.httpPorDefecto(), "http://127.0.0.1:${servidor.address.port}")
        raiz = Raiz.OTRA_WEB
        assertEquals(PruebaBuzon.NoEsElBuzon(200), c.probar())
        raiz = Raiz.NADA
        assertEquals(PruebaBuzon.NoEsElBuzon(404), c.probar())
        forzar = 301
        destino = "http://127.0.0.1:${servidor.address.port}/otra"
        assertEquals(PruebaBuzon.NoEsElBuzon(301), c.probar())
        assertTrue(vistas.none { it.contains("/otra") })
    }

    @Test
    fun sinServidorLaPruebaDiceQueNoRespondeSinLanzar() {
        val c = cliente()
        servidor.stop(0)
        val prueba = c.probar()
        assertTrue(prueba is PruebaBuzon.SinRespuesta)
        assertFalse((prueba as PruebaBuzon.SinRespuesta).tipo.isEmpty())
    }

    @Test
    fun fueraDeEsteEquipoSoloValeHttps() {
        fallaCon<IllegalArgumentException> { ClienteBuzon(OkHttpClient(), "http://buzon.example/") }
        ClienteBuzon(OkHttpClient(), "https://buzon.example/")
    }
}
