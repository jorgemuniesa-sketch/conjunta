package es.carteraconjunta.app.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La app entera, recorrida como lo haría una persona: de Inicio a cada una de sus pantallas interiores y vuelta, de un
 * movimiento a su detalle, de la cartera a un ETF y, en Ajustes, cada fila del menú con su vuelta. Y que, con los
 * importes ocultos, ninguna tarjeta de Inicio enseña una cifra. Con la pareja inventada de las capturas
 * ([DatosCapturas]: Ana y Luis) y un objetivo, también inventado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class RecorridoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        // Robolectric no trae el Keystore de Android: sin uno, Ajustes no puede mirar qué claves hay.
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        // Todas las tarjetas de Inicio a la vista (de fábrica viene corto): el recorrido pasa por todas.
        app.inicioEntero()
        runBlocking {
            DatosCapturas.sembrar(app)
            app.objetivos.guardar(
                Objetivo("rec-piso", "Entrada del piso", Dinero(6_000_000), null, Vista.TOTAL, QueCuenta.TODO, null, IconoObjetivo.CASA, 1),
            )
            app.alCambiarMovimientos()
        }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun deInicioASusPantallasInterioresYVuelta() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")

        // Tocar una cuenta abre directamente la suya, y de ella se vuelve a Inicio, no a la lista.
        pantalla.onNode(hasText("Cuenta nómina") and hasClickAction()).performScrollTo().performClick()
        esperar("Leer ahora")
        esperar("Últimos movimientos")
        volverA("Inicio")
        esperar("Patrimonio · Total")

        // La lista de cuentas sigue en «Gestionar».
        pantalla.onNode(hasText("Gestionar") and hasClickAction()).performScrollTo().performClick()
        esperar("Conectar banco")
        volverA("Inicio")
        esperar("Patrimonio · Total")

        // La cuenta conjunta: lo que entra, lo que sale y lo que queda.
        pantalla.onNode(hasText("Cuenta conjunta") and hasClickAction()).performScrollTo().performClick()
        esperar("De dónde viene")
        volverA("Inicio")
        esperar("Patrimonio · Total")

        // Los objetivos.
        esperar("Entrada del piso")
        pantalla.onNode(hasText("Ver todos") and hasClickAction()).performScrollTo().performClick()
        esperar("Añadir")
        esperar("Entrada del piso")
        volverA("Inicio")
        esperar("Patrimonio · Total")
        esperar("Personalizar Inicio")
    }

    @Test
    fun deUnMovimientoASuDetalleYDeLaCarteraAUnEtf() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")

        pestana("Movimientos")
        // El día 1 de cada mes Luis manda su parte a la cuenta de casa: ese movimiento está siempre en el mes en curso.
        val concepto = "Transferencia de Luis Gastos de Casa"
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            runCatching { pantalla.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(concepto)) }.isSuccess
        }
        pantalla.onNode(hasText(concepto) and hasClickAction()).performClick()
        esperar("Categoría")
        esperar("Cuenta de casa", subcadena = true)
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }

        pestana("Cartera")
        esperar("Vuestros ETF")
        pantalla.onNode(hasText("MSCI World Acc") and hasClickAction()).performScrollTo().performClick()
        esperar("Posición · Total")
        volverA("Cartera")
        esperar("Vuestros ETF")
    }

    @Test
    fun cadaFilaDeAjustesAbreSuPantallaYVuelveAlMenu() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")
        pestana("Ajustes")
        esperar("Vosotros")

        // Cada fila, con algo que solo está dentro de su pantalla. El título de la pantalla es el de la fila.
        listOf(
            // La fila de los nombres es la tarjeta de los dos, arriba del todo.
            "Ana y Luis" to "Este móvil es de Ana.",
            "Cuentas" to "Conectar banco",
            "Presupuestos" to "Gasto total del mes",
            "Sincronizar" to "Sincronizar ahora",
            "Copias de los datos" to "Exportar datos",
            "Claves de los bancos" to "Clave de Ana",
            "Precios de los ETF" to "API token de EODHD",
            "Apariencia" to "Ocultar los importes de Inicio",
            "Avisos" to "Mostrar el detalle con el móvil bloqueado",
            "Primeros pasos" to "Activad los avisos",
        ).forEach { (fila, dentro) ->
            pantalla.onNode(hasText(fila) and hasClickAction() and !ES_PESTANA).performScrollTo().performClick()
            esperar(dentro)
            // Un solo título: el de la pantalla, sin repetirlo en una tarjeta de dentro. Las pantallas de sincronizar,
            // copias y avisos lo traían en su tarjeta: ahora llevan el de la fila, como las demás de Ajustes.
            val titulos = pantalla.onAllNodes(hasText(fila) and ES_ENCABEZADO).fetchSemanticsNodes().size
            assertTrue("$fila: $titulos títulos", titulos <= 1)
            if (fila in CON_EL_TITULO_DE_LA_FILA) assertEquals(fila, 1, titulos)
            volverA("Ajustes")
            esperar("Vosotros")
        }
    }

    @Test
    fun conLosImportesOcultosNingunaTarjetaDeInicioEnsenaUnaCifra() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")
        // A la vista hay importes en todas las tarjetas: la prueba no pasa por no haber nada que tapar.
        TARJETAS_CON_IMPORTES.forEach { esperar(it) }
        assertTrue(importesALaVista().isNotEmpty())

        pantalla.onNode(hasContentDescription("Ocultar importes")).performClick()
        esperar("••••", subcadena = true)

        // En las cuatro vistas: patrimonio, este mes, cuentas, conjunta, objetivos, destacado, próximos cargos y la cartera.
        listOf("Total", "Ana", "Luis", "Conjunta").forEach { vista ->
            pantalla.onNode(hasText(vista) and isSelectable()).performScrollTo().performClick()
            esperar("Patrimonio · $vista")
            pantalla.waitForIdle()
            assertEquals("Importes a la vista en $vista", emptyList<String>(), importesALaVista())
        }
        // Siguen estando las tarjetas (en la vista total, todas), solo que sin cifras.
        pantalla.onNode(hasText("Total") and isSelectable()).performScrollTo().performClick()
        esperar("Patrimonio · Total")
        TARJETAS_CON_IMPORTES.forEach { esperar(it) }
    }

    /** Los textos de la pantalla (también los que solo oye un lector) que llevan una cifra en euros. */
    private fun importesALaVista(): List<String> =
        pantalla.onAllNodes(SemanticsMatcher("cualquiera") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { nodo ->
            val textos = nodo.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            val descripciones = nodo.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            (textos + descripciones).filter { IMPORTE.containsMatchIn(it) }
        }

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and ES_PESTANA).performClick()
    }

    /** La vuelta de arriba de una pantalla interior, que lleva el nombre de adonde vuelve. */
    private fun volverA(nombre: String) {
        pantalla.onNode(hasText(nombre) and hasClickAction() and !ES_PESTANA).performClick()
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = ESPERA_MS) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        const val ESPERA_MS = 15_000L
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val ES_ENCABEZADO = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

        /** Una cifra seguida del euro: «1.234,56 €», «50 €», «12,3 k€». */
        val IMPORTE = Regex("""\d[\d.,]*[\s\u00A0]*[kM]?[\s\u00A0]*€""")

        val CON_EL_TITULO_DE_LA_FILA = setOf("Sincronizar", "Copias de los datos", "Claves de los bancos", "Precios de los ETF", "Apariencia", "Avisos")

        /** El título de las tarjetas de Inicio que salen siempre con estos datos, sea el día que sea. */
        val TARJETAS_CON_IMPORTES = listOf("Este mes", "Cuentas", "Cuenta conjunta", "Objetivos", "Reparto de la cartera", "Por ETF")
    }
}
