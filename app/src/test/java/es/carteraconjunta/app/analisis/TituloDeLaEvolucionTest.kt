package es.carteraconjunta.app.analisis

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.analisis.Evolucion
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TituloDeLaEvolucionTest {

    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun laTarjetaDeDoceMesesNoSeLlamaElAno() {
        val evolucion = Evolucion.calcular(emptyMap(), YearMonth.of(2027, 1))
        assertEquals(YearMonth.of(2026, 2), evolucion.meses.first().mes)
        pantalla.setContent { TemaConjunta { EvolucionAnual(evolucion) } }
        pantalla.onNodeWithText("Últimos 12 meses").assertExists()
        assertEquals(0, pantalla.onAllNodesWithText("Evolución del año").fetchSemanticsNodes().size)
    }
}
