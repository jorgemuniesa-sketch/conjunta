package es.carteraconjunta.app.sincronizacion

import android.app.Application
import android.content.pm.PermissionInfo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Con los permisos de dispositivos cercanos concedidos, tocar Emparejar no vuelve a pedirlos: antes, en Android 17 la app
 * exigía también el de red local y, si el móvil no lo daba, preguntaba sin fin con todo concedido.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PermisosEmparejarTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun configurar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        // Como en un móvil de verdad: Android conoce estos permisos como peligrosos (se conceden en tiempo de ejecución).
        for (permiso in permisosNearby(35)) {
            shadowOf(app.packageManager).addPermissionInfo(
                PermissionInfo().apply {
                    name = permiso
                    protectionLevel = PermissionInfo.PROTECTION_DANGEROUS
                },
            )
        }
    }

    private fun abrir() {
        // Como en Ajustes: las tarjetas una debajo de otra (sin la columna, se apilarían y taparían el botón).
        pantalla.setContent { TemaConjunta { Column(Modifier.verticalScroll(rememberScrollState())) { PantallaSincronizacion(app) } } }
        pantalla.waitUntil(10_000) { pantalla.onAllNodesWithText("Emparejar").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun conLosPermisosConcedidosNoSeVuelvenAPedir() {
        shadowOf(app as Application).grantPermissions(*permisosNearby(35).toTypedArray())
        abrir()
        pantalla.onNodeWithText("Emparejar").performScrollTo().performClick()
        pantalla.waitForIdle()
        assertEquals(0, pantalla.onAllNodesWithText("Permiso de dispositivos cercanos").fetchSemanticsNodes().size)
    }

    @Test
    fun unPermisoQueElMovilNoConcedeNoSePide() {
        // El de red local de Android 17 no lo conoce este Android: aunque la app lo declare, no se exige ni se pide.
        shadowOf(app as Application).grantPermissions(*permisosNearby(35).toTypedArray())
        abrir()
        pantalla.onNodeWithText("Emparejar").performScrollTo().performClick()
        pantalla.waitForIdle()
        assertEquals(0, pantalla.onAllNodesWithText("Permiso de dispositivos cercanos").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Sin ese permiso", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun sinElPermisoSeExplicaAntesDePedirlo() {
        abrir()
        pantalla.onNodeWithText("Emparejar").performScrollTo().performClick()
        pantalla.waitUntil(10_000) {
            pantalla.onAllNodesWithText("Permiso de dispositivos cercanos").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
