package es.carteraconjunta.app.cierres

import android.content.ClipboardManager
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El registro del último cierre inesperado: el manejador guarda el informe sin datos de los movimientos y deja seguir al
 * de antes; al volver a abrir la app sale el aviso una vez, y en Ajustes se copia o se borra. Nada sale del móvil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class RegistroCierresTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private lateinit var original: Thread.UncaughtExceptionHandler
    private val recibidos = mutableListOf<Throwable>()
    private val anterior = Thread.UncaughtExceptionHandler { _, e -> recibidos += e }

    @Before
    fun preparar() {
        original = Thread.getDefaultUncaughtExceptionHandler()!!
        RegistroCierres.borrar(app)
    }

    @After
    fun dejar() {
        Thread.setDefaultUncaughtExceptionHandler(original)
        RegistroCierres.borrar(app)
    }

    @Test
    fun elManejadorGuardaElInformeYDejaSeguirAlDeAntes() {
        Thread.setDefaultUncaughtExceptionHandler(anterior)
        RegistroCierres.instalar(app)
        // Instalarlo otra vez (otra Application en el mismo proceso) no apila otro manejador.
        RegistroCierres.instalar(app)
        val manejador = Thread.getDefaultUncaughtExceptionHandler() as RegistroCierres.Manejador
        assertSame(anterior, manejador.anterior)

        val error = IllegalStateException("Fallo al leer «Cena con Marta» de 4550 céntimos", NumberFormatException("For input string: \"MERCADONA\""))
        manejador.uncaughtException(Thread.currentThread(), error)

        assertEquals(listOf<Throwable>(error), recibidos)
        val cierre = RegistroCierres.leer(app)
        assertNotNull(cierre)
        val informe = cierre!!.informe
        assertTrue(informe, informe.startsWith("Cartera conjunta"))
        assertTrue(informe, informe.contains("java.lang.IllegalStateException: Fallo al leer «…» de # céntimos"))
        assertTrue(informe, informe.contains("Causa: java.lang.NumberFormatException: For input string: «…»"))
        assertTrue(informe, informe.contains("  en es.carteraconjunta.app.cierres.RegistroCierresTest.elManejadorGuardaElInformeYDejaSeguirAlDeAntes"))
        listOf("Cena con Marta", "4550", "MERCADONA", ".kt:").forEach { assertFalse("Lleva $it", informe.contains(it)) }
        assertFalse(cierre.avisado)
        assertTrue(app.noBackupFilesDir.walk().any { it.name == "ultimo-cierre.txt" })
    }

    @Test
    fun alVolverAAbrirSaleElAvisoUnaVezYCopiaElInforme() {
        RegistroCierres.guardar(java.io.File(app.noBackupFilesDir, "cierres"), "Cartera conjunta 1.0.127 (127)\nInforme inventado", 1_760_000_000_000)
        pantalla.setContent { TemaConjunta { AvisoUltimoCierre() } }
        esperar("La app se cerró por un error. ¿Copiar el informe para enviarlo?")
        pantalla.onNode(hasText("Copiar") and hasClickAction()).performClick()
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText("Copiar").fetchSemanticsNodes().isEmpty() }

        val copiado = app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        assertEquals("Cartera conjunta 1.0.127 (127)\nInforme inventado", copiado)
        // Ya se avisó: la próxima vez no sale, pero el informe sigue para Ajustes.
        assertTrue(RegistroCierres.leer(app)!!.avisado)
    }

    @Test
    fun conLaCruzTampocoVuelveASalir() {
        RegistroCierres.guardar(java.io.File(app.noBackupFilesDir, "cierres"), "Cartera conjunta 1.0.127 (127)\nInforme inventado", 1_760_000_000_000)
        pantalla.setContent { TemaConjunta { AvisoUltimoCierre() } }
        esperar("La app se cerró por un error. ¿Copiar el informe para enviarlo?")
        pantalla.onNodeWithContentDescription("Ahora no").performClick()
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText("Copiar").fetchSemanticsNodes().isEmpty() }
        assertTrue(RegistroCierres.leer(app)!!.avisado)
    }

    @Test
    fun enAjustesSeCopiaYSeBorra() {
        RegistroCierres.guardar(java.io.File(app.noBackupFilesDir, "cierres"), "Cartera conjunta 1.0.127 (127)\nInforme inventado", 1_760_000_000_000)
        pantalla.setContent { TemaConjunta { FilaUltimoCierre() } }
        esperar("Último cierre inesperado")
        esperar("9\u00A0oct 2025, 10:53 · Cartera conjunta 1.0.127 (127)")
        pantalla.onNode(hasText("Copiar") and hasClickAction()).performClick()
        assertEquals(
            "Cartera conjunta 1.0.127 (127)\nInforme inventado",
            app.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString(),
        )
        pantalla.onNode(hasText("Borrar") and hasClickAction()).performClick()
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText("Último cierre inesperado").fetchSemanticsNodes().isEmpty() }
        assertNull(RegistroCierres.leer(app))
    }

    @Test
    fun sinCierreGuardadoNoSePintaNada() {
        pantalla.setContent { TemaConjunta { AvisoUltimoCierre(); FilaUltimoCierre() } }
        pantalla.waitForIdle()
        assertEquals(0, pantalla.onAllNodesWithText("Último cierre inesperado").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Copiar").fetchSemanticsNodes().size)
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
    }
}
