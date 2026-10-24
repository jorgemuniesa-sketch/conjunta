package es.carteraconjunta.app.ui.graficos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Arrastrar el dedo por un gráfico sin salir de un día deja ese día elegido. Antes cada movimiento del dedo volvía a
 * elegir el mismo día y, como elegir el día ya elegido lo suelta, la cabecera saltaba sin parar entre ese día y el último
 * («cuando mueves una gráfica, los números de la cabecera se ven borrosos», 16/10/2026).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp")
class ArrastreGraficoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.of(2026, 10, 16)

    @Test
    fun arrastrarDentroDeUnDiaNoSueltaLaSeleccion() {
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion(
                    titulo = "Patrimonio",
                    series = listOf(SerieEvolucion("Patrimonio", Conjunta.colores.serie(0))),
                    puntos = listOf(
                        PuntoEvolucion(hoy.minusDays(60), listOf(Dinero(100_000))),
                        PuntoEvolucion(hoy.minusDays(30), listOf(Dinero(200_000))),
                        PuntoEvolucion(hoy, listOf(Dinero(300_000))),
                    ),
                    hoy = hoy,
                )
            }
        }
        val grafico = pantalla.onNode(hasContentDescription("Patrimonio", substring = true) and hasContentDescription("Al tocar el gráfico", substring = true))
        // El dedo baja cerca del primer día, cruza el umbral del arrastre y sigue moviéndose poco a poco sin llegar al
        // segundo: la cabecera tiene que decir el primer día en cada paso.
        grafico.performTouchInput {
            down(Offset(width * 0.04f, centerY))
            moveBy(Offset(viewConfiguration.touchSlop + 4f, 0f))
        }
        comprobarPrimerDia()
        repeat(5) { paso ->
            grafico.performTouchInput { moveBy(Offset(3f, 0f)) }
            comprobarPrimerDia("tras el paso ${paso + 1}")
        }
        grafico.performTouchInput { up() }
        comprobarPrimerDia("al soltar")
    }

    @Test
    fun tocarElDiaElegidoLoSuelta() {
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion(
                    titulo = "Patrimonio",
                    series = listOf(SerieEvolucion("Patrimonio", Conjunta.colores.serie(0))),
                    puntos = listOf(
                        PuntoEvolucion(hoy.minusDays(60), listOf(Dinero(100_000))),
                        PuntoEvolucion(hoy, listOf(Dinero(300_000))),
                    ),
                    hoy = hoy,
                )
            }
        }
        val grafico = pantalla.onNode(hasContentDescription("Patrimonio", substring = true) and hasContentDescription("Al tocar el gráfico", substring = true))
        grafico.performTouchInput { click(Offset(width * 0.04f, centerY)) }
        comprobarPrimerDia()
        grafico.performTouchInput { click(Offset(width * 0.04f, centerY)) }
        pantalla.waitForIdle()
        assertEquals(1, pantalla.onAllNodesWithText("Último dato", substring = true).fetchSemanticsNodes().size)
    }

    /** El calendario cambia el mes y el día de arriba solo al soltar: el gráfico avisa de cuándo empieza y acaba el arrastre. */
    @Test
    fun avisaDelPrincipioYElFinalDelArrastre() {
        val avisos = mutableListOf<String>()
        pantalla.setContent {
            TemaConjunta {
                var seleccion by remember { mutableStateOf<Int?>(null) }
                GraficoLineas(
                    fechas = List(5) { hoy.plusDays(it.toLong()) },
                    lineas = listOf(Linea("Saldo", listOf(100L, 200L, 300L, 400L, 500L), Conjunta.colores.serie(0))),
                    seleccion = seleccion,
                    alSeleccionar = { seleccion = it; avisos += "día $it" },
                    descripcion = "Saldo previsto",
                    alArrastrar = { avisos += if (it) "empieza" else "acaba" },
                )
            }
        }
        pantalla.onNode(hasContentDescription("Saldo previsto")).performTouchInput {
            down(Offset(width * 0.02f, centerY))
            moveBy(Offset(viewConfiguration.touchSlop + 2f, 0f))
            moveTo(Offset(width * 0.5f, centerY))
            up()
        }
        pantalla.waitForIdle()
        assertEquals("empieza", avisos.first())
        assertEquals("acaba", avisos.last())
        // Cada día una vez, sin repetir el mismo día dentro del arrastre.
        val dias = avisos.filter { it.startsWith("día") }
        assertEquals(dias.distinct(), dias)
        assertTrue(dias.size >= 2)
    }

    private fun comprobarPrimerDia(cuando: String = "") {
        pantalla.waitForIdle()
        assertEquals("Se ve el último dato $cuando", 0, pantalla.onAllNodesWithText("Último dato", substring = true).fetchSemanticsNodes().size)
        assertTrue("No se ve el saldo del día elegido $cuando", pantalla.onAllNodesWithText("1.000,00\u00A0€").fetchSemanticsNodes().isNotEmpty())
    }
}
