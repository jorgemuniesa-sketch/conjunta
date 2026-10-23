package es.carteraconjunta.app.cierres

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Un fallo en el ámbito de la app (`AppConjunta.ambito`) no la cierra, pero ya no se pierde: queda su informe, sin datos
 * de los movimientos, y Ajustes lo enseña bajo el último cierre inesperado para copiarlo o borrarlo. No sale el aviso de
 * cierre al abrir la app. Textos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h900dp")
class FalloEnSegundoPlanoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() {
        RegistroCierres.borrar(app)
        RegistroCierres.borrarFallo(app)
    }

    @After
    fun dejar() {
        RegistroCierres.borrar(app)
        RegistroCierres.borrarFallo(app)
    }

    @Test
    fun unFalloDelAmbitoQuedaGuardadoSinDatosYLaAppSigue() {
        app.ambito.launch { throw IllegalStateException("No se pudo leer «Cena con Marta» de 4550 céntimos") }
        val limite = System.currentTimeMillis() + 5_000
        while (RegistroCierres.leerFallo(app) == null && System.currentTimeMillis() < limite) Thread.sleep(20)

        val fallo = RegistroCierres.leerFallo(app)
        assertNotNull(fallo)
        val informe = fallo!!.informe
        assertTrue(informe, informe.startsWith("Cartera conjunta"))
        assertTrue(informe, informe.contains("java.lang.IllegalStateException: No se pudo leer «…» de # céntimos"))
        listOf("Cena con Marta", "4550", ".kt:").forEach { assertFalse("Lleva $it", informe.contains(it)) }
        // No es un cierre: no hay aviso al abrir la app.
        assertNull(RegistroCierres.leer(app))
        // El ámbito sigue vivo: lo siguiente que se lanza se hace.
        val hecho = java.util.concurrent.CountDownLatch(1)
        app.ambito.launch { hecho.countDown() }
        assertTrue(hecho.await(5, java.util.concurrent.TimeUnit.SECONDS))
    }

    @Test
    fun enAjustesSeVeBajoElUltimoCierreYSeBorra() {
        RegistroCierres.guardarFallo(app, IllegalStateException("inventado"))
        pantalla.setContent { TemaConjunta { FilaUltimoCierre(); FilaUltimoFallo() } }
        esperar("Último fallo en segundo plano")
        assertEquals(0, pantalla.onAllNodesWithText("Último cierre inesperado").fetchSemanticsNodes().size)

        pantalla.onNode(hasText("Borrar") and hasClickAction()).performClick()
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText("Último fallo en segundo plano").fetchSemanticsNodes().isEmpty() }
        assertNull(RegistroCierres.leerFallo(app))
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(5_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
    }
}
