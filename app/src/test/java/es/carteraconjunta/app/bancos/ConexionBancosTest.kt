package es.carteraconjunta.app.bancos

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ErrorBanco
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConexionBancosTest {

    private val e = Entorno()
    private val dao = e.db.bancos()

    @After
    fun cerrar() = e.close()

    @Test
    fun sinClaveNoSeConecta() = runTest {
        val error = runCatching { e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA) }.exceptionOrNull()
        assertTrue(error is SinClaveBanco)
        assertEquals(0, e.servidor.requestCount)
    }

    @Test
    fun iniciarPideLaAutorizacionConLaDireccionDeVueltaYGuardaElState() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        val url = e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        assertEquals("https://example.invalid/ais/start?sessionid=inventada", url)

        val aspsps = e.recibida()
        assertEquals("/aspsps", aspsps.url.encodedPath)
        assertEquals("ES", aspsps.url.queryParameter("country"))
        val auth = e.recibida()
        assertEquals("/auth", auth.url.encodedPath)
        val cuerpo = auth.body!!.utf8()
        assertTrue(cuerpo.contains("\"redirect_url\":\"${ConexionBancos.URL_VUELTA}\""))
        assertTrue(ConexionBancos.URL_VUELTA.startsWith("https://"))

        val pendiente = e.sesiones.pendiente()!!
        assertTrue(cuerpo.contains("\"state\":\"${pendiente.state}\""))
        assertEquals(Persona.P1, pendiente.persona)
        assertEquals("Ibercaja", pendiente.banco)
        assertEquals(listOf("Psu-Ip-Address", "Psu-User-Agent"), pendiente.cabecerasRequeridas)
        // La autorización pendiente no viaja al otro móvil.
        assertTrue(e.secretos.compartidos().keys.none { it.contains("pendiente") })
    }

    @Test
    fun tradeRepublicSeBuscaEnAlemaniaSiNoEstaEnEspana() = runTest {
        e.conClave(Persona.P2)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.ASPSPS_DE)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P2, BancoConocido.TRADE_REPUBLIC)
        assertEquals("ES", e.recibida().url.queryParameter("country"))
        assertEquals("DE", e.recibida().url.queryParameter("country"))
        assertEquals("DE", e.sesiones.pendiente()!!.pais)
        assertEquals("Trade Republic", e.sesiones.pendiente()!!.banco)
    }

    @Test
    fun bancoQueNoApareceDaUnErrorClaro() = runTest {
        e.conClave(Persona.P1)
        e.responder("""{"aspsps": []}""")
        e.responder("""{"aspsps": []}""")
        val error = runCatching { e.conexion.iniciar(Persona.P1, BancoConocido.TRADE_REPUBLIC) }.exceptionOrNull()
        assertTrue(error is BancoNoEncontrado)
        assertNull(e.sesiones.pendiente())
    }

    @Test
    fun vueltaCompletaGuardaCuentasSesionesEHistorial() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val state = e.sesiones.pendiente()!!.state
        e.vaciar()

        e.responder(Respuestas.SESION_IBERCAJA)
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.MOVIMIENTOS_P1)
        e.responder(Respuestas.MOVIMIENTOS_P2)
        e.responder(Respuestas.MOVIMIENTOS_P3)
        val r = e.conexion.completar("carteraconjunta://vuelta?code=codigo-inventado&state=$state", presencia = null)

        r as ConexionBancos.Resultado.Conectado
        assertEquals(1, r.cuentas)
        assertEquals(1, r.sinAcceso)
        assertEquals(6, r.movimientos)
        assertTrue(r.avisos.isEmpty())

        val sesion = e.recibida()
        assertEquals("/sessions", sesion.url.encodedPath)
        assertTrue(sesion.body!!.utf8().contains("codigo-inventado"))
        assertEquals("/accounts/${Respuestas.UID_IBERCAJA}/balances", e.recibida().url.encodedPath)
        val historial = e.recibida()
        assertEquals("longest", historial.url.queryParameter("strategy"))
        assertNull(historial.url.queryParameter("date_from"))
        assertEquals("clave-pagina-2", e.recibida().url.queryParameter("continuation_key"))
        assertEquals("clave-pagina-3", e.recibida().url.queryParameter("continuation_key"))

        val id = RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA)
        val cuenta = dao.cuenta(id)!!
        assertEquals("Ibercaja", cuenta.bank)
        assertEquals("conjunta", cuenta.owner)
        assertEquals("p1", cuenta.connectedBy)
        assertEquals(123457L, cuenta.balanceCents)
        assertEquals("activa", cuenta.status)
        assertNotNull(cuenta.lastSync)
        assertEquals("[\"Psu-Ip-Address\",\"Psu-User-Agent\"]", cuenta.psuHeaders)
        assertEquals(6, dao.movimientosDeCuenta(id).size)

        // La sesión solo está en el almacén cifrado, nunca en Room.
        val guardada = e.sesiones.leer(id)!!
        assertEquals(Respuestas.SESION_ID, guardada.sessionId)
        assertEquals(Respuestas.UID_IBERCAJA, guardada.uid)
        assertFalse(cuenta.toString().contains(Respuestas.SESION_ID))
        assertFalse(cuenta.toString().contains(Respuestas.UID_IBERCAJA))

        assertNull(e.sesiones.pendiente())
        assertEquals(1, e.avisosDeCambio)
        assertTrue(dao.ultimaEjecucion()!!.ok)
    }

    @Test
    fun reconectarNoDuplicaLaCuentaNiSusMovimientos() = runTest {
        e.conClave(Persona.P1)
        e.conectarIbercaja()
        val id = RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA)
        e.repo.cambiarAlias(id, "Conjunta de casa")

        val r = e.conectarIbercaja(sesion = Respuestas.SESION_IBERCAJA_RECONECTADA) as ConexionBancos.Resultado.Conectado
        assertEquals(0, r.movimientos)
        assertEquals(1, dao.leerCuentas().size)
        assertEquals("Conjunta de casa", dao.cuenta(id)!!.alias)
        assertEquals(6, dao.movimientosDeCuenta(id).size)
        // La sesión nueva sustituye a la anterior, con el uid nuevo.
        assertEquals("acc0000b-0000-4000-8000-00000000000b", e.sesiones.leer(id)!!.uid)
    }

    @Test
    fun unStateQueNoCoincideNoHaceNadaYNoGastaLaPendiente() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val antes = e.servidor.requestCount

        val r = e.conexion.completar("carteraconjunta://vuelta?code=robado&state=otro", presencia = null)
        assertEquals(ConexionBancos.Resultado.StateNoValido, r)
        assertEquals(antes, e.servidor.requestCount)
        assertNotNull(e.sesiones.pendiente())
        assertTrue(dao.leerCuentas().isEmpty())
    }

    @Test
    fun unaDireccionPegadaSeProcesaIgualQueLaDelIntent() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val state = e.sesiones.pendiente()!!.state
        e.responder(Respuestas.SESION_IBERCAJA)
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.MOVIMIENTOS_P3)
        // Tal como la copia el usuario de la barra del navegador, con espacios y salto de línea.
        val pegada = "  https://localhost/vuelta?code=codigo-inventado&state=$state\n"
        val r = e.conexion.completar(pegada, presencia = null) as ConexionBancos.Resultado.Conectado
        assertEquals(1, r.cuentas)
        assertEquals(2, r.movimientos)
        assertNull(e.sesiones.pendiente())
    }

    @Test
    fun sinAutorizacionPendienteSeIgnoraLaVuelta() = runTest {
        e.conClave(Persona.P1)
        val r = e.conexion.completar("carteraconjunta://vuelta?code=x&state=y", presencia = null)
        assertEquals(ConexionBancos.Resultado.SinPendiente, r)
        assertEquals(0, e.servidor.requestCount)
    }

    @Test
    fun siElUsuarioCancelaSeOlvidaLaPendiente() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val state = e.sesiones.pendiente()!!.state
        val r = e.conexion.completar("carteraconjunta://vuelta?error=access_denied&error_description=Cancelado&state=$state", null)
        assertTrue(r is ConexionBancos.Resultado.Cancelado)
        assertNull(e.sesiones.pendiente())
    }

    @Test
    fun unFalloAlCrearLaSesionSeLanzaYLaPendienteYaNoSirve() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val state = e.sesiones.pendiente()!!.state
        e.responder("""{"message": "Wrong code", "code": 422, "error": "WRONG_AUTHORIZATION_CODE"}""", 422)
        assertThrows(ErrorBanco.ErrorApi::class.java) {
            kotlinx.coroutines.runBlocking { e.conexion.completar("carteraconjunta://vuelta?code=caducado&state=$state", null) }
        }
        assertNull(e.sesiones.pendiente())
        assertTrue(dao.leerCuentas().isEmpty())
    }

    @Test
    fun unFalloDelHistorialNoDeshaceLaConexion() = runTest {
        e.conClave(Persona.P1)
        e.responder(Respuestas.ASPSPS_ES)
        e.responder(Respuestas.AUTH)
        e.conexion.iniciar(Persona.P1, BancoConocido.IBERCAJA)
        val state = e.sesiones.pendiente()!!.state
        e.responder(Respuestas.SESION_IBERCAJA)
        e.responder(Respuestas.ERROR_LIMITE, 429)
        val r = e.conexion.completar("carteraconjunta://vuelta?code=c&state=$state", null) as ConexionBancos.Resultado.Conectado
        assertEquals(1, r.cuentas)
        assertEquals(1, r.avisos.size)
        assertEquals(1, dao.leerCuentas().size)
        assertNotNull(e.sesiones.leer(RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA)))
        assertFalse(dao.ultimaEjecucion()!!.ok)

        // La cuenta nunca se ha leído entera: la siguiente pasada pide los 90 días que da el banco, no solo los 10 últimos.
        e.vaciar()
        e.responder(Respuestas.SALDOS)
        e.responder(Respuestas.MOVIMIENTOS_P3)
        e.lector.leerTodas(null)
        e.recibida()
        val lectura = e.recibida()
        assertEquals("2026-07-04", lectura.url.queryParameter("date_from"))
        assertEquals("2026-10-02", lectura.url.queryParameter("date_to"))
        assertNotNull(dao.cuenta(RepositorioBancos.idDeHash(Respuestas.HASH_IBERCAJA))!!.lastSync)
    }
}
