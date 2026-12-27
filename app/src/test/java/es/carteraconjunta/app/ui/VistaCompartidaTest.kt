package es.carteraconjunta.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.movimientos.PantallaMovimientos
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
 * La vista (total, conjunta o la de una persona) es una sola para toda la app: la que se elige en una pestaña es la de
 * las demás, y se recuerda en el móvil. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class VistaCompartidaTest {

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
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', 'm1', ?, -1250, " +
                "'SUPER INVENTADO', NULL, 'banco', 'supermercado', 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(AppConjunta.hoyMadrid()),
        )
    }

    @Test
    fun laVistaElegidaEnInicioEsLaDeMovimientosYSeRecuerda() {
        var enMovimientos by mutableStateOf(false)
        pantalla.setContent { TemaConjunta { if (enMovimientos) PantallaMovimientos(app) else PantallaPanel(app) } }

        // Sin haber elegido nunca, la vista es la total: la cuenta conjunta sale en Inicio.
        assertEquals(Vista.TOTAL, app.preferencias.vista.value)
        esperar("Banco Inventado")
        chip("Ana").performClick()
        esperar("No hay cuentas en esta vista.")
        assertEquals(Vista.P1, app.preferencias.vista.value)

        // En Movimientos ya está elegida la vista de Ana: el movimiento de la cuenta conjunta no sale.
        pantalla.runOnIdle { enMovimientos = true }
        esperar("No hay movimientos este mes en esta vista.")
        chip("Ana").assertIsSelected()
        assertEquals(0, pantalla.onAllNodesWithText("Super Inventado").fetchSemanticsNodes().size)

        // Y al revés: la que se elige en Movimientos es la de Inicio.
        chip("Total").performClick()
        esperar("Super Inventado")
        assertEquals(Vista.TOTAL, app.preferencias.vista.value)
        pantalla.runOnIdle { enMovimientos = false }
        esperar("Banco Inventado")
        chip("Total").assertIsSelected()

        // Se recuerda: otra lectura de las preferencias, como al volver a abrir la app, da la misma.
        chip("Conjunta").performClick()
        pantalla.waitForIdle()
        assertEquals(Vista.CONJUNTA, Preferencias(app).vista.value)
    }

    @Test
    fun laVistaRecordadaEsLaQueSaleAlAbrirCualquierPestana() {
        app.preferencias.elegirVista(Vista.P1)
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }

        esperar("No hay movimientos este mes en esta vista.")
        chip("Ana").assertIsSelected()
        // El análisis del mes, dentro de Movimientos, sigue en la misma vista.
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        chip("Ana").assertIsSelected()

        // Los presupuestos se editan en esa misma vista, y la que se elija allí es la de toda la app.
        esperar("Poner")
        pantalla.onNode(hasText("Poner") and hasClickAction()).performScrollTo().performClick()
        esperar("Gasto total del mes")
        chip("Ana").assertIsSelected()
        chip("Benito").performClick()
        pantalla.onNodeWithText("Análisis").performClick()
        esperar("Análisis de ", subcadena = true)
        chip("Benito").assertIsSelected()
        assertEquals(Vista.P2, app.preferencias.vista.value)
    }

    /** El botón de una vista en el selector. Su nombre puede salir también en otros textos de la pantalla. */
    private fun chip(vista: String) = pantalla.onNode(hasText(vista) and isSelectable())

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)
}
