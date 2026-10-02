package es.carteraconjunta.core.banco

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/** Ningún secreto ni dato del cuerpo de la respuesta aparece en mensajes de error ni en `toString`. */
class SecretosBancoTest {
    private val sesionId = "5e55e55e-0000-4000-8000-5e55e55e0001"
    private val uid = "acc0000a-0000-4000-8000-00000000000a"
    private lateinit var servidor: MockWebServer
    private lateinit var cliente: ClienteEnableBanking

    @Before
    fun preparar() {
        servidor = MockWebServer().apply { start() }
        cliente = ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, servidor.url("/").toString())
    }

    @After
    fun cerrar() = servidor.close()

    private fun responder(cuerpo: String, codigo: Int) =
        servidor.enqueue(MockResponse.Builder().code(codigo).body(cuerpo).build())

    private fun textoCompleto(e: Throwable): String {
        val traza = StringWriter().also { e.printStackTrace(PrintWriter(it)) }
        return "${e.message}\n$e\n$traza"
    }

    private fun comprobarSinSecretos(e: Throwable, jwt: String?) {
        val texto = textoCompleto(e)
        val prohibidos = listOfNotNull(
            jwt, sesionId, uid, Utiles.clave.pkcs8Base64.take(40),
            "dato-privado-del-cuerpo", "ES00 9999", "Session is expired", "codigo-secreto", "clave-pagina",
        )
        prohibidos.forEach { assertFalse("Aparece «$it» en: $texto", texto.contains(it)) }
        assertNull(e.cause)
    }

    @Test
    fun `los errores de la API no llevan JWT, sesion, cuenta ni cuerpo`() {
        responder(Utiles.recurso("error_caducada.json"), 401)
        responder(Utiles.recurso("error_limite.json"), 429)
        responder("""{"message":"Wrong authorization code codigo-secreto","code":400,"error":"WRONG_AUTHORIZATION_CODE","detail":"dato-privado-del-cuerpo"}""", 400)
        responder("""{"message":"x","code":500,"detail":"dato-privado-del-cuerpo $sesionId"}""", 500)
        responder("""{"transactions":[{"status":"BOOK"}],"continuation_key":"clave-pagina-9 $uid"}""", 200)

        val errores = listOf<() -> Unit>(
            { cliente.infoSesion(sesionId) },
            { cliente.saldo(uid) },
            { cliente.crearSesion("codigo-secreto") },
            { cliente.borrarSesion(sesionId) },
            { cliente.transacciones(uid, null, null) },
        ).map { llamada -> runCatching(llamada).exceptionOrNull() as ErrorBanco }

        val jwt = servidor.takeRequest().headers["Authorization"]!!.removePrefix("Bearer ")
        errores.forEach { comprobarSinSecretos(it, jwt) }
    }

    @Test
    fun `los errores de red no llevan la URL`() {
        val url = servidor.url("/").toString()
        servidor.close()
        val sinServidor = ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, url)
        val e = runCatching { sinServidor.borrarSesion(sesionId) }.exceptionOrNull() as ErrorBanco.ErrorRed
        comprobarSinSecretos(e, null)
        assertFalse(textoCompleto(e).contains(url))
    }

    @Test
    fun `toString no muestra secretos`() {
        val sesion = SesionBanco(sesionId, "Ibercaja", "ES", Instant.EPOCH, emptyList())
        val autorizacion = Autorizacion("https://example.invalid/?sessionid=$sesionId", "state-secreto", Instant.EPOCH)
        val textos = listOf(sesion.toString(), autorizacion.toString(), cliente.toString(), VueltaBanco.Autorizada("codigo-secreto").toString())
        textos.forEach { t ->
            listOf(sesionId, "state-secreto", "codigo-secreto", Utiles.clave.pkcs8Base64.take(40)).forEach {
                assertFalse("Aparece «$it» en $t", t.contains(it))
            }
        }
    }
}
