package es.carteraconjunta.app.ui.graficos

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Lo que ha cambiado en una gráfica de evolución no es una ganancia: lleva dentro lo que entra y sale de las cuentas o lo
 * aportado. Se dice en una frase en tinta, nunca en la pastilla verde o roja de la ganancia de la cartera. Datos
 * inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp")
class CambioEvolucionTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.of(2026, 10, 23)
    private val serie = listOf(SerieEvolucion("Patrimonio", Color.Black))

    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun pastillas() = pantalla.onAllNodes(
        SemanticsMatcher("una variación") { n ->
            n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("Sube ") || it.startsWith("Baja ") }
        },
    ).fetchSemanticsNodes().size

    @Test
    fun elPatrimonioQueSubeConLasNominasSeDiceEnUnaFraseYNoComoGanancia() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 7, 23), listOf(Dinero(3_550_220))),
            PuntoEvolucion(hoy, listOf(Dinero(3_932_208))),
        )
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion("Evolución del patrimonio", serie, puntos, hoy, detalleCambio = "con lo que ha entrado y salido de las cuentas")
            }
        }
        pantalla.waitForIdle()
        assertEquals(true, hay("Ha subido 3.819,88 € en este periodo, con lo que ha entrado y salido de las cuentas."))
        assertEquals(0, pastillas())
    }

    @Test
    fun laCarteraQueSubeConLoAportadoDiceCuantoSeAporto() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 9, 23), listOf(Dinero(1_000_000))),
            PuntoEvolucion(LocalDate.of(2026, 10, 5), listOf(Dinero(1_020_000)), aportado = Dinero(5_000)),
            PuntoEvolucion(hoy, listOf(Dinero(990_000)), aportado = Dinero(5_000)),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Aportado y valor", serie, puntos, hoy) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Ha bajado 100,00 € en este periodo, con 100,00 € aportados."))
        assertEquals(0, pastillas())
    }

    @Test
    fun laFraseNoDaOtroDesdeYElEjeVaSinAnoSiElPeriodoNoCruzaDeAno() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 7, 24), listOf(Dinero(3_550_220))),
            PuntoEvolucion(LocalDate.of(2026, 9, 15), listOf(Dinero(3_700_000))),
            PuntoEvolucion(hoy, listOf(Dinero(3_932_208))),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Evolución del patrimonio", serie, puntos, hoy) } }
        pantalla.waitForIdle()
        // Ningún «desde el…» distinto del de la portada, y ninguna fecha con año: el periodo no cruza de año.
        assertEquals(false, hay("desde el"))
        assertEquals(true, pantalla.onAllNodesWithText("24\u00A0jul").fetchSemanticsNodes().isNotEmpty())
        assertEquals(true, pantalla.onAllNodesWithText("23\u00A0oct").fetchSemanticsNodes().isNotEmpty())
        assertEquals(false, hay("2026"))
    }

    @Test
    fun conUnDiaElegidoLaFraseDiceDelPrimeroAEseDiaYConAnoSiCruzaDeAno() {
        pantalla.setContent {
            TemaConjunta {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.Text(
                        textoCambioEnPeriodo(Dinero(100_000), Dinero(181_240), LocalDate.of(2026, 7, 24), LocalDate.of(2026, 9, 15)),
                    )
                    androidx.compose.material3.Text(
                        textoCambioEnPeriodo(Dinero(181_240), Dinero(100_000), LocalDate.of(2025, 11, 3), LocalDate.of(2026, 1, 15)),
                    )
                }
            }
        }
        pantalla.waitForIdle()
        assertEquals(true, hay("Ha subido 812,40\u00A0€ del 24\u00A0jul al 15\u00A0sept."))
        assertEquals(true, hay("Ha bajado 812,40\u00A0€ del 3\u00A0nov 2025 al 15\u00A0ene 2026."))
    }

    @Test
    fun loQueHayHoySoloLoDiceLaFraseDeEncimaYElDeUnDiaElegidoLoDiceElGrafico() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 10, 1), listOf(Dinero(100_000))),
            PuntoEvolucion(hoy, listOf(Dinero(100_000))),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Evolución", serie, puntos, hoy) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Igual que al principio del periodo."))
        // Ni a la vista ni para el lector de pantalla: el sitio guardado para un día elegido no se lee.
        assertEquals(0, pantalla.onAllNodesWithText("1.000,00\u00A0€").fetchSemanticsNodes().size)
        pantalla.onNode(hasContentDescription("Evolución en", substring = true)).performTouchInput { click(Offset(width * 0.04f, centerY)) }
        pantalla.waitForIdle()
        assertEquals(1, pantalla.onAllNodesWithText("1.000,00\u00A0€").fetchSemanticsNodes().size)
    }

    @Test
    fun elGraficoNoSaltaLaPrimeraVezQueSeEligeUnDia() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 10, 1), listOf(Dinero(100_000))),
            PuntoEvolucion(LocalDate.of(2026, 10, 9), listOf(Dinero(120_000)), aportado = Dinero(5_000)),
            PuntoEvolucion(hoy, listOf(Dinero(130_000))),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Evolución", serie, puntos, hoy) } }
        val grafico = pantalla.onNode(hasContentDescription("Evolución en", substring = true))
        val antes = grafico.fetchSemanticsNode().positionInRoot.y
        grafico.performTouchInput { click(Offset(width * 0.3f, centerY)) }
        pantalla.waitForIdle()
        assertEquals(true, hay("Aportación: 50,00\u00A0€"))
        assertEquals(antes, grafico.fetchSemanticsNode().positionInRoot.y, 0.5f)
    }

    @Test
    fun conElLectorDePantallaSeRecorrenLosDias() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 10, 1), listOf(Dinero(100_000))),
            PuntoEvolucion(LocalDate.of(2026, 10, 9), listOf(Dinero(120_000))),
            PuntoEvolucion(hoy, listOf(Dinero(130_000))),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Evolución", serie, puntos, hoy) } }
        val grafico = pantalla.onNode(hasContentDescription("Evolución en", substring = true))
        fun estado() = grafico.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals("23\u00A0oct 2026, 1.300,00\u00A0€", estado())
        // TalkBack baja el control un poco: con pocos días, uno cada vez.
        grafico.performSemanticsAction(SemanticsActions.SetProgress) { it(1.9f) }
        assertEquals("9\u00A0oct 2026, 1.200,00\u00A0€", estado())
        grafico.performSemanticsAction(SemanticsActions.SetProgress) { it(0.9f) }
        assertEquals("1\u00A0oct 2026, 1.000,00\u00A0€", estado())
    }
}
