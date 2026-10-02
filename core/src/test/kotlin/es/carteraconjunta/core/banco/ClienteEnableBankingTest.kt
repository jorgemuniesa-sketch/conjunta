package es.carteraconjunta.core.banco

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.Signature
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64

class ClienteEnableBankingTest {
    private val ahora = Instant.parse("2026-10-02T08:00:00Z")
    private lateinit var servidor: MockWebServer
    private lateinit var cliente: ClienteEnableBanking

    @Before
    fun preparar() {
        servidor = MockWebServer().apply { start() }
        cliente = ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, servidor.url("/").toString(), reloj = Clock.fixed(ahora, ZoneOffset.UTC))
    }

    @After
    fun cerrar() = servidor.close()

    private fun responder(cuerpo: String, codigo: Int = 200) =
        servidor.enqueue(MockResponse.Builder().code(codigo).setHeader("Content-Type", "application/json").body(cuerpo).build())

    private fun recibida(): RecordedRequest = servidor.takeRequest()

    private fun jwtValido(peticion: RecordedRequest): Boolean {
        val token = peticion.headers["Authorization"]!!.removePrefix("Bearer ")
        val (c, p, f) = token.split('.')
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(Utiles.par.public)
            update("$c.$p".toByteArray())
            verify(Base64.getUrlDecoder().decode(f))
        }
    }

    @Test
    fun `lista bancos y busca Trade Republic en Alemania si no esta en Espana`() {
        responder(Utiles.recurso("aspsps_es.json"))
        responder(Utiles.recurso("aspsps_de.json"))
        val banco = cliente.buscarBanco("Trade Republic", listOf("ES", "DE"))!!
        assertEquals("Trade Republic", banco.nombre)
        assertEquals("DE", banco.pais)
        assertEquals(Duration.ofDays(90), banco.permisoMaximo)
        val es = recibida()
        assertEquals("GET", es.method)
        assertEquals("/aspsps", es.url.encodedPath)
        assertEquals("ES", es.url.queryParameter("country"))
        assertEquals("personal", es.url.queryParameter("psu_type"))
        assertTrue(jwtValido(es))
        assertEquals("DE", recibida().url.queryParameter("country"))
        assertEquals(2, cliente.peticiones)
    }

    @Test
    fun `lee los dias de permiso y las cabeceras que exige el banco`() {
        responder(Utiles.recurso("aspsps_es.json"))
        val ibercaja = cliente.bancos("es").single { it.nombre == "Ibercaja" }
        assertEquals(Duration.ofDays(180), ibercaja.permisoMaximo)
        assertEquals(listOf("Psu-Ip-Address", "Psu-User-Agent"), ibercaja.cabecerasPsuRequeridas)
        assertFalse(ibercaja.beta)
    }

    @Test
    fun `inicia la autorizacion con state aleatorio y el maximo de dias del banco`() {
        responder("""{"url":"https://example.invalid/ais/start?sessionid=x","authorization_id":"a-1","psu_id_hash":"h"}""")
        val banco = Banco("Ibercaja", "ES", Duration.ofDays(180), emptyList(), false, null)
        val autorizacion = cliente.iniciarAutorizacion(banco, "https://example.invalid/vuelta")
        assertEquals("https://example.invalid/ais/start?sessionid=x", autorizacion.url)
        assertTrue(autorizacion.state.length >= 40)
        val peticion = recibida()
        assertEquals("POST", peticion.method)
        assertEquals("/auth", peticion.url.encodedPath)
        val cuerpo = Json.parseToJsonElement(peticion.body!!.utf8()).jsonObject
        assertEquals(autorizacion.state, cuerpo["state"]!!.jsonPrimitive.content)
        assertEquals("https://example.invalid/vuelta", cuerpo["redirect_url"]!!.jsonPrimitive.content)
        assertEquals("personal", cuerpo["psu_type"]!!.jsonPrimitive.content)
        assertEquals("Ibercaja", cuerpo["aspsp"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("ES", cuerpo["aspsp"]!!.jsonObject["country"]!!.jsonPrimitive.content)
        val hasta = Instant.parse(cuerpo["access"]!!.jsonObject["valid_until"]!!.jsonPrimitive.content)
        assertEquals(autorizacion.validoHasta, hasta)
        assertTrue(hasta <= ahora.plus(Duration.ofDays(180)))
        assertTrue(hasta > ahora.plus(Duration.ofDays(179)))
        assertTrue(ClienteEnableBanking.nuevoState() != ClienteEnableBanking.nuevoState())
    }

    @Test
    fun `crea la sesion con sus cuentas`() {
        responder(Utiles.recurso("sesion.json"))
        val sesion = cliente.crearSesion("codigo-inventado")
        assertEquals("""{"code":"codigo-inventado"}""", recibida().body!!.utf8())
        assertEquals("Ibercaja", sesion.banco)
        assertEquals(Instant.parse("2027-03-31T10:00:00Z"), sesion.validaHasta)
        val (abierta, bloqueada) = sesion.cuentas
        assertEquals("acc0000a-0000-4000-8000-00000000000a", abierta.uid)
        assertEquals("hash-inventado-cuenta-conjunta", abierta.hashIdentificacion)
        assertEquals("4321", abierta.ibanUltimos4)
        assertEquals("EUR", abierta.moneda)
        assertNull(bloqueada.uid)
        assertNull(bloqueada.ibanUltimos4)
        assertFalse(sesion.toString().contains(sesion.sessionId))
    }

    @Test
    fun `estado de la sesion y borrado`() {
        responder("""{"status":"REVOKED","access":{"valid_until":"2027-03-31T10:00:00+00:00"},"accounts":["u1"],"accounts_data":[{"uid":"u1","identification_hash":"h1","identification_hashes":["h1"]}],"aspsp":{"name":"Ibercaja","country":"ES"},"psu_type":"personal","psu_id_hash":"x","created":"2026-10-01T00:00:00+00:00"}""")
        responder("""{"message":"OK"}""")
        val info = cliente.infoSesion("sesion-inventada")
        assertEquals(EstadoSesion.REVOKED, info.estado)
        assertTrue(info.estado.terminada)
        assertEquals(mapOf("u1" to "h1"), info.hashesCuentas)
        cliente.borrarSesion("sesion-inventada")
        assertEquals("/sessions/sesion-inventada", recibida().url.encodedPath)
        val borrado = recibida()
        assertEquals("DELETE", borrado.method)
        assertEquals("/sessions/sesion-inventada", borrado.url.encodedPath)
    }

    @Test
    fun `pagina con continuation_key hasta que no viene, aunque una pagina llegue vacia`() {
        responder(Utiles.recurso("movimientos_p1.json"))
        responder(Utiles.recurso("movimientos_p2.json"))
        responder(Utiles.recurso("movimientos_p3.json"))
        val lectura = cliente.transacciones("uid-1", LocalDate.of(2026, 9, 22), LocalDate.of(2026, 10, 2))
        assertEquals(7, lectura.transacciones.size)
        assertEquals(3, lectura.peticiones)
        assertTrue(lectura.completa)
        val primera = recibida()
        assertEquals("/accounts/uid-1/transactions", primera.url.encodedPath)
        assertEquals("2026-09-22", primera.url.queryParameter("date_from"))
        assertEquals("2026-10-02", primera.url.queryParameter("date_to"))
        assertNull(primera.url.queryParameter("continuation_key"))
        assertNull(primera.url.queryParameter("strategy"))
        assertEquals("clave-pagina-2", recibida().url.queryParameter("continuation_key"))
        val tercera = recibida()
        assertEquals("clave-pagina-3", tercera.url.queryParameter("continuation_key"))
        assertEquals("2026-09-22", tercera.url.queryParameter("date_from"))
    }

    @Test
    fun `para si el banco repite la misma pagina con otra clave, como Trade Republic`() {
        fun pagina(clave: String) = """{"transactions":[
            {"transaction_amount":{"currency":"EUR","amount":"30.00"},"credit_debit_indicator":"DBIT","status":"BOOK","booking_date":"2026-09-28"},
            {"transaction_amount":{"currency":"EUR","amount":"30.00"},"credit_debit_indicator":"DBIT","status":"BOOK","booking_date":"2026-09-28"}
            ],"continuation_key":"$clave"}"""
        responder(pagina("k1"))
        responder(pagina("k2"))
        responder(pagina("k3"))
        val lectura = cliente.transacciones("uid-tr", null, null)
        assertEquals(2, lectura.transacciones.size)
        assertEquals(2, lectura.peticiones)
        assertTrue(lectura.completa)
        assertEquals(2, NormalizarMovimientos.normalizar("tr", lectura.transacciones).map { it.id }.toSet().size)
    }

    @Test
    fun `para si el banco repite la clave de continuacion`() {
        responder("""{"transactions":[],"continuation_key":"misma"}""")
        responder("""{"transactions":[],"continuation_key":"misma"}""")
        val lectura = cliente.transacciones("uid-1", null, null)
        assertEquals(2, lectura.peticiones)
        assertTrue(lectura.completa)
    }

    @Test
    fun `se corta en el maximo de paginas y lo dice`() {
        responder(Utiles.recurso("movimientos_p1.json"))
        responder(Utiles.recurso("movimientos_p2.json"))
        val lectura = cliente.transacciones("uid-1", null, null, maxPaginas = 2)
        assertFalse(lectura.completa)
        assertEquals(2, lectura.peticiones)
        assertEquals(2, servidor.requestCount)
    }

    @Test
    fun `historial completo con la estrategia longest`() {
        responder(Utiles.recurso("movimientos_p3.json"))
        cliente.transacciones("uid-1", null, LocalDate.of(2026, 10, 2), estrategia = Estrategia.LONGEST)
        val peticion = recibida()
        assertEquals("longest", peticion.url.queryParameter("strategy"))
        assertNull(peticion.url.queryParameter("date_to"))
    }

    @Test
    fun `manda las cabeceras de presencia del usuario`() {
        responder(Utiles.recurso("movimientos_p3.json"))
        val psu = CabecerasPsu(ipAddress = "192.0.2.10", userAgent = "CarteraConjunta/1").todas()
        cliente.transacciones("uid-1", null, null, psu)
        val peticion = recibida()
        assertEquals("192.0.2.10", peticion.headers["Psu-Ip-Address"])
        assertEquals("CarteraConjunta/1", peticion.headers["Psu-User-Agent"])
    }

    @Test
    fun `sesion caducada`() {
        responder(Utiles.recurso("error_caducada.json"), 401)
        val e = assertThrows(ErrorBanco.SesionCaducada::class.java) { cliente.saldo("uid-1") }
        assertEquals("EXPIRED_SESSION", e.codigo)
    }

    @Test
    fun `sesion revocada o inexistente tambien obliga a reconectar`() {
        responder("""{"message":"Session is revoked","code":401,"error":"REVOKED_SESSION"}""", 401)
        responder("""{"message":"No session found","code":404,"error":"SESSION_DOES_NOT_EXIST"}""", 404)
        assertThrows(ErrorBanco.SesionCaducada::class.java) { cliente.transacciones("uid-1", null, null) }
        assertThrows(ErrorBanco.SesionCaducada::class.java) { cliente.infoSesion("s") }
    }

    @Test
    fun `limite del banco`() {
        responder(Utiles.recurso("error_limite.json"), 429)
        val e = assertThrows(ErrorBanco.LimiteBanco::class.java) { cliente.transacciones("uid-1", null, null) }
        assertEquals("ASPSP_RATE_LIMIT_EXCEEDED", e.codigo)
    }

    @Test
    fun `un 429 sin cuerpo tambien es limite`() {
        responder("", 429)
        assertThrows(ErrorBanco.LimiteBanco::class.java) { cliente.saldo("uid-1") }
    }

    @Test
    fun `clave o aplicacion no valida`() {
        responder("""{"message":"Unauthorized access","code":401,"error":"UNAUTHORIZED_ACCESS"}""", 401)
        responder("""{"message":"Redirect URI not allowed","code":400,"error":"REDIRECT_URI_NOT_ALLOWED"}""", 400)
        assertThrows(ErrorBanco.AplicacionNoValida::class.java) { cliente.bancos("ES") }
        val banco = Banco("Ibercaja", "ES", null, emptyList(), false, null)
        val e = assertThrows(ErrorBanco.AplicacionNoValida::class.java) { cliente.iniciarAutorizacion(banco, "app://vuelta") }
        assertEquals("REDIRECT_URI_NOT_ALLOWED", e.codigo)
    }

    @Test
    fun `otros errores de la API y respuestas rotas`() {
        responder("""{"message":"Error interacting with ASPSP","code":400,"error":"ASPSP_ERROR"}""", 400)
        responder("esto no es JSON")
        assertEquals("ASPSP_ERROR", assertThrows(ErrorBanco.ErrorApi::class.java) { cliente.saldo("u") }.codigo)
        assertThrows(ErrorBanco.RespuestaNoValida::class.java) { cliente.saldo("u") }
    }

    @Test
    fun `error de red`() {
        val url = servidor.url("/").toString()
        servidor.close()
        val sinServidor = ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, url)
        assertThrows(ErrorBanco.ErrorRed::class.java) { sinServidor.bancos("ES") }
    }

    @Test
    fun `reutiliza el JWT mientras vale`() {
        responder(Utiles.recurso("aspsps_de.json"))
        responder(Utiles.recurso("aspsps_de.json"))
        cliente.bancos("DE")
        cliente.bancos("DE")
        assertEquals(recibida().headers["Authorization"], recibida().headers["Authorization"])
    }
}
