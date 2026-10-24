package es.carteraconjunta.app.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El armazón de la app: el ojo de la cabecera de Inicio que tapa los importes, y cómo se llega desde los primeros pasos
 * de Inicio a la pantalla de Ajustes o a la pestaña donde se hace cada uno. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaPrincipalTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
    }

    @Test
    fun elOjoDeInicioTapaSusImportesSeRecuerdaYSoloEstaEnInicio() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Patrimonio · Total")
        assertEquals(0, pantalla.onAllNodesWithText(OCULTO).fetchSemanticsNodes().size)

        pantalla.onNode(hasContentDescription("Ocultar importes")).performClick()
        esperar(OCULTO)
        // Se recuerda en este móvil: otra lectura de las preferencias, como al volver a abrir la app, lo ve.
        assertTrue(Preferencias(app).importesOcultos.value)

        // En las demás pestañas no hay ojo: ocultar los importes es cosa de Inicio.
        pestana("Movimientos")
        pantalla.waitForIdle()
        assertEquals(0, pantalla.onAllNodesWithContentDescription("Mostrar importes").fetchSemanticsNodes().size)

        // Al volver sigue como se dejó, y el mismo botón los enseña otra vez.
        pestana("Inicio")
        esperar(OCULTO)
        pantalla.onNode(hasContentDescription("Mostrar importes")).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(OCULTO).fetchSemanticsNodes().isEmpty() }
        assertFalse(Preferencias(app).importesOcultos.value)
    }

    @Test
    fun enUnaPantallaInteriorDeInicioLosImportesSeVenYNoHayOjo() {
        app.preferencias.ocultarImportes(true)
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar(OCULTO)

        pantalla.onNodeWithText("Gestionar").performScrollTo().performClick()
        esperar("Conectar banco")
        // Quien entra a gestionar las cuentas va a ver sus saldos.
        esperar("1.500,00\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithContentDescription("Mostrar importes").fetchSemanticsNodes().size)

        pantalla.onNode(hasText("Inicio") and hasClickAction() and !ES_PESTANA).performClick()
        esperar(OCULTO)
        pantalla.onNode(hasContentDescription("Mostrar importes")).assertExists()
    }

    @Test
    fun losPrimerosPasosDeInicioLlevanALaPantallaDeAjustesOALaPestanaDondeSeHacen() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Primeros pasos")

        // La clave se importa en Ajustes > Claves de los bancos: se llega a esa pantalla, no al menú.
        pantalla.onNodeWithText("Importad vuestra clave de Enable Banking").performScrollTo().performClick()
        esperar("Clave de Ana")
        esperar("Importar la clave")
        // La vuelta de arriba deja en el menú de Ajustes.
        pantalla.onNode(hasText("Ajustes") and hasClickAction() and !ES_PESTANA).performClick()
        esperar("Vosotros")

        pestana("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Emparejad con el otro móvil")
        pantalla.onNodeWithText("Emparejad con el otro móvil").performScrollTo().performClick()
        esperar("Emparejar")
        // Tocar la pestaña Ajustes estando ya en ella también vuelve al menú.
        pestana("Ajustes")
        esperar("Vosotros")

        pestana("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Activad los avisos")
        pantalla.onNodeWithText("Activad los avisos").performScrollTo().performClick()
        esperar("Activar avisos")

        pestana("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Añadid vuestros ETF")
        pantalla.onNodeWithText("Añadid vuestros ETF").performScrollTo().performClick()
        esperar("Planes semanales")
    }

    @Test
    fun desdeLosPrimerosPasosDeAjustesSeLlegaALoMismo() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        pestana("Ajustes")
        esperar("Vosotros")

        // Su fila llega cuando terminan de calcularse los pasos, fuera del hilo de la pantalla: se espera a que esté.
        pantalla.waitUntil(10_000) { pantalla.onAllNodes(hasText("Primeros pasos") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        pantalla.onNode(hasText("Primeros pasos") and hasClickAction()).performScrollTo().performClick()
        esperar("Activad los avisos")
        pantalla.onNodeWithText("Añadid vuestros ETF").performScrollTo().performClick()
        esperar("Planes semanales")

        // Ajustes sigue donde estaba: en sus primeros pasos, desde los que se va a otra de sus pantallas.
        pestana("Ajustes")
        pantalla.onNodeWithText("Emparejad con el otro móvil").performScrollTo().performClick()
        esperar("Emparejar")
    }

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and ES_PESTANA).performClick()
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object {
        const val OCULTO = "••••"
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
