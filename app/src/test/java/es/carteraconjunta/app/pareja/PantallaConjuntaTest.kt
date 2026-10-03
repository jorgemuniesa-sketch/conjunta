package es.carteraconjunta.app.pareja

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.pareja.DatosDePareja.CASA
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.Reparto
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La tarjeta «Cuenta conjunta» de Inicio y su pantalla: sale solo donde toca, lleva a la pantalla y de ella se vuelve; en
 * la pantalla se dice de quién es una aportación, se cambia de periodo y se ajusta cómo se reconocen. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3200dp")
class PantallaConjuntaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        DatosDePareja.nombres(app)
        DatosDePareja.mesEnCurso(app, hoy)
    }

    // ---- La tarjeta de Inicio ----

    @Test
    fun laTarjetaSaleEnTotalYEnConjuntaConLoDeCadaUnoYNoEnLasVistasDeUnaPersona() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        // Lo de cada uno va con su nombre, y el equilibrio del año en una frase.
        assertEquals(1, pantalla.onAllNodes(hasContentDescription("Ana: 850,00 €")).fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodes(hasContentDescription("Luis: 800,00 €")).fetchSemanticsNodes().size)
        esperar("Este año Ana ha puesto 50,00 € más.")
        esperar("1 aportación de este año sin identificar (300,00 €)")

        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Patrimonio · Conjunta")
        assertEquals(1, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)

        // El selector de vista sigue teniendo un solo «Ana» y un solo «Luis» que tocar: la tarjeta no los repite sueltos.
        pantalla.onNodeWithText("Ana").performClick()
        esperar("Patrimonio · Ana")
        assertEquals(0, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)
        pantalla.onNodeWithText("Luis").performClick()
        esperar("Patrimonio · Luis")
        assertEquals(0, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)
    }

    @Test
    fun sinCuentaConjuntaLaTarjetaNoSale() {
        sql("UPDATE accounts SET owner = 'p2' WHERE id = 'casa'")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Personalizar Inicio")
        esperar("Este mes")
        // Ya se sabe que no hay cuenta conjunta: la tarjeta no ha salido ni va a salir.
        pantalla.waitUntil(timeoutMillis = 10_000) { app.pareja.resumen.value != null }
        pantalla.waitForIdle()
        assertEquals(false, app.pareja.resumen.value?.hayConjunta)
        assertEquals(0, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)
    }

    @Test
    fun conCuentaConjuntaYSinAportacionesLaTarjetaLoDice() {
        sql("DELETE FROM movements WHERE amount_cents > 0")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Este mes aún no ha entrado ninguna aportación.")
        esperar("Este año aún no hay aportaciones.")
    }

    @Test
    fun conLosImportesOcultosLaTarjetaNoLlevaCifras() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) { TarjetaConjunta(app, Vista.TOTAL, alAbrir = {}) }
            }
        }
        esperar("Cuenta conjunta")
        esperar("Este año Ana ha puesto $IMPORTE_OCULTO más.")
        assertEquals(1, pantalla.onAllNodes(hasContentDescription("Ana: $IMPORTE_OCULTO")).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("850,00 €", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun laTarjetaAbreLaPantallaYDeEllaSeVuelveAInicio() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        pantalla.onNodeWithText("Cuenta conjunta").performScrollTo().performClick()
        esperar("Equilibrio")
        esperar("Cómo se reconocen")
        pantalla.onNodeWithText("Inicio").performClick()
        esperar("Personalizar Inicio")
        assertEquals(0, pantalla.onAllNodesWithText("Equilibrio").fetchSemanticsNodes().size)
    }

    // ---- La pantalla ----

    @Test
    fun elResumenDelMesLlevaLoDeCadaUnoLosGastosYElEquilibrio() {
        abrir()
        esperar("1.950,00 €")
        esperar("Gastos de la conjunta")
        esperar("12,50 €")
        esperar("+1.937,50 €")
        esperar("Reparto acordado: Ana 50 % · Luis 50 %")
        esperar("Ana ha puesto 50,00 € más")
        esperar("A Luis le faltan 50,00 € para ir a la par.", subcadena = true)
        esperar("Hay 300,00 € sin identificar que no cuentan aquí.")
        esperar("3 aportaciones")
        esperar("Traspaso de Ana", subcadena = true)
        esperar("Luis, por el texto", subcadena = true)
    }

    @Test
    fun unaAportacionSinIdentificarSeAsignaConSuBoton() {
        abrir()
        esperar("TRANSFERENCIA RECIBIDA")
        esperar("Sin nombre en el texto", subcadena = true)
        pantalla.onNodeWithText("Es de Luis").performClick()

        // Pasa a ser de Luis, deja de estar pendiente y cuenta en el equilibrio.
        esperar("Luis, a mano", subcadena = true)
        esperar("Luis ha puesto 250,00 € más")
        assertEquals(0, pantalla.onAllNodesWithText("Es de Luis").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Hay 300,00 € sin identificar que no cuentan aquí.").fetchSemanticsNodes().size)
        assertEquals(AsignacionManual.P2, app.pareja.preferencias.ajustes.value.asignaciones[ClaveMovimiento(CASA, "nadie")])
    }

    @Test
    fun unaYaAsignadaSeCambiaSeApartaYVuelveAAutomatico() {
        abrir()
        esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA")
        pantalla.onNodeWithText("TRANSFERENCIA DE LUIS GASTOS DE CASA").performClick()
        esperar("¿De quién es?")
        pantalla.onNodeWithText("No es una aportación").performClick()

        // Ya no es una aportación: está con las entradas que no cuentan, marcada a mano.
        esperar("2 aportaciones")
        pantalla.onNodeWithText("Mostrar").performClick()
        esperar("Marcada a mano", subcadena = true)
        esperar("LIQUIDACION INTERESES")

        pantalla.onNodeWithText("TRANSFERENCIA DE LUIS GASTOS DE CASA").performClick()
        esperar("Volver a automático")
        pantalla.onNodeWithText("Volver a automático").performClick()
        esperar("Luis, por el texto", subcadena = true)
        esperar("3 aportaciones")
        assertEquals(emptyMap<ClaveMovimiento, AsignacionManual>(), app.pareja.preferencias.ajustes.value.asignaciones)
    }

    @Test
    fun elegirLoQueYaDeciaLaReglaNoLoConvierteEnAsignacionAMano() {
        abrir()
        esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA")
        pantalla.onNodeWithText("TRANSFERENCIA DE LUIS GASTOS DE CASA").performClick()
        esperar("¿De quién es?")
        // «Es de Luis» está también en el botón de la aportación pendiente: se toca la opción del diálogo.
        pantalla.onNode(hasText("Es de Luis") and isSelectable()).performClick()
        esperar("¿De quién es?", falta = true)
        assertEquals(emptyMap<ClaveMovimiento, AsignacionManual>(), app.pareja.preferencias.ajustes.value.asignaciones)
        esperar("Luis, por el texto", subcadena = true)
    }

    @Test
    fun elPeriodoCambiaLasCifras() {
        // El mes pasado solo puso Ana; hace catorce meses no cuenta en ningún periodo.
        DatosDePareja.traspasoDeAna(app, "pasado", hoy.withDayOfMonth(1).minusMonths(1), 40_000)
        DatosDePareja.traspasoDeAna(app, "viejo", hoy.withDayOfMonth(1).minusMonths(14), 70_000)
        abrir()
        esperar("1.950,00 €")
        pantalla.onNodeWithText("12 meses").performClick()
        esperar("Aportado en los últimos 12 meses")
        esperar("2.350,00 €")
        esperar("Ana ha puesto 450,00 € más")
        esperar("4 aportaciones")
        pantalla.onNodeWithText("Este año").performClick()
        esperar("Aportado en ${hoy.year}")
        pantalla.onNodeWithText("Este mes").performClick()
        esperar("1.950,00 €")
    }

    @Test
    fun elRepartoSeAjustaDeDiezEnDiezYCambiaElEquilibrio() {
        abrir()
        esperar("Ana ha puesto 50,00 € más")
        pantalla.onNodeWithContentDescription("Más para Ana").performScrollTo().performClick()
        esperar("Reparto acordado: Ana 60 % · Luis 40 %")
        // Con 850 € de Ana a Luis le tocaban 566,67 €.
        esperar("Luis ha puesto 233,33 € más de lo acordado")
        assertEquals(Reparto(60), app.pareja.preferencias.ajustes.value.reparto)
        pantalla.onNodeWithContentDescription("Menos para Ana").performClick()
        pantalla.onNodeWithContentDescription("Más para Luis").performClick()
        esperar("Reparto acordado: Ana 40 % · Luis 60 %")
        assertEquals(Reparto(40), app.pareja.preferencias.ajustes.value.reparto)
    }

    @Test
    fun lasPalabrasPropiasSeVenYSeQuitan() {
        app.pareja.preferencias.anadirPalabra(Persona.P2, "Transferencia recibida")
        abrir()
        // Con la palabra, la transferencia que no decía de quién era es de Luis.
        esperar("transferencia recibida")
        esperar("Luis ha puesto 250,00 € más")
        assertEquals(0, pantalla.onAllNodesWithText("Sin identificar").fetchSemanticsNodes().size)

        pantalla.onNodeWithText("transferencia recibida").performScrollTo().performClick()
        esperar("¿Quitar «transferencia recibida» de las palabras de Luis?")
        pantalla.onNodeWithText("Quitar").performClick()
        esperar("Ana ha puesto 50,00 € más")
        esperar("Sin identificar")
        assertEquals(emptyList<String>(), app.pareja.preferencias.ajustes.value.palabrasDe(Persona.P2))
        assertEquals(1, pantalla.onAllNodesWithContentDescription("Nueva palabra de Luis").fetchSemanticsNodes().size)
    }

    @Test
    fun sinCuentaConjuntaLaPantallaDiceQueHaceFalta() {
        sql("UPDATE accounts SET owner = 'p2' WHERE id = 'casa'")
        abrir()
        esperar("Aún no hay cuenta conjunta")
        assertEquals(0, pantalla.onAllNodesWithText("Equilibrio").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Cómo se reconocen").fetchSemanticsNodes().size)
    }

    @Test
    fun sinAportacionesLaPantallaLoDiceYDejaAjustarComoSeReconocen() {
        sql("DELETE FROM movements WHERE amount_cents > 0 AND category != 'intereses'")
        abrir()
        esperar("Aún no hay aportaciones")
        esperar("Cómo se reconocen")
        // Lo que ha entrado y no cuenta sigue a mano, por si era una aportación.
        esperar("Entradas que no cuentan")
        assertEquals(0, pantalla.onAllNodesWithText("Equilibrio").fetchSemanticsNodes().size)
    }

    @Test
    fun seVuelveConElBotonDeArriba() {
        var vueltas = 0
        pantalla.setContent { TemaConjunta { PantallaConjunta(app, alVolver = { vueltas++ }) } }
        esperar("Equilibrio")
        pantalla.onNodeWithText("Inicio").performClick()
        assertEquals(1, vueltas)
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaConjunta(app, alVolver = {}) } }
    }

    private fun sql(sentencia: String) = app.db.openHelper.writableDatabase.execSQL(sentencia)

    /** Espera a que haya en pantalla un texto (o, con [falta], a que deje de haberlo): los cálculos van fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false, falta: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() != falta
        }
    }
}
