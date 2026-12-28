package es.carteraconjunta.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
 * Inicio entero, con todas sus tarjetas y la letra del móvil al 130 %, en las cuatro vistas, y sus pantallas con más
 * cifras (vuestro patrimonio por tipo y por cuenta en cada vista, la cuenta conjunta en sus tres periodos y la pantalla
 * de cada ETF): ninguna cifra (un importe,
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
class CifrasConLetraGrandeTest {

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
        conLetraGrande { PantallaPrincipal(app) }
        val cortadas = mutableListOf<String>()
        var miradas = 0
        for ((vista, nombre) in VISTAS) {
            pantalla.runOnIdle { app.preferencias.elegirVista(vista) }
            // La frase del mes es la de cada vista: cuando está, lo demás también (Inicio sale entero de una vez).
            val suya = Regex(if (vista == Vista.TOTAL) "Lleváis gastados .* este mes" else if (vista == Vista.CONJUNTA) "De la cuenta conjunta .* este mes" else "$nombre .* este mes")
            pantalla.waitUntil(timeoutMillis = ESPERA_MS) { suya.containsMatchIn(pantalla.textos()) }
            miradas += mirar("Inicio · $nombre", cortadas)
        }
        // Que de verdad se han mirado cifras: las de Inicio entero en cuatro vistas son muchas.
        comprobar(miradas, 80, cortadas)
    }

    @Test
    fun ningunaCifraDeVuestroPatrimonioSeCortaPorTipoNiPorCuentaEnNingunaVista() {
        conLetraGrande { es.carteraconjunta.app.patrimonio.PantallaPatrimonio(app, alVolver = {}) }
        val cortadas = mutableListOf<String>()
        var miradas = 0
        for ((vista, nombre) in VISTAS) {
            pantalla.runOnIdle { app.preferencias.elegirVista(vista) }
            esperar(if (vista == Vista.TOTAL) "Entre los dos tenéis" else if (vista == Vista.CONJUNTA) "conjunta" else nombre)
            esperar("En qué está hoy")
            if (vista == Vista.CONJUNTA) {
                // Sin cartera no hay tipos que elegir: va por cuenta.
                miradas += mirar("Patrimonio · $nombre", cortadas)
                continue
            }
            miradas += mirar("Patrimonio · $nombre · por tipo", cortadas)
            pulsar("Por cuenta")
            miradas += mirar("Patrimonio · $nombre · por cuenta", cortadas)
            pulsar("Por tipo")
        }
        comprobar(miradas, 40, cortadas)
    }

    @Test
    fun ningunaCifraDeLaCuentaConjuntaSeCortaEnNingunPeriodo() {
        conLetraGrande { es.carteraconjunta.app.pareja.PantallaConjunta(app, alVolver = {}) }
        val cortadas = mutableListOf<String>()
        var miradas = 0
        esperar("De dónde viene")
        miradas += mirar("Conjunta · este mes", cortadas)
        for (periodo in listOf("Este año", "12 meses")) {
            pulsar(periodo)
            esperar(if (periodo == "Este año") "Este año han" else "En 12 meses han")
            miradas += mirar("Conjunta · $periodo", cortadas)
        }
        comprobar(miradas, 20, cortadas)
    }

    @Test
    fun ningunaCifraDeLaPantallaDeUnEtfSeCorta() {
        conLetraGrande { PantallaPrincipal(app) }
        esperar("Lo que hay")
        val cortadas = mutableListOf<String>()
        var miradas = 0
        for (etf in listOf("MSCI World Acc", "S&P 500 Acc")) {
            pantalla.onNode(hasText("Cartera") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            esperar(etf)
            pantalla.onAllNodes(hasText(etf) and hasClickAction())[0].performScrollTo().performClick()
            esperar("Precio medio")
            miradas += mirar("ETF · $etf", cortadas)
            pantalla.onNode(hasText("Cartera") and hasClickAction() and !SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .performClick()
            esperar("Vuestros ETF")
        }
        comprobar(miradas, 20, cortadas)
    }

    /** Monta [contenido] con la letra del móvil al 130 %. */
    private fun conLetraGrande(contenido: @androidx.compose.runtime.Composable () -> Unit) {
        pantalla.setContent {
            TemaConjunta {
                val densidad = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(densidad.density, fontScale = 1.3f)) { contenido() }
            }
        }
    }

    /** Mira las cifras de lo que hay en pantalla y apunta en [cortadas] las que no caben. Devuelve cuántas ha mirado. */
    private fun mirar(donde: String, cortadas: MutableList<String>): Int {
        pantalla.waitForIdle()
        val (cuantas, mal) = revisar()
        mal.forEach { cortadas += "$donde: $it" }
        return cuantas
    }

    /** Que de verdad se han mirado cifras (al menos [minimo]) y que ninguna se corta. */
    private fun comprobar(miradas: Int, minimo: Int, cortadas: List<String>) {
        assertTrue("Solo se han mirado $miradas cifras", miradas >= minimo)
        assertTrue("Cifras cortadas con la letra al 130 %:\n" + cortadas.joinToString("\n"), cortadas.isEmpty())
    }

    private fun pulsar(texto: String) {
        pantalla.onAllNodes(hasText(texto) and hasClickAction())[0].performScrollTo().performClick()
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

        val VISTAS = listOf(Vista.TOTAL to "Total", Vista.P1 to "Ana", Vista.P2 to "Luis", Vista.CONJUNTA to "Conjunta")

        /** Un importe, un tanto por ciento o un importe oculto: `-1.432,78 €`, `12,5 %`, `28,7 mil €`, `••••`. */
        val CIFRA = Regex("""[+\-−]?\d[\d.]*(,\d+)?[  ](€|%|mil[  ]€|M€)|••••""")
    }
}
