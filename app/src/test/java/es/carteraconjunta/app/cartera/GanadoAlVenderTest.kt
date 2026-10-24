package es.carteraconjunta.app.cartera

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Lo ganado al vender (decisión del dueño del 24 de octubre de 2026): Luis vende 3 de sus 8,25 participaciones del S&P
 * 500 a 530,10 € de media, así que de lo invertido salen 1.590,30 € y lo demás de lo cobrado es lo ganado. Se ve aparte,
 * una sola vez en Inicio, en Cartera y en la pantalla del ETF; sin ventas no sale. Con la pareja inventada de las
 * capturas ([DatosCapturas]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h2400dp")
class GanadoAlVenderTest {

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

    private fun nodos(texto: String) = pantalla.onAllNodes(hasText(texto, substring = true), useUnmergedTree = true).fetchSemanticsNodes()

    private fun esperar(texto: String) = pantalla.waitUntil(timeoutMillis = 20_000) { nodos(texto).isNotEmpty() }

    private fun texto(nodo: androidx.compose.ui.semantics.SemanticsNode) =
        nodo.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text }

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        pantalla.waitForIdle()
    }

    @Test
    fun lasCifrasDelPanelLlevanLoRealizadoAparte() {
        val cobrado = runBlocking { DatosCapturas.conVentaDeLuis(app) }
        val ganado = Dinero(cobrado - 159_030)
        val datos = DatosPanel(
            partida = runBlocking { app.db.cartera().participaciones() }.mapNotNull { it.aModelo() },
            compras = runBlocking { app.db.cartera().leerCompras() }.mapNotNull { it.aModelo() },
            precios = runBlocking { app.db.cartera().leerPrecios() }.mapNotNull { it.aModelo() },
        )
        val hoy = AppConjunta.hoyMadridFecha()
        val v = Panel.valorar(datos, hoy)
        val luis = Panel.cifras(v, emptyList(), Vista.P2, emptyMap())
        val total = Panel.cifras(v, emptyList(), Vista.TOTAL, emptyMap())
        assertEquals(ganado, luis.realizada)
        assertEquals(ganado, total.realizada)
        assertEquals(Dinero.CERO, Panel.cifras(v, emptyList(), Vista.P1, emptyMap()).realizada)
        // Luis tenía 8,25 a 530,10 € (4.373,33 €) más su plan del World: del S&P 500 le quedan 2.783,03 € invertidos.
        assertEquals(Dinero(278_303), v.p2.etfs.single { it.isin == "IE00B5BMR087" }.invertido)
        // La ganancia de lo que queda es lo que vale menos lo invertido que queda.
        assertEquals(luis.valor - luis.invertido, luis.ganancia)
    }

    @Test
    fun sinVentasNoSale() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")
        pantalla.waitForIdle()
        assertTrue(nodos("al vender").isEmpty())
        pestana("Cartera")
        esperar("Vuestros ETF")
        assertTrue(nodos("al vender").isEmpty())
    }

    @Test
    fun conUnaVentaSeVeUnaVezEnInicioEnCarteraYEnElEtf() {
        val cobrado = runBlocking { DatosCapturas.conVentaDeLuis(app) }
        val ganado = "+" + Dinero(cobrado - 159_030).formatear()
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }

        esperar("Ganado al vender")
        assertEquals("Ganado al vender $ganado", texto(nodos("al vender").single()))

        pestana("Cartera")
        esperar("Vuestros ETF")
        esperar("Ganado al vender")
        assertEquals("Ganado al vender $ganado", texto(nodos("al vender").single()))

        pantalla.onNode(hasText("S&P 500 Acc") and hasClickAction()).performScrollTo().performClick()
        esperar("Posición · Total")
        esperar("Ganado al vender")
        assertEquals("Ganado al vender $ganado", texto(nodos("Ganado al vender").single()))
        // En la fila de Luis, con lo invertido y el precio medio, que no cambia al vender.
        assertTrue(nodos("vender").any { "ganado al vender $ganado".replace(' ', ' ') in texto(it) })
    }
}
