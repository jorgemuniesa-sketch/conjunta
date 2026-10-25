package es.carteraconjunta.app.cartera

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.Anunciado
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.anunciados
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.PropuestaEtf
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Los planes detectados de la pestaña Cartera: el que la detección propone con fin enseña hasta cuándo, y su ETF se elige
 * con un toque. Datos inventados.
 */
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

    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))

    @Test
    fun elPlanPropuestoConFinEnsenaHastaCuandoYElQueNoLoTieneSoloDesdeCuando() {
        val elegidos = ArrayList<Pair<Plan, String>>()
        pantalla.setContent {
            TemaConjunta {
                PlanesDetectados(
                    listOf(conFin, sinFin),
                    { if (it == Persona.P1) "Ana" else "Benito" },
                    { OpcionesEtf(fondos = listOf(world, sp500)) },
                    alElegirEtf = { plan, isin -> elegidos += plan to isin },
                    alElegirOtro = {},
                    alDescartar = {},
                    salidas = { if (it == conFin) 13 else 0 },
                )
            }
        }

        // Cada cuánto es, desde su primera salida (y hasta cuándo, si lo tiene) y cuántas salidas lleva.
        pantalla.onNodeWithText("Cada lunes · del 1\u00A0jun 2026 al 30\u00A0ago 2026 · 13 compras").assertExists()
        pantalla.onNodeWithText("Cada semana · desde el 7\u00A0sept 2026").assertExists()

        // Sin propuesta, cada ETF es una fila: un toque y el plan que se elige es el mismo que se pinta, con su fin.
        pantalla.onAllNodesWithText("S&P 500 inventado", substring = true)[0].performClick()
        assertEquals(listOf(conFin to sp500.isin), elegidos)
    }

    /**
     * Revisión A5: los nombres de los ETF salían cortados en chips («iShares Core MSCI World U…») y se anunciaban como
     * casillas sin marcar. Ahora cada uno es un botón con el nombre entero, su ticker y su ISIN, y dice lo que hace.
     */
    @Test
    fun cadaEtfSeLeeEnteroConSuTickerYSuIsinYEsUnBoton() {
        val largo = Fondo("IE00B4L5Y983", "EUNL", "iShares Core MSCI World UCITS ETF USD (Acc)", Indice.WORLD, BigDecimal("0.20"))
        val parecido = Fondo("IE00BK5BQT80", "VWCE", "iShares Core MSCI World UCITS ETF USD (Dist)", Indice.WORLD, BigDecimal("0.20"))
        var vista: View? = null
        pantalla.setContent {
            vista = LocalView.current
            TemaConjunta {
                PlanesDetectados(listOf(sinFin), { "Benito" }, { OpcionesEtf(fondos = listOf(largo, parecido)) }, { _, _ -> }, {}, {})
            }
        }
        listOf(largo, parecido).forEach { f ->
            val nodo = pantalla.onNode(hasText(f.nombre, substring = true) and hasClickAction())
            nodo.assert(hasText("${f.ticker} · ${f.isin}", substring = true))
            nodo.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            nodo.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
            assertEquals("elegir este ETF", nodo.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        }
        assertEquals(0, pantalla.onAllNodesWithText("…", substring = true).fetchSemanticsNodes().size)

        // Lo que oye TalkBack, con los nodos de Android: el nombre entero, botón y no casilla, y lo que hace.
        pantalla.waitForIdle()
        var leidos = emptyList<Anunciado>()
        pantalla.runOnUiThread { leidos = anunciados(vista!!) }
        listOf(largo, parecido).forEach { f ->
            val opcion = leidos.single { it.nombre.startsWith(f.nombre) }
            assertEquals(opcion.toString(), "${f.nombre}, ${f.ticker} · ${f.isin}", opcion.nombre)
            assertEquals(opcion.toString(), "Button", opcion.rol)
            assertEquals(opcion.toString(), false, opcion.marcable)
            assertEquals(opcion.toString(), "elegir este ETF", opcion.accionPulsar)
        }
    }

    @Test
    fun conPropuestaBastaConTocarEsEste() {
        val elegidos = ArrayList<Pair<Plan, String>>()
        val otros = ArrayList<Plan>()
        pantalla.setContent {
            TemaConjunta {
                PlanesDetectados(
                    listOf(sinFin),
                    { if (it == Persona.P1) "Ana" else "Benito" },
                    { OpcionesEtf(propuesta = sp500 to PropuestaEtf.Por.SIN_PLAN, fondos = listOf(world, sp500)) },
                    alElegirEtf = { plan, isin -> elegidos += plan to isin },
                    alElegirOtro = { otros += it },
                    alDescartar = {},
                )
            }
        }
        pantalla.onNodeWithText("Lo más probable").assertExists()
        pantalla.onNodeWithText("Es el único ETF de Benito que no compra ningún plan").assertExists()
        pantalla.onNodeWithText("Otro ETF").performClick()
        assertEquals(listOf(sinFin), otros)
        pantalla.onNodeWithText("Es este").performClick()
        assertEquals(listOf(sinFin to sp500.isin), elegidos)
    }

    @Test
    fun siElConceptoDiceUnEtfQueNoEstaSoloSeDice() {
        pantalla.setContent {
            TemaConjunta {
                PlanesDetectados(
                    listOf(conFin),
                    { "Ana" },
                    { OpcionesEtf(fondos = listOf(world), esperaA = "IE00BK5BQT80") },
                    alElegirEtf = { _, _ -> },
                    alElegirOtro = {},
                    alDescartar = {},
                )
            }
        }
        pantalla.onNodeWithText("IE00BK5BQT80", substring = true).assertExists()
        pantalla.onNodeWithText("MSCI World inventado").assertDoesNotExist()
        pantalla.onNodeWithText("Descartar").assertExists()
    }
}
