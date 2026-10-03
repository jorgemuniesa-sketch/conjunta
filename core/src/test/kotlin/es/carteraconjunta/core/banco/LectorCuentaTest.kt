package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class LectorCuentaTest {
    // 23:30 en Madrid del 2 de octubre = 21:30 UTC del mismo día.
    private val reloj = Clock.fixed(Instant.parse("2026-10-02T21:30:00Z"), ZoneOffset.UTC)
    private lateinit var servidor: MockWebServer
    private lateinit var lector: LectorCuenta

    @Before
    fun preparar() {
        servidor = MockWebServer().apply { start() }
        lector = LectorCuenta(ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, servidor.url("/").toString(), reloj = reloj), reloj)
    }

    @After
    fun cerrar() = servidor.close()

    private fun responder(cuerpo: String, codigo: Int = 200) =
        servidor.enqueue(MockResponse.Builder().code(codigo).body(cuerpo).build())

    private fun encolarLecturaCompleta() {
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("movimientos_p1.json"))
        responder(Utiles.recurso("movimientos_p2.json"))
        responder(Utiles.recurso("movimientos_p3.json"))
    }

    @Test
    fun `lee saldo y movimientos de los ultimos 10 dias`() {
        encolarLecturaCompleta()
        val lectura = lector.leer("cuenta-1", "uid-1", moneda = "EUR")
        val saldo = lectura.saldo!!
        assertEquals(Dinero(123457), saldo.importe)
        assertEquals("ITBD", saldo.tipo)
        assertEquals(LocalDate.of(2026, 10, 2), saldo.fecha)
        assertEquals(6, lectura.movimientos.size)
        assertEquals(4, lectura.peticiones)
        assertTrue(lectura.completa)
        assertEquals("/accounts/uid-1/balances", servidor.takeRequest().url.encodedPath)
        val movimientos = servidor.takeRequest()
        assertEquals("2026-09-22", movimientos.url.queryParameter("date_from"))
        assertEquals("2026-10-02", movimientos.url.queryParameter("date_to"))
        assertNull(movimientos.headers["Psu-Ip-Address"])
    }

    @Test
    fun `una lectura completa dice su ventana y desde que dia se pueden dar bajas`() {
        encolarLecturaCompleta()
        val lectura = lector.leer("cuenta-1", "uid-1")
        assertEquals(LocalDate.of(2026, 9, 22), lectura.desde)
        assertEquals(LocalDate.of(2026, 10, 2), lectura.hasta)
        assertEquals(VentanaBajas(LocalDate.of(2026, 9, 25), LocalDate.of(2026, 10, 2)), lectura.bajas)
    }

    @Test
    fun `una lectura que se queda sin paginas no es completa ni da bajas, y la siguiente vuelve a pedirlo todo`() {
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("movimientos_p1.json"))
        responder(Utiles.recurso("movimientos_p2.json"))
        // Quedaba la tercera página, pero solo había dos peticiones para movimientos.
        val lectura = lector.leer("cuenta-1", "uid-1", maxPaginas = 2)
        assertFalse(lectura.completa)
        assertNull(lectura.bajas)
        assertEquals(3, lectura.peticiones)
        // Lo que llegó se devuelve para guardarlo: no se pierde, pero la cuenta no cuenta como leída.
        assertEquals(4, lectura.movimientos.size)
        assertEquals(LocalDate.of(2026, 9, 22), lectura.desde)

        // La siguiente pasada pide la misma ventana desde el principio, sin clave de continuación.
        encolarLecturaCompleta()
        val otra = lector.leer("cuenta-1", "uid-1")
        assertTrue(otra.completa)
        assertEquals(6, otra.movimientos.size)
        repeat(4) { servidor.takeRequest() }
        val primera = servidor.takeRequest()
        assertEquals("2026-09-22", primera.url.queryParameter("date_from"))
        assertNull(primera.url.queryParameter("continuation_key"))
    }

    @Test
    fun `un error a media paginacion no devuelve una lectura a medias`() {
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("movimientos_p1.json"))
        responder(Utiles.recurso("error_limite.json"), 429)
        assertThrows(ErrorBanco.LimiteBanco::class.java) { lector.leer("cuenta-1", "uid-1") }
    }

    @Test
    fun `una lectura sin movimientos no da bajas`() {
        responder(Utiles.recurso("saldos.json"))
        responder("""{"transactions":[],"continuation_key":null}""")
        val lectura = lector.leer("cuenta-1", "uid-1")
        assertTrue(lectura.completa)
        assertNull(lectura.bajas)
    }

    @Test
    fun `leer dos veces da los mismos identificadores`() {
        encolarLecturaCompleta()
        encolarLecturaCompleta()
        val primera = lector.leer("cuenta-1", "uid-1").movimientos.map { it.id }
        val segunda = lector.leer("cuenta-1", "uid-1").movimientos.map { it.id }
        assertEquals(primera, segunda)
    }

    @Test
    fun `con el usuario delante manda las cabeceras en todas las peticiones`() {
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("movimientos_p3.json"))
        val presencia = CabecerasPsu(ipAddress = "192.0.2.10", userAgent = "CarteraConjunta/1")
        lector.leer("cuenta-1", "uid-1", presencia = presencia, cabecerasRequeridas = listOf("Psu-Ip-Address", "Psu-User-Agent"))
        repeat(2) { assertEquals("192.0.2.10", servidor.takeRequest().headers["Psu-Ip-Address"]) }
    }

    @Test
    fun `si el banco rechaza las cabeceras repite como lectura de fondo`() {
        responder("""{"message":"Required PSU header is not provided","code":422,"error":"PSU_HEADER_NOT_PROVIDED"}""", 422)
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("movimientos_p3.json"))
        val lectura = lector.leer("cuenta-1", "uid-1", presencia = CabecerasPsu(ipAddress = "192.0.2.10"))
        assertEquals(3, lectura.peticiones)
        assertEquals("192.0.2.10", servidor.takeRequest().headers["Psu-Ip-Address"])
        assertNull(servidor.takeRequest().headers["Psu-Ip-Address"])
        assertNull(servidor.takeRequest().headers["Psu-Ip-Address"])
    }

    @Test
    fun `historial completo al conectar`() {
        responder("""{"balances":[]}""")
        responder(Utiles.recurso("movimientos_p3.json"))
        val lectura = lector.leerHistorial("cuenta-1", "uid-1")
        assertNull(lectura.saldo)
        assertEquals(2, lectura.movimientos.size)
        // El historial no tiene ventana: no se da de baja nada.
        assertNull(lectura.desde)
        assertNull(lectura.bajas)
        servidor.takeRequest()
        assertEquals("longest", servidor.takeRequest().url.queryParameter("strategy"))
    }

    @Test
    fun `la sesion caducada y el limite llegan tipados a la app`() {
        responder(Utiles.recurso("error_caducada.json"), 401)
        assertThrows(ErrorBanco.SesionCaducada::class.java) { lector.leer("cuenta-1", "uid-1") }
        responder(Utiles.recurso("saldos.json"))
        responder(Utiles.recurso("error_limite.json"), 429)
        assertThrows(ErrorBanco.LimiteBanco::class.java) { lector.leer("cuenta-1", "uid-1") }
    }
}
