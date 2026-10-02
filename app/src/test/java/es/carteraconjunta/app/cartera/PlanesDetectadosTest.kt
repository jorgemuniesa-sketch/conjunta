package es.carteraconjunta.app.cartera

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Los planes detectados de la pestaña Cartera: el que la detección propone con fin enseña hasta cuándo. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PlanesDetectadosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val conFin = Plan(
        "detectado-p1-5000-1-2026-06-01-1", Persona.P1, null, Dinero(5000), 1,
        LocalDate.parse("2026-06-01"), LocalDate.parse("2026-08-30"), OrigenPlan.DETECTADO,
    )
    private val sinFin = Plan(
        "detectado-p2-2500-0-2026-09-07-1", Persona.P2, null, Dinero(2500), Plan.CUALQUIER_DIA,
        LocalDate.parse("2026-09-07"), null, OrigenPlan.DETECTADO,
    )

    @Test
    fun elPlanPropuestoConFinEnsenaHastaCuandoYElQueNoLoTieneSoloDesdeCuando() {
        val elegidos = ArrayList<Plan>()
        pantalla.setContent {
            TemaConjunta {
                PlanesDetectados(listOf(conFin, sinFin), { if (it == Persona.P1) "Ana" else "Benito" }, { elegidos += it }, {})
            }
        }

        pantalla.onNodeWithText("lunes · 01/06/2026 hasta el 30/08/2026").assertExists()
        pantalla.onNodeWithText("cualquier día · 07/09/2026").assertExists()
        assertEquals(1, pantalla.onAllNodesWithText("hasta el", substring = true).fetchSemanticsNodes().size)

        // El plan que se elige es el mismo que se pinta, con su fin.
        pantalla.onAllNodesWithText("Elegir ETF")[0].performClick()
        assertEquals(listOf(conFin), elegidos)
    }
}
