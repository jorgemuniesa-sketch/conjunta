package es.carteraconjunta.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.DatosCapturas
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pantallas.PestanaEntrada
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * Cambiar de mes y de pestaña en la app entera: el mes de la cabecera es siempre el de la lista, también después de
 * bloquear y desbloquear la app, y al entrar en una pestaña se ve su página principal y no lo último que se abrió en ella.
 * Con la pareja inventada de las capturas ([DatosCapturas]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h2400dp")
class PestanasTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = YearMonth.from(AppConjunta.hoyMadridFecha())
    private var bloqueada by mutableStateOf(false)

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.sembrarNombres()
        app.inicioEntero()
        runBlocking {
            DatosCapturas.sembrar(app)
            app.alCambiarMovimientos()
        }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    /** La app como la pone `MainActivity`: al bloquearse se quita, y al desbloquearse vuelve con lo que tenía guardado. */
    private fun abrirApp() = pantalla.setContent {
        TemaConjunta {
            val guardado = rememberSaveableStateHolder()
            AnimatedContent(bloqueada) { conBloqueo ->
                if (conBloqueo) Text("Bloqueada") else guardado.SaveableStateProvider("app") { PantallaPrincipal(app) }
            }
        }
    }

    @Test
    fun trasBloquearYDesbloquearElMesDeLaCabeceraSigueALaLista() {
        abrirApp()
        esperar("Dinero en las cuentas")
        pestana("Movimientos")
        estaEn(hoy)
        mesAnterior()
        estaEn(hoy.minusMonths(1))

        bloqueada = true
        esperar("Bloqueada")
        bloqueada = false
        // Sigue en el mes que se miraba, y las flechas van de uno en uno sin quedarse atrás.
        estaEn(hoy.minusMonths(1))
        mesAnterior()
        estaEn(hoy.minusMonths(2))
        mesAnterior()
        estaEn(hoy.minusMonths(3))
        pantalla.onNode(hasContentDescription("Mes siguiente")).performClick()
        estaEn(hoy.minusMonths(2))
    }

    @Test
    fun abiertaPorMovimientosTambien() {
        app.preferencias.elegirPestanaEntrada(PestanaEntrada.MOVIMIENTOS.id)
        abrirApp()
        estaEn(hoy)
        repeat(3) {
            mesAnterior()
            estaEn(hoy.minusMonths(it + 1L))
        }
    }

    @Test
    fun alEntrarEnUnaPestanaSeVeSuPaginaPrincipal() {
        abrirApp()
        esperar("Dinero en las cuentas")

        // Movimientos: el análisis de otro mes abierto. Al volver, la lista del mes en curso.
        pestana("Movimientos")
        estaEn(hoy)
        mesAnterior()
        estaEn(hoy.minusMonths(1))
        tocar("Análisis")
        esperar("Gastado en", subcadena = true)
        pestana("Cartera")
        esperar("Vuestros ETF")
        pestana("Movimientos")
        esperar("Palabras clave")
        estaEn(hoy)

        // Cartera: un ETF abierto. Al volver, la cartera.
        pestana("Cartera")
        esperar("Vuestros ETF")
        tocar("MSCI World Acc")
        esperar("De cada uno")
        pestana("Inicio")
        esperar("Dinero en las cuentas")
        pestana("Cartera")
        esperar("Vuestros ETF")
        noEsta("De cada uno")

        // Inicio: las cuentas abiertas. Al volver, Inicio.
        pestana("Inicio")
        esperar("Dinero en las cuentas")
        tocar("Cuentas y bancos")
        esperar("Conectar banco")
        pestana("Cartera")
        esperar("Vuestros ETF")
        pestana("Inicio")
        esperar("Dinero en las cuentas")
        noEsta("Conectar banco")
    }

    @Test
    fun tocarLaPestanaQueSeVeCierraLoQueTieneAbierto() {
        abrirApp()
        esperar("Dinero en las cuentas")
        tocar("Cuentas y bancos")
        esperar("Conectar banco")
        pestana("Inicio")
        esperar("Dinero en las cuentas")
        noEsta("Conectar banco")

        // Sin nada abierto no cambia nada: ni el mes que se mira.
        pestana("Movimientos")
        estaEn(hoy)
        mesAnterior()
        estaEn(hoy.minusMonths(1))
        pestana("Movimientos")
        estaEn(hoy.minusMonths(1))
    }

    @Test
    fun deAjustesSeVuelveADondeSeEstaba() {
        abrirApp()
        esperar("Dinero en las cuentas")
        pestana("Movimientos")
        estaEn(hoy)
        mesAnterior()
        estaEn(hoy.minusMonths(1))
        pantalla.onNode(hasText("Ajustes") and hasClickAction() and !ES_PESTANA).performClick()
        esperar("Vosotros")
        pantalla.onNode(hasContentDescription("Volver") and hasClickAction()).performClick()
        estaEn(hoy.minusMonths(1))
    }

    private fun mesAnterior() = pantalla.onNode(hasContentDescription("Mes anterior")).performClick()

    /** El mes está en la cabecera y todos los días de la lista son suyos. */
    private fun estaEn(mes: YearMonth) {
        val nombre = NOMBRES[mes.monthValue - 1]
        val esperado = if (mes.year == hoy.year) nombre else "$nombre ${mes.year}"
        var visto = ""
        val bien = runCatching {
            pantalla.waitUntil(ESPERA_MS) {
                val textos = textos()
                val dias = textos.mapNotNull { DIA.matchEntire(it)?.groupValues?.get(1) }.toSet()
                visto = "cabecera: ${textos.filter { t -> NOMBRES.any { t.lowercase().startsWith(it) } }}, días de: $dias"
                textos.any { it.lowercase() == esperado } && dias.all { it == nombre } && (dias.isNotEmpty() || mes == hoy)
            }
        }.isSuccess
        assertTrue("Se esperaba $esperado; $visto", bien)
    }

    private fun textos(): List<String> =
        pantalla.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { nodo -> nodo.config[SemanticsProperties.Text].map { it.text } }

    private fun tocar(texto: String) = pantalla.onNode(hasText(texto) and hasClickAction() and !ES_PESTANA).performScrollTo().performClick()

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and ES_PESTANA).performClick()
    }

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena, limite = ESPERA_MS)

    private fun noEsta(texto: String) {
        pantalla.waitForIdle()
        assertTrue(pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty())
    }

    private companion object {
        const val ESPERA_MS = 15_000L
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        val NOMBRES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

        /** El título de un día de la lista: «Lunes, 30 de noviembre». */
        val DIA = Regex("""\p{L}+, \d+ de (\p{L}+)(?: de \d+)?""")
    }
}
