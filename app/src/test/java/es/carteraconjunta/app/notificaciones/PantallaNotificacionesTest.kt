package es.carteraconjunta.app.notificaciones

import android.app.NotificationManager
import android.content.ComponentName
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.leida
import es.carteraconjunta.app.ui.PantallaAjustes
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Ajustes → *Notificaciones de Trade Republic*: la fila del menú dice si están activadas, la pantalla explica qué lee y
 * dónde se queda, lleva al ajuste del sistema y enseña (y borra) las que no ha entendido. Textos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaNotificacionesTest {

    @get:Rule
    val pantalla = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val soporte = SoporteEnMemoria()

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.servicio(CLAVE_REPO) {
            RepositorioNotificaciones(app.db, AlmacenNotificaciones(soporte), { app.preferencias.yo }, { app.preferencias.origen }, app::ahora)
        }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    private fun activar() {
        val componente = ComponentName(app, EscuchaNotificaciones::class.java)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(componente, true)
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun abrirDesdeAjustes() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Notificaciones de Trade Republic")
        pantalla.onNode(hasText("Notificaciones de Trade Republic") and hasClickAction(), useUnmergedTree = false).performScrollTo().performClick()
        esperar("Qué lee y qué no")
    }

    @Test
    fun desactivadasExplicaQueLeeYLlevaAlAjusteDelMovil() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app) } }
        esperar("Notificaciones de Trade Republic")
        esperar("Desactivadas")
        pantalla.onNode(hasText("Notificaciones de Trade Republic") and hasClickAction()).performScrollTo().performClick()

        esperar("Qué lee y qué no")
        listOf(
            "Desactivadas",
            "Los movimientos de Trade Republic siguen llegando sin concepto",
            "Nunca el texto entero",
            "no necesita tu PIN",
            "Dónde se queda",
            "Nada sale a internet.",
            "Si el móvil dice «Ajuste restringido»",
        ).forEach(::esperar)

        pantalla.onNodeWithText("Activar en los ajustes del móvil").performScrollTo().performClick()
        val abierta = shadowOf(app).nextStartedActivity
        assertTrue(abierta.action == Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        pantalla.onNodeWithText("Abrir la información de la app").performScrollTo().performClick()
        assertTrue(shadowOf(app).nextStartedActivity.action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
    }

    @Test
    fun activadasDiceLaUltimaLeidaYCuantasEsperan() {
        activar()
        val ahora = System.currentTimeMillis()
        app.notificaciones.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k", ahora - 2 * 3_600_000L, leida(null, "Has pagado 12,50\u00A0€ en MERCADONA"))
        abrirDesdeAjustes()
        esperar("Activadas")
        esperar("Última leída hace 2 h, de Trade Republic")
        esperar("1 notificación espera a que el banco traiga su movimiento")
        esperar("Abrir el ajuste del móvil")
        // Sin cuenta de Trade Republic a su nombre, lo dice.
        esperar("Aún no tienes una cuenta de Trade Republic")
        assertTrue(pantalla.onAllNodesWithText("Si el móvil dice «Ajuste restringido»").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun lasNoEntendidasSeVenSeCopianYSeBorran() {
        activar()
        app.notificaciones.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k", System.currentTimeMillis(), leida("Trade Republic", "Movimiento en tu cuenta: 3,00\u00A0€"))
        abrirDesdeAjustes()
        esperar("Notificaciones que la app no ha entendido")
        esperar("Trade Republic · Movimiento en tu cuenta: 3,00\u00A0€")
        pantalla.onNodeWithText("Copiar").performScrollTo().performClick()
        pantalla.onNodeWithText("Borrar la lista").performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 5_000) {
            pantalla.onAllNodesWithText("Notificaciones que la app no ha entendido").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(app.notificaciones.capturas.value.sinEntender.isEmpty())
    }
}
