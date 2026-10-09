package es.carteraconjunta.app.pareja

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.pareja.DatosDePareja.CASA
import es.carteraconjunta.app.pareja.DatosDePareja.DE_ANA
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La tarjeta «Cuenta conjunta» de Inicio y su pantalla: lo que entra, lo que sale y lo que queda de vuestro dinero
 * común, sin comparar a nadie. La tarjeta sale solo donde toca, lleva a la pantalla y de ella se vuelve; en la pantalla
 * se cambia de periodo, se ve de dónde viene el dinero y en qué se va, se dice de quién es una aportación y se ajusta
 * cómo se reconocen. Datos inventados: este mes entran 850 € de Ana, 800 € de Luis, 300 € que no se sabe de quién son y
 * 2 € de intereses, y salen 12,50 € en el supermercado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3200dp")
class PantallaConjuntaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()
    private val mesLargo = Formato.mesLargo(YearMonth.from(hoy))

    @Before
    fun datos() {
        DatosDePareja.nombres(app)
        DatosDePareja.mesEnCurso(app, hoy)
    }

    // ---- La tarjeta de Inicio ----

    @Test
    fun laTarjetaSaleEnTotalYEnConjuntaConLoQueEntraSaleYQuedaYNoEnLasVistasDeUnaPersona() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        // Las tres cifras del mes, cada una con su nombre para quien no ve la pantalla.
        unaConDescripcion("Entra: 1.952,00 €")
        unaConDescripcion("Sale: 12,50 €")
        unaConDescripcion("Queda: +1.939,50 €")
        esperar("Ha salido el 0,6 % de lo que ha entrado.")
        esperar("En ${hoy.year} han quedado 1.939,50 € de lo que ha entrado.")
        esperar("1 entrada de este año sin identificar (300,00 €)")
        nadaDeDeudas()

        pantalla.onNodeWithText("Conjunta").performClick()
        esperar("Patrimonio · Conjunta")
        assertEquals(1, pantalla.onAllNodesWithText("Cuenta conjunta").fetchSemanticsNodes().size)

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
    fun conSoloGastosLaTarjetaDiceQueAunNoHaEntradoNada() {
        sql("DELETE FROM movements WHERE amount_cents > 0")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Este mes aún no ha entrado nada.")
        unaConDescripcion("Queda: -12,50 €")
        esperar("En ${hoy.year} han salido 12,50 € más de lo que ha entrado.")
    }

    @Test
    fun sinNadaQueEntreNiSalgaLaTarjetaLoDice() {
        sql("DELETE FROM movements")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Este mes aún no ha entrado ni salido nada.")
        assertEquals(0, pantalla.onAllNodesWithText("En ${hoy.year}", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun conLosImportesOcultosLaTarjetaNoLlevaCifrasPeroSiLoQueHaSalido() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) { TarjetaConjunta(app, Vista.TOTAL, alAbrir = {}) }
            }
        }
        esperar("Cuenta conjunta")
        unaConDescripcion("Entra: $IMPORTE_OCULTO")
        unaConDescripcion("Queda: $IMPORTE_OCULTO")
        esperar("En ${hoy.year} han quedado $IMPORTE_OCULTO de lo que ha entrado.")
        // La parte que ha salido es un tanto por ciento: no delata ninguna cifra.
        esperar("Ha salido el 0,6 % de lo que ha entrado.")
        listOf("1.952,00", "12,50", "1.939,50", "300,00").forEach { cifra ->
            assertEquals(cifra, 0, pantalla.onAllNodesWithText(cifra, substring = true).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun laTarjetaAbreLaPantallaYDeEllaSeVuelveAInicio() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        pantalla.onNodeWithText("Cuenta conjunta").performScrollTo().performClick()
        esperar("De dónde viene")
        esperar("Cómo se reconocen")
        pantalla.onNodeWithText("Inicio").performClick()
        esperar("Personalizar Inicio")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
    }

    // ---- La pantalla ----

    @Test
    fun elMesDiceLoQueQuedaLoQueEntraYSaleDeDondeVieneYEnQueSeVa() {
        abrir()
        esperar("Queda en $mesLargo")
        esperar("+1.939,50 €")
        esperar("1.952,00 €")
        esperar("12,50 €")
        // De dónde viene: lo de cada uno, lo que no se sabe de quién es y los intereses; sin tantos por ciento.
        esperar("De dónde viene")
        esperar("850,00 €")
        esperar("800,00 €")
        esperar("300,00 €")
        esperar("Otras entradas")
        esperar("2,00 €")
        // En qué se va: el supermercado, que es todo lo gastado.
        esperar("En qué se va")
        esperar("Supermercado")
        esperar("100,0 %")
        esperar("3 aportaciones")
        esperar("Traspaso de Ana", subcadena = true)
        esperar("Luis, por el texto", subcadena = true)
        nadaDeDeudas()
    }

    @Test
    fun elGraficoDiceLoQueEntraYLoQueSaleCadaMes() {
        abrir()
        esperar("Mes a mes")
        // En «Este mes» el mes en curso sale elegido, con sus cifras debajo.
        val mayuscula = mesLargo.replaceFirstChar { it.uppercaseChar() }
        esperar("$mayuscula: entra 1.952,00 €, sale 12,50 €, queda +1.939,50 €")
    }

    @Test
    fun loQueSaleHaciaOtrasCuentasSeDiceApartePorqueNoEsUnGasto() {
        DatosDePareja.movimiento(app, CASA, "vuelta-sale", hoy, -10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        DatosDePareja.movimiento(app, DE_ANA, "vuelta-entra", hoy, 10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        abrir()
        esperar("Aparte, 100,00 € han pasado a otras cuentas: traspasos e inversión, que no son gastos.")
        // No es un gasto: lo que queda es lo mismo.
        esperar("+1.939,50 €")
    }

    @Test
    fun unaAportacionSinIdentificarSeAsignaConSuBoton() {
        abrir()
        esperar("TRANSFERENCIA RECIBIDA")
        esperar("Sin nombre en el texto", subcadena = true)
        pantalla.onNodeWithText("Es de Luis").performClick()

        // Pasa a ser de Luis y deja de estar pendiente; lo que entra es lo mismo.
        esperar("Luis, a mano", subcadena = true)
        esperar("1.100,00 €")
        esperar("1.952,00 €")
        esperar("Es de Luis", falta = true)
        assertEquals(0, pantalla.onAllNodesWithText("Sin identificar").fetchSemanticsNodes().size)
        assertEquals(AsignacionManual.P2, app.pareja.acuerdos.ajustes.value.asignaciones[ClaveMovimiento(CASA, "nadie")])
    }

    @Test
    fun unaYaAsignadaSeCambiaSeApartaYVuelveAAutomatico() {
        abrir()
        esperar("TRANSFERENCIA DE LUIS GASTOS DE CASA")
        pantalla.onNodeWithText("TRANSFERENCIA DE LUIS GASTOS DE CASA").performClick()
        esperar("¿De quién es?")
        pantalla.onNodeWithText("No es una aportación").performClick()

        // Ya no es una aportación: entra igual, como una de las otras entradas, marcada a mano.
        esperar("2 aportaciones")
        esperar("802,00 €")
        pantalla.onNodeWithText("Mostrar").performScrollTo().performClick()
        esperar("Marcada a mano", subcadena = true)
        esperar("LIQUIDACION INTERESES")

        pantalla.onNodeWithText("TRANSFERENCIA DE LUIS GASTOS DE CASA").performScrollTo().performClick()
        esperar("Volver a automático")
        pantalla.onNodeWithText("Volver a automático").performClick()
        esperar("Luis, por el texto", subcadena = true)
        esperar("3 aportaciones")
        assertEquals(emptyMap<ClaveMovimiento, AsignacionManual>(), app.pareja.acuerdos.ajustes.value.asignaciones)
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
        assertEquals(emptyMap<ClaveMovimiento, AsignacionManual>(), app.pareja.acuerdos.ajustes.value.asignaciones)
        esperar("Luis, por el texto", subcadena = true)
    }

    @Test
    fun elPeriodoCambiaLasCifras() {
        // El mes pasado solo entró lo de Ana; hace catorce meses no cuenta en ningún periodo.
        DatosDePareja.traspasoDeAna(app, "pasado", hoy.withDayOfMonth(1).minusMonths(1), 40_000)
        DatosDePareja.traspasoDeAna(app, "viejo", hoy.withDayOfMonth(1).minusMonths(14), 70_000)
        abrir()
        esperar("+1.939,50 €")
        pantalla.onNodeWithText("12 meses").performClick()
        esperar("Queda en los últimos 12 meses")
        esperar("+2.339,50 €")
        esperar("2.352,00 €")
        esperar("1.250,00 €")
        esperar("4 aportaciones")
        pantalla.onNodeWithText("Este año").performClick()
        esperar("Queda en ${hoy.year}")
        pantalla.onNodeWithText("Este mes").performClick()
        esperar("+1.939,50 €")
    }

    @Test
    fun lasPalabrasPropiasSeVenYSeQuitan() {
        app.pareja.acuerdos.anadirPalabra(Persona.P2, "Transferencia recibida")
        abrir()
        // Con la palabra, la transferencia que no decía de quién era es de Luis.
        esperar("transferencia recibida")
        esperar("1.100,00 €")
        assertEquals(0, pantalla.onAllNodesWithText("Sin identificar").fetchSemanticsNodes().size)

        pantalla.onNodeWithText("transferencia recibida").performScrollTo().performClick()
        esperar("¿Quitar «transferencia recibida» de las palabras de Luis?")
        pantalla.onNodeWithText("Quitar").performClick()
        esperar("Sin identificar")
        esperar("800,00 €")
        assertEquals(emptyList<String>(), app.pareja.acuerdos.ajustes.value.palabrasDe(Persona.P2))
        assertEquals(1, pantalla.onAllNodesWithContentDescription("Nueva palabra de Luis").fetchSemanticsNodes().size)
    }

    @Test
    fun sinCuentaConjuntaLaPantallaDiceQueHaceFalta() {
        sql("UPDATE accounts SET owner = 'p2' WHERE id = 'casa'")
        abrir()
        esperar("Aún no hay cuenta conjunta")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Cómo se reconocen").fetchSemanticsNodes().size)
    }

    @Test
    fun sinNadaQueEntreNiSalgaLaPantallaLoDiceYDejaAjustarComoSeReconocen() {
        sql("DELETE FROM movements")
        abrir()
        esperar("Aún no ha entrado ni salido nada")
        esperar("Cómo se reconocen")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
    }

    @Test
    fun sinAportacionesSeVeLoQueSaleYLasOtrasEntradas() {
        sql("DELETE FROM movements WHERE amount_cents > 0 AND category != 'intereses'")
        abrir()
        esperar("En qué se va")
        esperar("No hay aportaciones en este periodo.")
        // Lo que ha entrado y no es de nadie sigue a mano, por si era una aportación.
        esperar("Otras entradas")
        esperar("Mostrar")
        esperar("-10,50 €")
    }

    @Test
    fun seVuelveConElBotonDeArriba() {
        var vueltas = 0
        pantalla.setContent { TemaConjunta { PantallaConjunta(app, alVolver = { vueltas++ }) } }
        esperar("De dónde viene")
        pantalla.onNodeWithText("Inicio").performClick()
        assertEquals(1, vueltas)
    }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaConjunta(app, alVolver = {}) } }
    }

    private fun sql(sentencia: String) = app.db.openHelper.writableDatabase.execSQL(sentencia)

    /** Lo que el dueño no quiere ver: nada de quién pone más, de ir a la par ni de un reparto acordado. */
    private fun nadaDeDeudas() {
        listOf("Equilibrio", "equilibrio", "a la par", "acordad", "ha puesto", "le faltan", "Reparto acordado").forEach { texto ->
            assertEquals(texto, 0, pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().size)
        }
    }

    private fun unaConDescripcion(descripcion: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodes(hasContentDescription(descripcion)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(descripcion, 1, pantalla.onAllNodes(hasContentDescription(descripcion)).fetchSemanticsNodes().size)
    }

    /** Espera a que haya en pantalla un texto (o, con [falta], a que deje de haberlo): los cálculos van fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false, falta: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() != falta
        }
    }
}
