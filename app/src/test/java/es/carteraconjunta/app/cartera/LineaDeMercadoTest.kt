package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.inversiones.PuntoMercado
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate

/**
 * El día que se toca en la línea de «Cómo va la bolsa» se lee entero. Iba entre las dos fechas de los extremos y, con
 * año («1 ene 2026: +1,50 %») y la letra al 130 %, no cabía y se cortaba: ahora ocupa la fila y las fechas se apartan mientras tanto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp", fontScale = 1.3f)
class LineaDeMercadoTest {

    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun elDiaElegidoOcupaLaFilaDeLasFechas() {
        val inicio = LocalDate.of(2025, 12, 1)
        val serie = listOf("100", "101.5", "99", "102", "103").mapIndexed { i, v -> PuntoMercado(inicio.plusMonths(i.toLong()), BigDecimal(v)) }
        // El ancho de dentro de una tarjeta: el margen de la pantalla y el relleno de la tarjeta a cada lado.
        pantalla.setContent { TemaConjunta { LineaDeMercado(serie, Modifier.padding(horizontal = 36.dp)) } }
        pantalla.onNode(hasContentDescription("", substring = true)).performTouchInput { click(Offset(width * 0.25f, centerY)) }
        pantalla.waitForIdle()

        val nodo = pantalla.onNodeWithText("1\u00A0ene 2026: +1,50\u00A0%").assertIsDisplayed().fetchSemanticsNode()
        val medidas = mutableListOf<TextLayoutResult>()
        nodo.config[SemanticsActions.GetTextLayoutResult].action?.invoke(medidas)
        assertFalse("El día elegido se corta", medidas.single().hasVisualOverflow)
    }
}
