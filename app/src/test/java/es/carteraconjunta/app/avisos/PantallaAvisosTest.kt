package es.carteraconjunta.app.avisos

import android.app.NotificationManager
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ajustes > Avisos: el interruptor del detalle con el móvil bloqueado se guarda en este móvil y cambia de canal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaAvisosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val gestor = app.getSystemService(NotificationManager::class.java)

    @Test
    fun elDetalleConElMovilBloqueadoVieneApagadoYSeEnciendeConElInterruptor() {
        assertFalse(app.preferencias.avisosConDetalle)
        pantalla.setContent { TemaConjunta { PantallaAvisos(app) } }
        val interruptor = hasContentDescription("Mostrar el detalle con el móvil bloqueado") and isToggleable()

        pantalla.onNode(interruptor).assertIsOff().performClick()
        pantalla.onNode(interruptor).assertIsOn()
        assertTrue(app.preferencias.avisosConDetalle)
        assertNotNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))

        pantalla.onNode(interruptor).performClick()
        pantalla.onNode(interruptor).assertIsOff()
        assertFalse(app.preferencias.avisosConDetalle)
        assertNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))
    }
}
