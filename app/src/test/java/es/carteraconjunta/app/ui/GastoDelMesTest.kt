package es.carteraconjunta.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.movimientos.GastoDelMes
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.GastoAcumulado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La curva de lo gastado de «Este mes»: un toque abre los gastos y, dejándola pulsada, la cifra pasa a lo gastado hasta el
 * día que marca el dedo. Importes inventados: 10 € cada día del mes hasta el 20, salvo el 10, que no se gastó nada.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h900dp")
class GastoDelMesTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val mes = YearMonth.of(2026, 9)
    private val acumulado = GastoAcumulado(mes, 30, (1..20).map { Dinero((if (it >= 10) it - 1 else it) * 1_000L) }, emptyList(), null)
    private var abierto = 0

    private fun pintar(ocultos: Boolean = false) = pantalla.setContent {
        TemaConjunta {
            CompositionLocalProvider(LocalImportesOcultos provides ocultos) {
                Column { GastoDelMes(Dinero(19_000), acumulado, null, dia = 20, accion = "Ver los gastos del mes") { abierto++ } }
            }
        }
    }

    private val curva get() = pantalla.onNode(hasContentDescription("asto del mes", substring = true))
    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun unToqueAbreLosGastos() {
        pintar()
        assertTrue(hay("190\u00A0€"))
        curva.performClick()
        pantalla.waitForIdle()
        assertEquals(1, abierto)
    }

    @Test
    fun dejandolaPulsadaDiceLoGastadoHastaEseDiaYAlSoltarVuelveAHoy() {
        pintar()
        // El día 15 cae a la mitad de lo que ocupa el mes (sin el margen de la derecha).
        curva.performTouchInput {
            down(androidx.compose.ui.geometry.Offset((width - 18 * density) / 2f, height / 2f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            move()
        }
        pantalla.waitForIdle()
        assertTrue(hay("Gastado hasta el 15\u00A0sept · 10\u00A0€ ese día"))
        assertTrue(hay("140\u00A0€"))
        // Se arrastra hasta el 10, que no se gastó nada.
        curva.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset((width - 18 * density) / 3f, height / 2f)) }
        pantalla.waitForIdle()
        assertTrue(hay("Gastado hasta el 10\u00A0sept · nada ese día"))
        assertTrue(hay("90\u00A0€"))
        // Más allá de hoy no hay nada gastado: se queda en el día 20.
        curva.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(width - 2f, height / 2f)) }
        pantalla.waitForIdle()
        assertTrue(hay("Gastado hasta el 20\u00A0sept"))
        curva.performTouchInput { up() }
        pantalla.waitForIdle()
        assertTrue(!hay("Gastado hasta"))
        assertTrue(hay("190\u00A0€"))
        // Dejarla pulsada no es tocarla: no abre nada.
        assertEquals(0, abierto)
    }

    @Test
    fun conLosImportesOcultosNoDiceCuanto() {
        pintar(ocultos = true)
        curva.performTouchInput {
            down(androidx.compose.ui.geometry.Offset((width - 18 * density) / 2f, height / 2f))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            move()
        }
        pantalla.waitForIdle()
        assertTrue(hay("Gastado hasta el 15\u00A0sept"))
        assertTrue(!hay("€ ese día"))
        curva.performTouchInput { up() }
    }

    @Test
    fun conTalkBackCadaPasoEsUnDia() {
        pintar()
        curva.performSemanticsAction(SemanticsActions.SetProgress) { it(18f) }
        pantalla.waitForIdle()
        assertTrue(hay("Gastado hasta el 19\u00A0sept"))
        assertEquals("19\u00A0sept, 180,00\u00A0€", curva.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        curva.performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        pantalla.waitForIdle()
        assertTrue(!hay("Gastado hasta"))
    }
}
