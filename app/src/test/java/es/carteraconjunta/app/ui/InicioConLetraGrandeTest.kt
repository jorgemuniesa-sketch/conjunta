package es.carteraconjunta.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.objetivos.objetivos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Inicio entero, con todas sus tarjetas y la letra del móvil al 130 %, en las cuatro vistas: ninguna cifra (un importe,
 * un tanto por ciento o los `••••` de un importe oculto) se corta. Se mira lo que mide cada texto con la letra de
 * verdad (gráficos nativos de Robolectric), en un móvil de 411 dp de ancho:
 *
 * - no se sale de lo que ocupa (un `TextoImporte` que ya no puede encogerse más, un texto recortado),
 * - no acaba en «…»,
 * - una misma cifra no se parte en dos líneas,
 * - y no se sale de la pantalla por la derecha.
 *
 * Con la pareja inventada de las capturas ([DatosCapturas]: Ana y Luis) y un objetivo, también inventado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InicioConLetraGrandeTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        app.inicioEntero()
        runBlocking {
            DatosCapturas.sembrar(app)
            app.objetivos.guardar(
                Objetivo("letra-piso", "Entrada del piso", Dinero(6_000_000), null, Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
            )
            app.alCambiarMovimientos()
        }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun ningunaCifraDeInicioSeCortaConLaLetraAl130EnNingunaVista() {
        pantalla.setContent {
            TemaConjunta {
                val densidad = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { PantallaPrincipal(app) }
            }
        }
        val vistas = listOf(Vista.TOTAL to "Total", Vista.P1 to "Ana", Vista.P2 to "Luis", Vista.CONJUNTA to "Conjunta")
        val cortadas = mutableListOf<String>()
        var miradas = 0
        for ((vista, nombre) in vistas) {
            pantalla.runOnIdle { app.preferencias.elegirVista(vista) }
            esperar("Patrimonio · $nombre")
            // Las tarjetas que calculan lo suyo aparte llegan un momento después: se espera a la última de la lista.
            esperar(if (vista == Vista.CONJUNTA) "Cuenta conjunta" else "Personalizar Inicio")
            pantalla.waitForIdle()
            val (cuantas, mal) = revisar()
            miradas += cuantas
            mal.forEach { cortadas += "$nombre: $it" }
        }
        // Que de verdad se han mirado cifras: las de Inicio entero en cuatro vistas son muchas.
        assertTrue("Solo se han mirado $miradas cifras", miradas > 80)
        assertTrue("Cifras cortadas con la letra al 130 %:\n" + cortadas.joinToString("\n"), cortadas.isEmpty())
    }

    /** Cuántas cifras hay a la vista y qué les pasa a las que no caben. */
    private fun revisar(): Pair<Int, List<String>> {
        val raiz = pantalla.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        val anchoPantalla = raiz.boundsInRoot.right
        val nodos = pantalla.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        var cuantas = 0
        val mal = mutableListOf<String>()
        for (nodo in nodos) {
            val texto = textoDe(nodo)
            val cifras = CIFRA.findAll(texto).toList()
            if (cifras.isEmpty()) continue
            cuantas += cifras.size
            val medido = medida(nodo) ?: continue
            val problemas = buildList {
                // Lo que ocupa de verdad la letra: con el texto alineado a la derecha o centrado, el párrafo se monta con
                // todo el ancho que había y `hasVisualOverflow` lo da por salido aunque quepa.
                val anchoLetra = (0 until medido.lineCount).maxOf { medido.getLineRight(it) - medido.getLineLeft(it) }
                if (anchoLetra > medido.size.width + 1) add("la letra mide ${anchoLetra.toInt()} px y el texto ${medido.size.width} px")
                if (medido.multiParagraph.didExceedMaxLines || medido.multiParagraph.height > medido.size.height + 1) add("le faltan líneas")
                if ((0 until medido.lineCount).any { medido.isLineEllipsized(it) }) add("acaba en «…»")
                // Un TextoImporte se mide sin límite y se encoge: si aun así mide más de lo que ocupa, no cabe.
                if (medido.size.width > nodo.size.width + 1) add("mide ${medido.size.width} px y tiene ${nodo.size.width} px")
                if (medido.layoutInput.text.text == texto) {
                    cifras.filter { medido.getLineForOffset(it.range.first) != medido.getLineForOffset(it.range.last) }
                        .forEach { add("«${it.value}» partida en dos líneas") }
                }
                if (nodo.boundsInRoot.right > anchoPantalla + 1) add("se sale de la pantalla")
            }
            if (problemas.isNotEmpty()) mal += "«$texto»: " + problemas.joinToString(", ")
        }
        return cuantas to mal
    }

    private fun textoDe(nodo: SemanticsNode): String =
        nodo.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString(" ") { it.text }

    private fun medida(nodo: SemanticsNode): TextLayoutResult? {
        val lista = mutableListOf<TextLayoutResult>()
        nodo.config[SemanticsActions.GetTextLayoutResult].action?.invoke(lista)
        return lista.firstOrNull()
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.onAllNodes(hasText(texto, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val ESPERA_MS = 20_000L

        /** Un importe, un tanto por ciento o un importe oculto: `-1.432,78 €`, `12,5 %`, `28,7 mil €`, `••••`. */
        val CIFRA = Regex("""[+\-−]?\d[\d.]*(,\d+)?[  ](€|%|mil[  ]€|M€)|••••""")
    }
}
