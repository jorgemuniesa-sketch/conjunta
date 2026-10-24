package es.carteraconjunta.app.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.BaseDePrueba
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.cartera
import es.carteraconjunta.app.cartera.precios
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.pantallas.PantallaPersonalizable
import es.carteraconjunta.core.pantallas.PestanaEntrada
import es.carteraconjunta.core.pantallas.SeccionCartera
import es.carteraconjunta.core.pantallas.SeccionMovimientos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/**
 * Cada pantalla a tu gusto: ocultar una sección hace que no salga, el orden elegido se respeta, «Volver a lo de fábrica»
 * la deja como viene, la pestaña de entrada es la que se abre y Ajustes > Apariencia lleva al editor de cada pantalla.
 * Lo elegido se guarda en este móvil. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PersonalizarTest {

    @get:Rule
    val pantalla = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm1', ?, -1250, " +
                "'SUPER INVENTADO', NULL, 'banco', 'supermercado', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
    }

    /** Ana tiene 10 participaciones de un ETF inventado, que valían 100 € hace un año y hoy valen 110 €. */
    private fun conCartera() {
        val hoy = AppConjunta.hoyMadridFecha()
        val isin = BaseDePrueba.WORLD.isin
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, isin, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(365), OrigenParticipaciones.MANUAL),
            )
            app.precios.guardar(
                listOf(
                    Precio(isin, hoy.minusDays(365), BigDecimal("100"), FuentePrecio.EODHD),
                    Precio(isin, hoy, BigDecimal("110"), FuentePrecio.EODHD),
                ),
            )
        }
    }

    @Test
    fun enCarteraUnaSeccionOcultaNoSaleYSeRecuerdaEnElMovil() {
        conCartera()
        pantalla.setContent { TemaConjunta { PantallaCartera(app) } }
        esperar("¿Y si seguimos así?")

        pantalla.onNodeWithText("Personalizar Cartera").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")
        // Lo pendiente se mueve pero no se oculta: Inicio manda aquí a resolverlo.
        esperar("Pendiente de decidir")
        assertTrue(pantalla.onAllNodes(hasContentDescription("Pendiente de decidir") and isToggleable()).fetchSemanticsNodes().isEmpty())
        pantalla.onNode(hasContentDescription("¿Y si seguimos así?") and isToggleable()).performClick()
        pantalla.onNodeWithText("Hecho").performClick()

        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("¿Y si seguimos así?").fetchSemanticsNodes().isEmpty() }
        // Las demás siguen ahí, sin hueco.
        esperar("Lo que cuesta al año")
        val guardado = Preferencias(app).disposicion("cartera").value
        assertEquals("pendiente,resumen,cuadre,etf,mercado,grafico,coste,-proyeccion,gestion", guardado)
    }

    @Test
    fun enCarteraLasSeccionesSalenEnElOrdenElegido() {
        conCartera()
        pantalla.setContent { TemaConjunta { PantallaCartera(app) } }
        esperar("Vuestros ETF")
        assertTrue(arriba("Vuestros ETF", "Gestión"))

        // Un cambio hecho en otro sitio (Ajustes) se ve al momento.
        val gestionArriba = PantallaPersonalizable.CARTERA.deFabrica.let { d ->
            generateSequence(d) { it.subir(SeccionCartera.GESTION) }.first { !it.puedeSubir(SeccionCartera.GESTION) }
        }
        pantalla.runOnIdle { app.preferencias.guardarDisposicion("cartera", gestionArriba.aTexto()) }
        pantalla.waitUntil(timeoutMillis = 10_000) { arriba("Gestión", "Vuestros ETF") }
    }

    @Test
    fun enMovimientosSeOcultaUnaPiezaYVolverALoDeFabricaLaDevuelve() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Buscar")

        pantalla.onNodeWithText("Personalizar Movimientos").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")
        // La lista es la pestaña: se mueve pero no se oculta.
        esperar("Siempre a la vista")
        assertTrue(pantalla.onAllNodes(hasContentDescription("Movimientos del mes") and isToggleable()).fetchSemanticsNodes().isEmpty())
        // De fábrica no hay nada oculto y no se dice nada; al ocultar una, una línea lo cuenta.
        assertTrue(pantalla.onAllNodesWithText("con su interruptor", substring = true).fetchSemanticsNodes().isEmpty())
        pantalla.onNode(hasContentDescription("Buscar y análisis") and isToggleable()).performClick()
        esperar("Hay 1 oculta: se enseña con su interruptor.")
        pantalla.onNode(hasContentDescription("Subir Movimientos del mes")).performClick()
        pantalla.onNodeWithText("Hecho").performClick()

        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Buscar").fetchSemanticsNodes().isEmpty() }
        assertEquals("-accesos,resumen,lista,por_revisar", app.preferencias.disposicion("movimientos").value)
        val leida = PantallaPersonalizable.MOVIMIENTOS.deTexto(Preferencias(app).disposicion("movimientos").value)
        assertEquals(listOf(SeccionMovimientos.RESUMEN, SeccionMovimientos.LISTA, SeccionMovimientos.POR_REVISAR), leida.visibles)

        pantalla.onNodeWithText("Personalizar Movimientos").performScrollTo().performClick()
        esperar("Volver a lo de fábrica")
        pantalla.onNodeWithText("Volver a lo de fábrica").performClick()
        pantalla.onNodeWithText("Hecho").performClick()
        esperar("Buscar")
        assertEquals("accesos,resumen,por_revisar,lista", app.preferencias.disposicion("movimientos").value)
    }

    @Test
    fun inicioDeFabricaDiceCuantasTarjetasHayOcultas() {
        // Inicio viene corto: la línea del editor dice cuántas hay ocultas, para que nadie las dé por perdidas.
        pantalla.setContent { TemaConjunta { EditorDePantalla(app, PantallaPersonalizable.INICIO, alCerrar = {}) } }
        val ocultas = PantallaPersonalizable.INICIO.deFabrica.ocultas.size
        assertEquals(7, ocultas)
        esperar("Hay 7 ocultas: se enseñan con su interruptor.")
    }

    @Test
    fun laAppSeAbreEnLaPestanaElegidaYElBotonAtrasVuelveAElla() {
        app.preferencias.elegirPestanaEntrada(PestanaEntrada.CARTERA.id)
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodes(hasText("Cartera") and ES_PESTANA and isSelected()).fetchSemanticsNodes().isNotEmpty()
        }
        esperar("Aún no hay ETF")

        pantalla.onNode(hasText("Inicio") and ES_PESTANA).performClick()
        esperar("Patrimonio · Total")
        pantalla.runOnUiThread { pantalla.activity.onBackPressedDispatcher.onBackPressed() }
        esperar("Aún no hay ETF")
        assertEquals(1, pantalla.onAllNodes(hasText("Cartera") and ES_PESTANA and isSelected()).fetchSemanticsNodes().size)
    }

    @Test
    fun sinElegirNadaSeAbreEnInicio() {
        assertNull(app.preferencias.pestanaEntrada.value)
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")
        assertEquals(1, pantalla.onAllNodes(hasText("Inicio") and ES_PESTANA and isSelected()).fetchSemanticsNodes().size)
    }

    @Test
    fun ajustesListaLasPantallasYAbreElEditorDeCadaUna() {
        pantalla.setContent { TemaConjunta { PantallaAjustes(app, SeccionAjustes.APARIENCIA, {}) } }
        pantalla.onNodeWithText("Qué se ve en cada pantalla").performScrollTo().performClick()
        esperar("Al abrir la app")

        val editores = listOf(
            "Inicio" to "Personalizar Inicio",
            "Movimientos" to "Personalizar Movimientos",
            "Análisis del mes" to "Personalizar el análisis",
            "Cartera" to "Personalizar Cartera",
            "Pantalla de un ETF" to "Personalizar la pantalla de un ETF",
            "Pantalla de una cuenta" to "Personalizar la pantalla de una cuenta",
        )
        editores.forEach { (pantallaNombre, titulo) ->
            pantalla.onNode(hasText(pantallaNombre) and hasText("Como viene la app")).performScrollTo().performClick()
            esperar(titulo)
            pantalla.onNodeWithText("Hecho").performClick()
            pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(titulo).fetchSemanticsNodes().isEmpty() }
        }

        // Lo que se cambia aquí se guarda para esa pantalla y su fila lo dice.
        pantalla.onNode(hasText("Pantalla de un ETF") and hasText("Como viene la app")).performScrollTo().performClick()
        pantalla.onNode(hasContentDescription("Compras") and isToggleable()).performClick()
        pantalla.onNodeWithText("Hecho").performClick()
        esperar("1 de 5 oculta")
        assertEquals("posicion,precio,-compras,planes,coste", Preferencias(app).disposicion("etf").value)

        // La pestaña de entrada también se elige aquí.
        pantalla.onNode(hasText("Movimientos") and hasClickAction() and !hasText("Como viene la app")).performScrollTo().performClick()
        assertEquals(PestanaEntrada.MOVIMIENTOS, PestanaEntrada.deId(Preferencias(app).pestanaEntrada.value))
    }

    /** Si el texto [a] está más arriba que el [b] en la pantalla. */
    private fun arriba(a: String, b: String): Boolean {
        val y = { texto: String -> pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y }
        val ya = y(a) ?: return false
        val yb = y(b) ?: return false
        return ya < yb
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
