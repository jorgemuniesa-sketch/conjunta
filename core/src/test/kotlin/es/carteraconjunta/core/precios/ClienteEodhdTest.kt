package es.carteraconjunta.core.precios

import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.math.BigDecimal
import java.time.LocalDate

class ClienteEodhdTest {

    // Clave inventada; se busca en todos los mensajes de error.
    private val token = "clave-inventada-0123456789abcdef"
    private val fondo = Fondo("IE00B4L5Y983", "EUNL", "Fondo de prueba", Indice.WORLD, BigDecimal("0.20"))
    private val desde = LocalDate.parse("2026-09-28")
    private val hasta = LocalDate.parse("2026-10-02")

    private lateinit var servidor: MockWebServer
    private val http = OkHttpClient()

    @Before
    fun arrancar() {
        servidor = MockWebServer()
        servidor.start()
    }

    @After
    fun parar() {
        servidor.close()
    }

    private fun cliente(okHttp: OkHttpClient = http) = ClienteEodhd(okHttp, token, servidor.url("/api/").toString())

    private fun grabada(nombre: String) = javaClass.getResource("/precios/$nombre")!!.readText()

    private fun responder(codigo: Int, cuerpo: String = "") {
        servidor.enqueue(MockResponse.Builder().code(codigo).body(cuerpo).build())
    }

    private inline fun <reified E : ErrorEodhd> fallaCon(bloque: () -> Unit): E {
        try {
            bloque()
        } catch (e: ErrorEodhd) {
            assertTrue("Se esperaba ${E::class.simpleName} y llegó ${e::class.simpleName}", e is E)
            sinClave(e)
            return e as E
        }
        fail("No lanzó ${E::class.simpleName}")
        throw AssertionError()
    }

    private fun sinClave(e: Throwable) {
        val traza = StringWriter().also { e.printStackTrace(PrintWriter(it)) }.toString()
        assertFalse("La clave aparece en la traza: $traza", traza.contains(token))
        assertFalse(e.toString().contains(token))
        assertEquals(null, e.cause)
    }

    @Test
    fun pideElTickerDeXetraConElTramoYLaClave() {
        responder(200, grabada("eod_vacio.json"))
        cliente().cierres(fondo, desde, hasta)

        val url = servidor.takeRequest().url
        assertEquals("/api/eod/EUNL.XETRA", url.encodedPath)
        assertEquals(token, url.queryParameter("api_token"))
        assertEquals("json", url.queryParameter("fmt"))
        assertEquals("d", url.queryParameter("period"))
        assertEquals("2026-09-28", url.queryParameter("from"))
        assertEquals("2026-10-02", url.queryParameter("to"))
    }

    @Test
    fun leeElCierreSinAjustarComoBigDecimal() {
        responder(200, grabada("eod_eunl.json"))
        val precios = cliente().cierres(fondo, desde, hasta)

        // 25/09 queda fuera del tramo, 30/09 no tiene cierre y 02/10 viene repetido.
        assertEquals(
            listOf("2026-09-28", "2026-09-29", "2026-10-01", "2026-10-02").map(LocalDate::parse),
            precios.map { it.fecha },
        )
        assertEquals(BigDecimal("101.8650"), precios[0].precio)
        assertEquals(BigDecimal("102.1"), precios[1].precio)
        // Más cifras de las que guarda un Double: prueba que no se pasa por Double.
        assertEquals(BigDecimal("0.1234567890123456789"), precios[2].precio)
        assertEquals(BigDecimal("101.3399"), precios[3].precio)
        assertTrue(precios.all { it.isin == "IE00B4L5Y983" && it.fuente == FuentePrecio.EODHD })
    }

    @Test
    fun respuestaVaciaNoEsError() {
        responder(200, grabada("eod_vacio.json"))
        assertTrue(cliente().cierres(fondo, desde, hasta).isEmpty())
    }

    @Test
    fun tokenInvalido() {
        responder(401, "Unauthenticated")
        val e = fallaCon<ErrorEodhd.TokenInvalido> { cliente().cierres(fondo, desde, hasta) }
        assertTrue(e.detieneLaPasada)
    }

    @Test
    fun limiteDiarioSuperado() {
        responder(402, "API Rate Limit Exceeded.")
        val e = fallaCon<ErrorEodhd.LimiteSuperado> { cliente().cierres(fondo, desde, hasta) }
        assertEquals(402, e.codigoHttp)
        assertTrue(e.detieneLaPasada)
    }

    @Test
    fun limitePorMinutoSuperado() {
        servidor.enqueue(MockResponse.Builder().code(429).setHeader("Retry-After", "30").build())
        fallaCon<ErrorEodhd.LimiteSuperado> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun fondoNoEncontrado() {
        responder(404, "Ticker Not Found.")
        val e = fallaCon<ErrorEodhd.FondoNoEncontrado> { cliente().cierres(fondo, desde, hasta) }
        assertFalse(e.detieneLaPasada)
    }

    @Test
    fun claveSinAccesoAlFondo() {
        responder(403, "Forbidden")
        fallaCon<ErrorEodhd.SinAcceso> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun errorDelServidorSeTrataComoDeRed() {
        responder(503, "Service Unavailable")
        fallaCon<ErrorEodhd.ErrorRed> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun codigoInesperado() {
        responder(418)
        fallaCon<ErrorEodhd.RespuestaInvalida> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun respuestaQueNoEsUnaLista() {
        responder(200, grabada("eod_no_es_lista.json"))
        fallaCon<ErrorEodhd.RespuestaInvalida> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun respuestaQueNoEsJson() {
        responder(200, "<html>mantenimiento</html>")
        fallaCon<ErrorEodhd.RespuestaInvalida> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun fechaConOtroFormato() {
        responder(200, grabada("eod_fecha_mala.json"))
        fallaCon<ErrorEodhd.RespuestaInvalida> { cliente().cierres(fondo, desde, hasta) }
    }

    @Test
    fun sinConexion() {
        val cliente = cliente()
        servidor.close()
        fallaCon<ErrorEodhd.ErrorRed> { cliente.cierres(fondo, desde, hasta) }
    }

    @Test
    fun laUrlDeUnaExcepcionDeOkHttpNoLlegaAlMensaje() {
        // Simula una excepción de red cuyo mensaje lleva la URL completa, con la clave.
        val chivato = OkHttpClient.Builder()
            .addInterceptor { cadena -> throw IOException("fallo leyendo ${cadena.request().url}") }
            .build()
        fallaCon<ErrorEodhd.ErrorRed> { cliente(chivato).cierres(fondo, desde, hasta) }
    }

    @Test
    fun tickerNoValidoNoGastaLlamada() {
        val raro = fondo.copy(ticker = "EUNL/../x")
        fallaCon<ErrorEodhd.FondoNoEncontrado> { cliente().cierres(raro, desde, hasta) }
        val vacio = fondo.copy(ticker = " ")
        fallaCon<ErrorEodhd.FondoNoEncontrado> { cliente().cierres(vacio, desde, hasta) }
        assertEquals(0, servidor.requestCount)
    }

    @Test
    fun tickerEnMinusculasSeNormaliza() {
        responder(200, grabada("eod_vacio.json"))
        cliente().cierres(fondo.copy(ticker = " eunl "), desde, hasta)
        assertEquals("/api/eod/EUNL.XETRA", servidor.takeRequest().url.encodedPath)
    }

    @Test(expected = IllegalArgumentException::class)
    fun claveVaciaNoSeAdmite() {
        ClienteEodhd(http, " ", servidor.url("/api/").toString())
    }
}
