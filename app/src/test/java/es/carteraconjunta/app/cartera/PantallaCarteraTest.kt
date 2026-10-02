package es.carteraconjunta.app.cartera

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/**
 * La pestaña Cartera: el último precio de cada ETF se busca fuera del hilo de la pantalla, y de un ETF solo se dice
 * que no tiene precio cuando ya se sabe. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaCarteraTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarFondo(BaseDePrueba.SP500)
            app.precios.guardar(
                listOf(
                    Precio(BaseDePrueba.WORLD.isin, LocalDate.parse("2026-09-29"), BigDecimal("101.25"), FuentePrecio.EODHD),
                    Precio(BaseDePrueba.WORLD.isin, LocalDate.parse("2026-09-30"), BigDecimal("110.5"), FuentePrecio.EODHD),
                ),
            )
        }
    }

    @Test
    fun cadaEtfSaleConSuUltimoPrecioYElQueNoTieneLoDice() {
        pantalla.setContent { TemaConjunta { PantallaCartera(app) } }

        esperar("MSCI World inventado")
        // El más reciente de los dos precios del primer ETF; el segundo ETF no tiene ninguno.
        esperar("Último precio: 110,5 € del 30/09/2026")
        esperar("Aún sin precio")
        assertEquals(1, pantalla.onAllNodesWithText("Último precio", substring = true).fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("Aún sin precio", substring = true).fetchSemanticsNodes().size)
    }

    /** Espera a que haya en pantalla un texto que lo contenga: los datos llegan de Room, fuera del hilo principal. */
    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
