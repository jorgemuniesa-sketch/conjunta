package es.carteraconjunta.app.cartera

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inicio.TarjetaInicio
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Las tarjetas de la cartera de Inicio sin cifras repetidas: lo que vale cada ETF va en «Por ETF» y su ganancia en
 * «Ganancia o pérdida por ETF»; el reparto, con las dos a la vista, solo dice la parte de cada uno. Si la otra tarjeta
 * está oculta, la cifra vuelve. Con la pareja inventada de las capturas ([DatosCapturas]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h2400dp")
class CarteraSinRepetirEnInicioTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        runBlocking { DatosCapturas.sembrar(app) }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    private fun conTarjetas(vararg ocultas: TarjetaInicio) {
        app.preferencias.disposicionInicio = TarjetaInicio.entries.joinToString(",") { (if (it in ocultas) "-" else "") + it.id }
    }

    private fun esperar(texto: String) = pantalla.waitUntil(timeoutMillis = 20_000) {
        pantalla.onAllNodes(hasText(texto, substring = true)).fetchSemanticsNodes().isNotEmpty()
    }

    private fun textos(n: SemanticsNode) = n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }

    /** La fila de un ETF en la leyenda del reparto. */
    private fun filaDelReparto(): SemanticsNode =
        pantalla.onAllNodes(hasText("MSCI World Acc") and isSelectable()).fetchSemanticsNodes().single()

    /** La fila de un ETF en «Por ETF»: la que dice sus participaciones. */
    private fun filaPorEtf(): SemanticsNode = pantalla.onAllNodes(
        SemanticsMatcher("la fila de «Por ETF»") { n -> textos(n).let { t -> "MSCI World Acc" in t && t.any { "part." in it } } },
    ).fetchSemanticsNodes().single()

    private fun conGanancia(n: SemanticsNode) =
        n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("Sube ") || it.startsWith("Baja ") }

    @Test
    fun conLasTresALaVistaCadaCifraSaleUnaVez() {
        conTarjetas()
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Por ETF")
        esperar("Reparto de la cartera")
        // El reparto dice la parte de cada ETF, sin euros: lo que vale lo dice «Por ETF».
        val reparto = textos(filaDelReparto())
        assertTrue(reparto.toString(), reparto.any { it.endsWith("%") })
        assertFalse(reparto.toString(), reparto.any { it.endsWith("€") })
        // «Por ETF» no repite la ganancia, que está en su tarjeta.
        assertFalse(conGanancia(filaPorEtf()))
        // El centro del reparto dice cuántos ETF hay: lo que vale la cartera ya está en la portada.
        assertEquals(1, pantalla.onAllNodes(hasText("2 ETF")).fetchSemanticsNodes().size)
    }

    @Test
    fun conLaOtraTarjetaOcultaLaCifraVuelve() {
        conTarjetas(TarjetaInicio.GANANCIA)
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Por ETF")
        assertTrue(conGanancia(filaPorEtf()))

        conTarjetas(TarjetaInicio.DETALLE, TarjetaInicio.PATRIMONIO)
        esperar("Reparto de la cartera")
        pantalla.waitForIdle()
        assertTrue(textos(filaDelReparto()).any { it.endsWith("€") })
        assertEquals(0, pantalla.onAllNodes(hasText("2 ETF")).fetchSemanticsNodes().size)
    }
}
