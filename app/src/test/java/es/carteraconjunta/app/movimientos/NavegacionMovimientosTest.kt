package es.carteraconjunta.app.movimientos

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La pestaña Movimientos enseña la lista nada más entrar y lleva al buscador y al análisis del mes, donde están los
 * presupuestos y los gráficos. De cada pantalla se vuelve a la anterior. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class NavegacionMovimientosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, NULL, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm1', ?, -1250, " +
                "'SUPER INVENTADO', NULL, 'banco', 'supermercado', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
    }

    @Test
    fun elBuscadorSeAbreDesdeLaListaYSeCierra() {
        abrir()
        pantalla.onNodeWithText("Buscar").performClick()
        esperar("Buscar movimientos")
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Análisis")
    }

    @Test
    fun elAnalisisSeAbreDesdeLaListaYVuelve() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun laListaSaleNadaMasEntrarYLosGraficosEstanEnElAnalisis() {
        abrir()
        esperar("SUPER INVENTADO")
        // En la lista ya no están los presupuestos ni los gráficos: están en Análisis.
        assertEquals(0, pantalla.onAllNodesWithText("Presupuestos").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Gastos por categoría").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Presupuestos")
        esperar("Gastos por categoría")
    }

    @Test
    fun alVolverDelAnalisisLaListaYaTieneSusMovimientos() {
        abrir()
        esperar("SUPER INVENTADO")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        // Lo del mes se recuerda por encima de las pantallas interiores: al volver no hay que esperar a que se lea y se
        // calcule otra vez, así que la lista no pasa por «Cargando…» ni pierde su sitio.
        assertEquals(1, pantalla.onAllNodesWithText("SUPER INVENTADO").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Cargando…").fetchSemanticsNodes().size)
    }

    @Test
    fun enUnaVistaSinMovimientosSeDiceQueNoHayYEnOtraSalen() {
        abrir()
        esperar("SUPER INVENTADO")
        // La cuenta inventada es conjunta: en la vista de Ana no hay movimientos este mes.
        pantalla.onNodeWithText("Ana").performClick()
        esperar("No hay movimientos este mes en esta vista.")
        assertEquals(0, pantalla.onAllNodesWithText("SUPER INVENTADO").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("SUPER INVENTADO")
        assertEquals(0, pantalla.onAllNodesWithText("No hay movimientos este mes en esta vista.").fetchSemanticsNodes().size)
    }

    @Test
    fun laListaSigueDondeEstabaCuandoAndroidVuelveACrearLaPantalla() {
        // Un día con muchos movimientos, para que la lista no quepa en la pantalla.
        val sql = app.db.openHelper.writableDatabase
        for (i in 1..60) {
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, -100, ?, NULL, 'banco', " +
                    "'compras', 'auto', NULL, 1, 'movil-a', 0)",
                arrayOf<Any>("n$i", AppConjunta.hoyMadrid(), "COMPRA INVENTADA $i"),
            )
        }
        val recreacion = StateRestorationTester(pantalla)
        recreacion.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("COMPRA INVENTADA 1")
        pantalla.onNodeWithText("COMPRA INVENTADA 60").performScrollTo()
        pantalla.onNodeWithText("COMPRA INVENTADA 60").assertIsDisplayed()
        pantalla.onNodeWithText("Buscar").assertIsNotDisplayed()

        // Como al girar el móvil o al volver de otra pestaña: los movimientos se vuelven a leer, y la lista no se pinta
        // hasta tenerlos, así que su posición guardada sigue valiendo.
        recreacion.emulateSavedInstanceStateRestore()
        esperar("COMPRA INVENTADA 60")
        pantalla.onNodeWithText("COMPRA INVENTADA 60").assertIsDisplayed()
        pantalla.onNodeWithText("Buscar").assertIsNotDisplayed()
    }

    @Test
    fun losPresupuestosSeEditanDesdeElAnalisisYSeVuelveAEl() {
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("No hay presupuestos en esta vista.")
        pantalla.onNodeWithText("Editar").performClick()
        esperar("Gasto total del mes")
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Buscar")
    }

    @Test
    fun elPresupuestoDeLaVistaYDelMesSeVeEnElAnalisis() {
        runBlocking {
            app.presupuestos.guardar(Vista.TOTAL, null, Dinero(50_000), YearMonth.from(AppConjunta.hoyMadridFecha()))
        }
        abrir()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Gasto total del mes")
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Buscar")
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room por flujos, fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
