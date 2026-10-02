package es.carteraconjunta.app.cartera

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * La tarjeta «Por ETF» de Inicio: el ETF que la valoración deja con un cierre anterior al del resto lo dice en su fila.
 * Las cifras salen de [Panel.valorar] y [Panel.cifras], como en la pantalla. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class DetalleEtfTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.parse("2026-10-01")
    private val world = BaseDePrueba.WORLD
    private val sp500 = BaseDePrueba.SP500
    private val enero = LocalDate.parse("2026-01-01")
    private val datos = DatosPanel(
        partida = listOf(
            Participaciones(Persona.P1, world.isin, BigDecimal("10"), BigDecimal("100"), enero, OrigenParticipaciones.MANUAL),
            Participaciones(Persona.P2, sp500.isin, BigDecimal("2"), BigDecimal("400"), enero, OrigenParticipaciones.MANUAL),
        ),
        precios = listOf(Precio(world.isin, hoy, BigDecimal("110"), FuentePrecio.EODHD)),
        nombres = mapOf(world.isin to world.nombre, sp500.isin to sp500.nombre),
    )

    private fun pintar(precioSp500: Precio) {
        val conPrecios = datos.copy(precios = datos.precios + precioSp500)
        val cifras = Panel.cifras(Panel.valorar(conPrecios, hoy, conEstimadas = true), emptyList(), Vista.TOTAL, conPrecios.nombres)
        pantalla.setContent { TemaConjunta { DetalleEtf(cifras) } }
    }

    @Test
    fun elEtfQueLlevaMasDeUnaSemanaSinCierreDiceQueSuPrecioVaAtrasado() {
        pintar(Precio(sp500.isin, hoy.minusDays(10), BigDecimal("500"), FuentePrecio.EODHD))

        // Cada fila junta sus textos: la marca está en la del S&P 500 y solo en ella.
        pantalla.onNode(hasText(sp500.nombre) and hasText("precio atrasado")).assertExists()
        pantalla.onNode(hasText(world.nombre) and hasText("precio atrasado")).assertDoesNotExist()
        assertEquals(1, pantalla.onAllNodesWithText("precio atrasado").fetchSemanticsNodes().size)
        // Tiene precio, aunque sea viejo: no va a coste.
        assertEquals(0, pantalla.onAllNodesWithText("sin precio: a coste").fetchSemanticsNodes().size)
    }

    @Test
    fun conLosCierresDelMismoDiaNoSaleLaMarca() {
        pintar(Precio(sp500.isin, hoy, BigDecimal("500"), FuentePrecio.EODHD))

        pantalla.onNode(hasText(sp500.nombre)).assertExists()
        assertEquals(0, pantalla.onAllNodesWithText("precio atrasado").fetchSemanticsNodes().size)
    }
}
