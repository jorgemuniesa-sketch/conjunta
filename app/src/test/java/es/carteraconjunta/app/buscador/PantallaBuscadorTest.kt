package es.carteraconjunta.app.buscador

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La pantalla del buscador: busca al escribir (tras una pequeña espera, fuera del hilo de la pantalla), distingue lo que
 * aún se está buscando de lo que no da resultados y usa la vista de toda la app. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class PantallaBuscadorTest {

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
        movimiento("m1", -1250, "SUPER INVENTADO", "supermercado")
        movimiento("m2", -800, "FARMACIA INVENTADA", "salud")
    }

    @Test
    fun alEscribirSeBuscaYLoQueNoCumpleDejaDeSalir() {
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("SUPER INVENTADO")
        esperar("FARMACIA INVENTADA")
        esperar("2 movimientos")

        pantalla.onNode(hasSetTextAction()).performTextInput("farmacia")
        // La búsqueda llega un momento después de la última tecla: se espera a que el otro movimiento deje de salir.
        esperarQueNoEste("SUPER INVENTADO")
        esperar("FARMACIA INVENTADA")
        esperar("1 movimiento")

        // Al borrar el texto vuelven a salir todos.
        pantalla.onNodeWithText("Borrar").performClick()
        esperar("SUPER INVENTADO")
        esperar("2 movimientos")
    }

    @Test
    fun alEscribirNoSeBuscaHastaQuePasaUnMomentoDesdeLaUltimaTecla() {
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("SUPER INVENTADO")

        // Con el reloj de la pantalla parado, la espera desde la última tecla no pasa sola.
        pantalla.mainClock.autoAdvance = false
        pantalla.onNode(hasSetTextAction()).performTextInput("farm")
        pantalla.mainClock.advanceTimeBy(100)
        pantalla.onNode(hasSetTextAction()).performTextInput("acia")
        // 200 ms después de la última tecla (y 300 desde la primera) aún no se ha buscado: sigue lo que había. La pausa
        // real da tiempo a que llegara una búsqueda hecha antes de tiempo, que se hace en otro hilo.
        pantalla.mainClock.advanceTimeBy(200)
        Thread.sleep(300)
        assertEquals(1, pantalla.onAllNodesWithText("SUPER INVENTADO").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodesWithText("2 movimientos").fetchSemanticsNodes().size)

        // Pasados los 250 ms se busca, y solo queda lo que cumple el texto entero.
        pantalla.mainClock.advanceTimeBy(100)
        pantalla.mainClock.autoAdvance = true
        esperarQueNoEste("SUPER INVENTADO")
        esperar("1 movimiento")
    }

    @Test
    fun sinResultadosSeDiceQueNingunoCumpleLosFiltros() {
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("SUPER INVENTADO")
        // Con los movimientos ya en pantalla no se ha dicho en ningún momento que no hay ninguno.
        assertEquals(0, pantalla.onAllNodesWithText("Ningún movimiento cumple los filtros.").fetchSemanticsNodes().size)

        pantalla.onNode(hasSetTextAction()).performTextReplacement("esto no existe")
        esperar("Ningún movimiento cumple los filtros.")
        esperarQueNoEste("SUPER INVENTADO")
        esperar("0 movimientos")
    }

    @Test
    fun elFiltroSeConservaCuandoAndroidVuelveACrearLaPantalla() {
        val recreacion = StateRestorationTester(pantalla)
        recreacion.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("SUPER INVENTADO")
        pantalla.onNode(hasSetTextAction()).performTextInput("farmacia")
        esperarQueNoEste("SUPER INVENTADO")

        // Como al girar el móvil: la pantalla se vuelve a crear con lo que guardó.
        recreacion.emulateSavedInstanceStateRestore()

        pantalla.onNode(hasSetTextAction()).assertTextContains("farmacia")
        esperar("FARMACIA INVENTADA")
        esperar("1 movimiento")
        assertEquals(0, pantalla.onAllNodesWithText("SUPER INVENTADO").fetchSemanticsNodes().size)
    }

    @Test
    fun tocarUnResultadoAbreSuDetalleYAlVolverDeCrearUnaReglaElFiltroSigue() {
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("SUPER INVENTADO")
        pantalla.onNode(hasSetTextAction()).performTextInput("farmacia")
        esperarQueNoEste("SUPER INVENTADO")

        // El mismo detalle que en la lista del mes, con sus acciones.
        pantalla.onNodeWithText("FARMACIA INVENTADA").performClick()
        esperar("Cambiar la categoría")
        pantalla.onNodeWithText("Crear una regla con este comercio").performClick()
        esperar("Regla nueva")
        pantalla.onNode(hasSetTextAction()).assertTextContains("farmacia inventada")

        // De la regla se vuelve al buscador, que sigue con su texto y sus resultados.
        pantalla.onNodeWithText("Buscar movimientos").performClick()
        esperar("FARMACIA INVENTADA")
        pantalla.onNode(hasSetTextAction()).assertTextContains("farmacia")
        esperar("1 movimiento")
        assertEquals(0, pantalla.onAllNodesWithText("SUPER INVENTADO").fetchSemanticsNodes().size)
    }

    @Test
    fun laVistaDelBuscadorEsLaDeTodaLaApp() {
        // La vista recordada es la de Ana, que no tiene cuentas: el buscador se abre ya en ella y no encuentra nada.
        app.preferencias.elegirVista(Vista.P1)
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("Ningún movimiento cumple los filtros.")
        chip("Ana").assertIsSelected()

        // Al cambiarla aquí cambia para toda la app.
        chip("Total").performClick()
        esperar("SUPER INVENTADO")
        assertEquals(Vista.TOTAL, app.preferencias.vista.value)
    }

    @Test
    fun alCambiarDeVistaUnaCuentaElegidaQueNoEsDeEsaVistaDejaDeFiltrar() {
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('de-ana', 'Broker Inventado', 'ES', 'Cuenta de Ana', NULL, " +
                "'EUR', 'p1', 'p1', NULL, NULL, NULL, NULL, 'activa', NULL, 'hash-de-ana', NULL, 1, 'movil-a', 0)",
        )
        movimiento("m3", -5000, "PLAN INVENTADO", "inversion", cuenta = "de-ana")
        pantalla.setContent { TemaConjunta { PantallaBuscador(app, alCerrar = {}) } }
        esperar("PLAN INVENTADO")

        // En el total se elige la cuenta de Ana: solo salen sus movimientos.
        pantalla.onNodeWithText("Más filtros").performClick()
        chip("Cuenta de Ana").performClick()
        pantalla.onNodeWithText("Ocultar filtros").performClick()
        esperarQueNoEste("SUPER INVENTADO")
        esperar("PLAN INVENTADO")

        // En la vista conjunta esa cuenta no está ni entre los filtros: no deja la lista vacía sin que se vea por qué.
        chip("Conjunta").performClick()
        esperar("SUPER INVENTADO")
        esperarQueNoEste("PLAN INVENTADO")
        esperar("Más filtros")
    }

    private fun movimiento(id: String, centimos: Long, descripcion: String, categoria: String, cuenta: String = "conjunta") {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, " +
                "'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, id, AppConjunta.hoyMadrid(), centimos, descripcion, categoria),
        )
    }

    /** El botón de una vista en la fila de vistas. */
    private fun chip(vista: String) = pantalla.onNode(hasText(vista) and isSelectable())

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y la búsqueda se hace fuera del hilo principal. */
    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun esperarQueNoEste(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty()
        }
    }
}
