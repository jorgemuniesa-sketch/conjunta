package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.TipoInteligente
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Ajustes > Avisos: el detalle con el móvil bloqueado, cada aviso inteligente con su interruptor y de qué cuentas avisa
 * este móvil. Todo se guarda en este móvil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaAvisosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val gestor = app.getSystemService(NotificationManager::class.java)

    private fun montar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        // Como en Ajustes: dentro de una columna que se desplaza.
        pantalla.setContent { TemaConjunta { Column(Modifier.verticalScroll(rememberScrollState())) { PantallaAvisos(app) } } }
    }

    private fun interruptor(texto: String) = pantalla.onNode(hasText(texto) and isToggleable())

    @Test
    fun elDetalleConElMovilBloqueadoVieneApagadoYSeEnciendeConElInterruptor() {
        assertFalse(app.preferencias.avisosConDetalle)
        montar()
        val detalle = "Mostrar el detalle"

        interruptor(detalle).performScrollTo().assertIsOff().performClick()
        interruptor(detalle).assertIsOn()
        assertTrue(app.preferencias.avisosConDetalle)
        assertNotNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))

        interruptor(detalle).performClick()
        interruptor(detalle).assertIsOff()
        assertFalse(app.preferencias.avisosConDetalle)
        assertNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))
    }

    @Test
    fun cadaAvisoInteligenteTieneSuInterruptorYSuLinea() {
        montar()
        val ajustes = AjustesInteligentes(app)
        pantalla.onNodeWithText("Avisos inteligentes").assertExists()
        // De fábrica, todos encendidos menos la nómina.
        for (nombre in listOf("Gasto fuera de lo normal", "Cargo repetido", "Recibo más caro", "Saldo previsto en negativo", "Presupuestos")) {
            interruptor(nombre).performScrollTo().assertIsOn()
        }
        interruptor("Ha llegado la nómina").performScrollTo().assertIsOff()
        pantalla.onNodeWithText("El mismo comercio cobra el mismo importe dos veces en 48 horas.").assertExists()

        interruptor("Cargo repetido").performClick()
        interruptor("Cargo repetido").assertIsOff()
        assertFalse(ajustes.activo(TipoInteligente.CARGO_REPETIDO))
        interruptor("Ha llegado la nómina").performClick()
        assertTrue(ajustes.activo(TipoInteligente.NOMINA))
        assertEquals(TipoInteligente.entries.toSet() - TipoInteligente.CARGO_REPETIDO, ajustes.activos)
    }

    @Test
    fun deQueCuentasAvisaEsteMovil() {
        montar()
        val ajustes = AjustesInteligentes(app)
        assertFalse(ajustes.todasLasCuentas)
        pantalla.onNodeWithText("Ana y conjunta").performScrollTo().assertIsSelected()
        pantalla.onNodeWithText("De las cuentas y los presupuestos de Ana, de la conjunta y del total.", substring = true).assertExists()
        pantalla.onNodeWithText("Todas").performClick()
        assertTrue(ajustes.todasLasCuentas)
        pantalla.onNodeWithText("también los de Luis", substring = true).assertExists()
        pantalla.onNodeWithText("Como mucho 3 al día", substring = true).assertExists()
    }

    @Test
    fun conLosAvisosApagadosSoloSePideActivarlos() {
        shadowOf(app as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        montar()
        pantalla.onNodeWithText("Activar avisos").assertExists()
        pantalla.onNodeWithText("Quitar la restricción").assertDoesNotExist()
        pantalla.onNodeWithText("Enviar uno de prueba").assertDoesNotExist()
    }

    @Test
    fun elAvisoDePruebaDiceDondeBuscarlo() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        montar()
        pantalla.onNodeWithText("Enviar uno de prueba").performScrollTo().performClick()
        pantalla.onNodeWithText("Enviado. Tiene que estar entre las notificaciones del móvil.").assertExists()
        assertEquals(1, shadowOf(gestor).allNotifications.size)
    }

    @Test
    fun laBateriaSeArreglaConElMismoBotonQueEnEstadoDeEsteMovil() {
        // En Robolectric la app va con la batería optimizada: sale el consejo, con el botón de «Estado de este móvil»
        // y el mismo camino (la información de la app → Batería), no otro ajuste con otro nombre. Con los avisos apagados no
        // sale: lo primero es activarlos.
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        montar()
        pantalla.onNodeWithText("«Sin\u00A0restricciones»", substring = true).assertExists()
        pantalla.onNodeWithText("Abrir ajustes de batería").assertDoesNotExist()
        pantalla.onNodeWithText("Quitar la restricción").performScrollTo().performClick()
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity?.action)
    }
}
