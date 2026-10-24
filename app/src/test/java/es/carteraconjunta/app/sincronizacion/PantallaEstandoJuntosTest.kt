package es.carteraconjunta.app.sincronizacion

import android.bluetooth.BluetoothManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * La tarjeta «Estando juntos» cuando algo falla: dice qué pasa con un título corto, da el botón del ajuste que lo
 * arregla y «Volver a probar» empieza de nuevo. Mientras se busca, la pantalla no se apaga. Nearby es de mentira
 * ([AireNearby]) y no hay nadie más cerca.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PantallaEstandoJuntosTest {

    @get:Rule
    val pantalla = createAndroidComposeRule<ComponentActivity>()

    private val app get() = pantalla.activity.application as AppConjunta
    private val aire = AireNearby()
    private val esteMovil = aire.movil("AAAA")

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        Emparejados(app.secretos).guardar(
            Emparejado("movil-de-luis", ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() }))),
        )
        app.servicio("sincronizacion.nearby") { ControladorNearby(app, { esteMovil }) }
        pantalla.setContent { TemaConjunta { Column(Modifier.verticalScroll(rememberScrollState())) { PantallaSincronizacion(app) } } }
    }

    @After
    fun terminar() {
        app.nearby.cancelar()
        KeystoreDePrueba.quitar()
    }

    private fun bluetooth(encendido: Boolean) {
        shadowOf((app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter).setEnabled(encendido)
    }

    private fun esperar(texto: String) {
        try {
            pantalla.waitUntil(10_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            System.err.println("ESTADO " + app.nearby.estado.value + " ocupado=" + app.nearby.ocupado)
            for (n in pantalla.onAllNodes(androidx.compose.ui.test.hasText("", substring = true)).fetchSemanticsNodes()) System.err.println("NODO " + n.config.toString().take(120))
            throw e
        }
    }

    private fun pulsar(texto: String) {
        pantalla.onNodeWithText(texto).performScrollTo().performClick()
    }

    /** La vista de Compose de la actividad, la que lleva `keepScreenOn`. */
    private fun vista(): View {
        var v: View = pantalla.activity.findViewById<ViewGroup>(android.R.id.content)
        while (v is ViewGroup && v.childCount > 0) {
            if (v.keepScreenOn) return v
            v = v.getChildAt(0)
        }
        return v
    }

    @Test
    fun conElBluetoothApagadoSeDiceYVolverAProbarEmpiezaDeNuevo() {
        bluetooth(encendido = false)
        esperar("Sincronizar ahora")
        pulsar("Sincronizar ahora")
        esperar("El Bluetooth está apagado")
        esperar("Activar Bluetooth")
        assertFalse(vista().keepScreenOn)

        bluetooth(encendido = true)
        pulsar("Volver a probar")
        esperar("Buscando el otro móvil por Bluetooth…")
        // Mientras busca, la pantalla no se apaga: con ella apagada, muchos móviles dejan de buscar.
        assertTrue(vista().keepScreenOn)

        pulsar("Cancelar")
        esperar("Sincronizar ahora")
        assertFalse(vista().keepScreenOn)

        // Volver a tocar justo después de cancelar empieza otra búsqueda (no se queda sin hacer nada).
        pulsar("Sincronizar ahora")
        esperar("Buscando el otro móvil por Bluetooth…")
        pulsar("Cancelar")
        pulsar("Sincronizar ahora")
        esperar("Buscando el otro móvil por Bluetooth…")
        pantalla.waitUntil(5_000) { app.nearby.ocupado }
    }

    @Test
    fun siFaltaUnPermisoSeDiceConSuCodigoYElBotonDeLosPermisos() {
        bluetooth(encendido = true)
        esteMovil.fallarAlAnunciar = 8034
        esperar("Sincronizar ahora")
        pulsar("Sincronizar ahora")
        esperar("Falta un permiso")
        esperar("Si pedís ayuda, el fallo es el 8034.")
        esperar("Abrir permisos de la app")
        pulsar("Vale")
        esperar("Sincronizar ahora")
        assertTrue(pantalla.onAllNodesWithText("Falta un permiso").fetchSemanticsNodes().isEmpty())
    }
}
