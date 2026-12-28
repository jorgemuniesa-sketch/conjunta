package es.carteraconjunta.app.ui

import android.content.ComponentName
import android.content.Intent
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.LocalView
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
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.avisos.AperturaDesdeAviso
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        esperar("Dinero en las cuentas")
        assertEquals(0, pantalla.onAllNodesWithText(OCULTO).fetchSemanticsNodes().size)

        pantalla.onNode(hasContentDescription("Ocultar importes")).performClick()
        esperarOculto()
        // Se recuerda en este móvil: otra lectura de las preferencias, como al volver a abrir la app, lo ve.
        assertTrue(Preferencias(app).importesOcultos.value)

        // En las demás pestañas no hay ojo: ocultar los importes es cosa de Inicio.
        pestana("Movimientos")
        pantalla.waitForIdle()
        assertEquals(0, pantalla.onAllNodesWithContentDescription("Mostrar importes").fetchSemanticsNodes().size)

        // Al volver sigue como se dejó, y el mismo botón los enseña otra vez.
        pestana("Inicio")
        esperarOculto()
        pantalla.onNode(hasContentDescription("Mostrar importes")).performClick()
        pantalla.esperarTexto(OCULTO, subcadena = true, falta = true)
        assertFalse(Preferencias(app).importesOcultos.value)
    }

    @Test
    fun enUnaPantallaInteriorDeInicioLosImportesSeVenYNoHayOjo() {
        app.preferencias.ocultarImportes(true)
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperarOculto()

        pantalla.onNodeWithText("Cuentas y bancos").performScrollTo().performClick()
        esperar("Conectar banco")
        // Quien entra a las cuentas va a ver sus saldos.
        esperar("1.500,00\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithContentDescription("Mostrar importes").fetchSemanticsNodes().size)

        pantalla.onNode(hasText("Inicio") and hasClickAction() and !ES_PESTANA).performClick()
        esperarOculto()
        pantalla.onNode(hasContentDescription("Mostrar importes")).assertExists()
    }

    @Test
    fun losPrimerosPasosDeInicioLlevanALaPantallaDeAjustesOALaPestanaDondeSeHacen() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Primeros pasos")

        // La clave se importa en Ajustes, en «Claves»: se llega a esa pantalla, no al menú.
        pantalla.onNodeWithText("Importad vuestra clave de Enable Banking").performScrollTo().performClick()
        esperar("Clave de Ana")
        pantalla.esperarTexto("Importar la clave")
        // Se ha entrado directamente: la vuelta de arriba dice «Inicio» y deja en Inicio, no en un menú que no se ha abierto.
        volverA("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Emparejad con el otro móvil")
        pantalla.onNodeWithText("Emparejad con el otro móvil").performScrollTo().performClick()
        esperar("Emparejar")

        pestana("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Activad los avisos")
        pantalla.onNodeWithText("Activad los avisos").performScrollTo().performClick()
        esperar("Mostrar el detalle")

        pestana("Inicio")
        // Al volver a Inicio, sus tarjetas tardan un instante en estar: se espera al paso antes de tocarlo.
        esperar("Añadid vuestros ETF")
        pantalla.onNodeWithText("Añadid vuestros ETF").performScrollTo().performClick()
        esperar("Planes semanales")
    }

    @Test
    fun desdeAjustesSeLlegaALosPrimerosPasosYDeEllosADondeSeHacen() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        abrirAjustes()

        // Su fila llega cuando terminan de calcularse los pasos, fuera del hilo de la pantalla: se espera a que esté.
        pantalla.esperarTexto("Primeros pasos", subcadena = true)
        pantalla.onNode(hasText("Primeros pasos", substring = true) and hasClickAction()).performScrollTo().performClick()
        esperar("Activad los avisos")
        // De un paso se vuelve a los pasos, y de ellos, al menú.
        pantalla.onNodeWithText("Importad vuestra clave de Enable Banking").performScrollTo().performClick()
        esperar("Clave de Ana")
        volverA("Primeros pasos")
        esperar("Activad los avisos")
        volverA("Ajustes")
        esperar("Vosotros")
        pantalla.esperarTexto("Primeros pasos", subcadena = true)
        pantalla.onNode(hasText("Primeros pasos", substring = true) and hasClickAction()).performScrollTo().performClick()
        esperar("Añadid vuestros ETF")
        pantalla.onNodeWithText("Añadid vuestros ETF").performScrollTo().performClick()
        esperar("Planes semanales")
    }

    /** Tocar un aviso que se arregla en Ajustes abre esa pantalla, y al volver se está donde se estaba. */
    @Test
    fun unAvisoTocadoAbreSuPantallaDeAjustes() {
        AperturaDesdeAviso.recoger(Intent().putExtra(AperturaDesdeAviso.EXTRA_AJUSTE, SeccionAjustes.SINCRONIZAR.name))
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Emparejar")
        assertNull(AperturaDesdeAviso.ajuste.value)
        volverA("Inicio")
        esperar("Dinero en las cuentas")
    }

    /** Con el teclado abierto, lo que se escribe y su botón caben en lo que queda de pantalla. */
    @Test
    fun conElTecladoAbiertoElBotonDelFormularioSigueAMano() {
        lateinit var vista: View
        pantalla.setContent {
            vista = LocalView.current
            TemaConjunta { PantallaPrincipal(app) }
        }
        abrirAjustes()
        pantalla.onNode(hasText("Claves") and hasClickAction()).performScrollTo().performClick()
        pantalla.esperarTexto("Guardar")
        val teclado = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ALTO_TECLADO)).build()
        pantalla.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(vista, teclado) }
        pantalla.waitForIdle()
        val boton = pantalla.onNodeWithText("Guardar").performScrollTo().fetchSemanticsNode()
        assertTrue("${boton.boundsInRoot}", boton.boundsInRoot.bottom <= vista.height - ALTO_TECLADO)
        // Android solo dice a la app lo que ocupa el teclado si la actividad lo pide.
        val actividad = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, actividad.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
    }

    /** La flecha de arriba, que dice a dónde vuelve. */
    private fun volverA(nombre: String) = pantalla.onNode(hasText(nombre) and hasClickAction() and !ES_PESTANA).performClick()

    /** Ajustes se abre con el botón de la cabecera de Inicio. */
    private fun abrirAjustes() {
        esperar("Dinero en las cuentas")
        pantalla.onNode(hasText("Ajustes") and hasClickAction() and !ES_PESTANA).performClick()
        esperar("Vosotros")
    }

    private fun esperarOculto() = pantalla.esperarTexto(OCULTO, subcadena = true)

    private fun pestana(nombre: String) {
        pantalla.onNode(hasText(nombre) and ES_PESTANA).performClick()
    }

    /** Espera a que haya en pantalla un texto: los datos llegan de Room y los cálculos se hacen fuera del hilo principal. */
    private fun esperar(texto: String) = pantalla.esperarTexto(texto)

    private companion object {
        const val OCULTO = "••••"

        /** Lo que ocupa el teclado en la prueba, de los 2400 de alto: casi todo, para que sin apartarse no quepa el botón. */
        const val ALTO_TECLADO = 2000
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
