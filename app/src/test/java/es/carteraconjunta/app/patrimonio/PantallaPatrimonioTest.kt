package es.carteraconjunta.app.patrimonio

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.cartera.Panel
import es.carteraconjunta.app.cartera.panel
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La pantalla de vuestro patrimonio con los datos inventados de las capturas (Ana y Luis): lo de hoy es lo mismo que
 * Inicio, se mira por tipo o por cuenta, sigue la vista elegida en toda la app y de ella se vuelve.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3200dp")
class PantallaPatrimonioTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        runBlocking { DatosCapturas.sembrar(app) }
    }

    @After
    fun quitar() = KeystoreDePrueba.quitar()

    /** El patrimonio que enseña Inicio en [vista], con las mismas cuentas y la misma cartera. */
    private fun deInicio(vista: Vista): String = runBlocking {
        val datos = app.panel.leerDatos()
        Panel.cifras(Panel.valorar(datos, hoy), datos.cuentas, vista, emptyMap()).patrimonio.formatear()
    }

    @Test
    fun loDeHoyEsLoDeInicioYSeVePorTipoYPorCuenta() {
        app.preferencias.elegirVista(Vista.TOTAL)
        abrir()
        esperar("Patrimonio · Total")
        esperar(deInicio(Vista.TOTAL))
        esperar("Hoy, por tipo")
        // El mismo nombre que en Inicio: «Cuentas», no «Efectivo» (que es la categoría del dinero sacado del cajero).
        esperar("Cuentas")
        assertEquals(0, pantalla.onAllNodesWithText("Efectivo").fetchSemanticsNodes().size)
        esperar("Evolución")

        pantalla.onNode(hasText("Por cuenta") and hasClickAction()).performClick()
        esperar("Hoy, por cuenta")
        esperar("Cartera de Ana")
        esperar("Cartera de Luis")
        esperar("Ibercaja · Conjunta", subcadena = true)
        nadaDeReparto()
    }

    @Test
    fun sigueLaVistaElegidaYLaConjuntaSoloTieneSusCuentas() {
        app.preferencias.elegirVista(Vista.TOTAL)
        abrir()
        esperar("Patrimonio · Total")
        pantalla.onNode(hasText("Conjunta") and hasClickAction()).performClick()
        esperar("Patrimonio · Conjunta")
        esperar(deInicio(Vista.CONJUNTA))
        assertEquals(Vista.CONJUNTA, app.preferencias.vista.value)
        // Sin cartera no hay «por tipo»: se ve por cuenta, y sin carteras de nadie.
        esperar("Hoy, por cuenta")
        assertEquals(0, pantalla.onAllNodesWithText("Por tipo").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Cartera de", substring = true).fetchSemanticsNodes().size)

        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        esperar("Patrimonio · Ana")
        esperar(deInicio(Vista.P1))
        pantalla.onNode(hasText("Por cuenta") and hasClickAction()).performClick()
        esperar("Cartera de Ana")
        assertEquals(0, pantalla.onAllNodesWithText("Cartera de Luis").fetchSemanticsNodes().size)
    }

    @Test
    fun laEvolucionEmpiezaElPrimerDiaQueSeSabeYDiceCuantoHaCambiado() {
        app.preferencias.elegirVista(Vista.TOTAL)
        abrir()
        pantalla.waitUntil(timeoutMillis = 15_000) { app.patrimonio.estado.value != null }
        val total = app.patrimonio.estado.value!!.getValue(Vista.TOTAL)
        // Los datos inventados tienen meses de movimientos: hay días de los que se sabe todo.
        assertEquals(true, total.conHistoria)
        assertEquals(hoy, total.evolucion.last().fecha)
        esperar("desde el ", subcadena = true)
    }

    @Test
    fun loQueHaCambiadoElPatrimonioSeDiceEnTintaYNoComoUnaGanancia() {
        app.preferencias.elegirVista(Vista.TOTAL)
        abrir()
        pantalla.waitUntil(timeoutMillis = 15_000) { app.patrimonio.estado.value != null }
        // Lleva dentro las nóminas y los gastos: una frase, no la pastilla verde o roja de la ganancia de la cartera.
        esperar("con lo que ha entrado y salido de las cuentas.", subcadena = true)
        val pastillas = pantalla.onAllNodes(
            SemanticsMatcher("una variación") { n ->
                n.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }.any { it.startsWith("Sube ") || it.startsWith("Baja ") }
            },
        ).fetchSemanticsNodes()
        assertEquals(0, pastillas.size)
    }

    @Test
    fun seVuelveConElBotonDeArriba() {
        var vueltas = 0
        pantalla.setContent { TemaConjunta { PantallaPatrimonio(app, alVolver = { vueltas++ }) } }
        esperar("Patrimonio", subcadena = true)
        pantalla.onNodeWithText("Inicio").performClick()
        assertEquals(1, vueltas)
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaPatrimonio(app, alVolver = {}) } }
    }

    /** Lo que el dueño no quiere ver: nada de quién pone más ni de deber. */
    private fun nadaDeReparto() {
        listOf("quilibrio", "ha aportado", "le faltan", "debe", "Aportaci").forEach { texto ->
            assertEquals(texto, 0, pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().size)
        }
    }

    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 15_000) { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() }
    }
}
