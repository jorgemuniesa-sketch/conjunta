package es.carteraconjunta.app.ui.graficos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Lo que eligió el dueño el 16/10/2026 para los gráficos: los días con aportación llevan su punto y, al elegirlos, se dice
 * cuánto se aportó; y cada gráfica recuerda en este móvil el último periodo elegido.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp")
class AportacionesYPeriodoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.of(2026, 10, 16)
    private val app get() = ApplicationProvider.getApplicationContext<AppConjunta>()

    private val puntos = listOf(
        PuntoEvolucion(hoy.minusDays(60), listOf(Dinero(100_000))),
        PuntoEvolucion(hoy.minusDays(30), listOf(Dinero(200_000)), aportado = Dinero(5_000)),
        PuntoEvolucion(hoy, listOf(Dinero(300_000))),
    )

    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun elegirUnDiaConAportacionDiceCuantoSeAporto() {
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion("Cartera", listOf(SerieEvolucion("Valor", Conjunta.colores.serie(0))), puntos, hoy)
            }
        }
        val aportado = "Aportación: " + Dinero(5_000).formatear()
        // El último día no tiene aportación: no se dice nada, pero la leyenda explica el punto pequeño.
        assertTrue(!hay(aportado))
        assertTrue(hay("Aportación"))
        // TalkBack lo oye en la descripción del gráfico.
        val grafico = pantalla.onNode(hasContentDescription("Con aportaciones 1 día, " + Dinero(5_000).formatear() + " en total", substring = true))
        grafico.performTouchInput { click(Offset(width * 0.45f, centerY)) }
        pantalla.waitForIdle()
        assertTrue("Al elegir el día de la compra se dice lo aportado", hay(aportado))
        // Otro día sin compras: ya no se dice.
        grafico.performTouchInput { click(Offset(width * 0.02f, centerY)) }
        pantalla.waitForIdle()
        assertTrue(!hay(aportado))
    }

    @Test
    fun sinAportacionesNoHayLeyendaNiFrase() {
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion(
                    "Patrimonio",
                    listOf(SerieEvolucion("Patrimonio", Conjunta.colores.serie(0))),
                    puntos.map { it.copy(aportado = Dinero.CERO) },
                    hoy,
                )
            }
        }
        pantalla.waitForIdle()
        assertTrue(!hay("Aportación"))
        assertEquals(0, pantalla.onAllNodes(hasContentDescription("Con aportaciones", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun elPeriodoSeRecuerdaAlSalirYVolver() {
        var visible by mutableStateOf(true)
        pantalla.setContent {
            TemaConjunta {
                if (visible) {
                    TarjetaEvolucion(
                        "Cartera",
                        listOf(SerieEvolucion("Valor", Conjunta.colores.serie(0))),
                        puntos,
                        hoy,
                        clavePeriodo = Graficas.CARTERA,
                    )
                }
            }
        }
        pantalla.onNode(hasContentDescription(Periodo.TRIMESTRE.nombre)).assertIsSelected()
        pantalla.onNode(hasContentDescription(Periodo.ANO.nombre)).performClick()
        pantalla.waitForIdle()
        assertEquals(Periodo.ANO.name, app.preferencias.periodo(Graficas.CARTERA))
        // Se sale de la pantalla y se vuelve: sigue el año, no el periodo de fábrica.
        visible = false
        pantalla.waitForIdle()
        visible = true
        pantalla.waitForIdle()
        pantalla.onNode(hasContentDescription(Periodo.ANO.nombre)).assertIsSelected()
        pantalla.onNode(hasContentDescription(Periodo.TRIMESTRE.nombre)).assertIsNotSelected()
        // Cada gráfica tiene el suyo: la del patrimonio sigue sin elegir.
        assertNull(app.preferencias.periodo(Graficas.PATRIMONIO))
    }

    @Test
    fun loGuardadoQueYaNoEsUnaOpcionValeElDeFabrica() {
        app.preferencias.guardarPeriodo(Graficas.CARTERA, "SEMANA")
        pantalla.setContent {
            TemaConjunta {
                TarjetaEvolucion("Cartera", listOf(SerieEvolucion("Valor", Conjunta.colores.serie(0))), puntos, hoy, clavePeriodo = Graficas.CARTERA)
            }
        }
        pantalla.onNode(hasContentDescription(Periodo.TRIMESTRE.nombre)).assertIsSelected()
    }
}
