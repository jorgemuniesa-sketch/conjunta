package es.carteraconjunta.app.ui.graficos

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
    fun sinCifraGrandeElValorVaPequenoYUnaSolaVez() {
        val puntos = listOf(
            PuntoEvolucion(LocalDate.of(2026, 10, 1), listOf(Dinero(100_000))),
            PuntoEvolucion(hoy, listOf(Dinero(100_000))),
        )
        pantalla.setContent { TemaConjunta { TarjetaEvolucion("Evolución", serie, puntos, hoy, cifraGrande = false) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Igual que al principio del periodo."))
        assertEquals(1, pantalla.onAllNodesWithText("1.000,00 €").fetchSemanticsNodes().size)
    }
}
