package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.movimientos.NombreVisible
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.core.Dinero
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
 * La tarjeta «Cuenta conjunta» de Inicio y su pantalla, en bruto: lo que entra, lo que sale y lo que queda en la cuenta
 * común, con todos sus movimientos y sin decir de quién es el dinero. La tarjeta sale solo donde toca, lleva a la
 * pantalla y de ella se vuelve; en la pantalla se cambia de periodo, se ve por categoría lo que entra y lo que sale y se
 * abre cada movimiento. Datos inventados: este mes entran un traspaso de 850 € desde la cuenta de Ana, 800 € y 300 € por
 * transferencia y 2 € de intereses, y salen 12,50 € en el supermercado.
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
        unaConDescripcion("Entra: 1.952,00\u00A0€")
        unaConDescripcion("Sale: 12,50\u00A0€")
        unaConDescripcion("Diferencia: +1.939,50\u00A0€")
        esperar("Ha salido el 0,6\u00A0% de lo que ha entrado.")
        // De lo que entra, lo que llega de vuestras cuentas (el traspaso de Ana) y lo de fuera: por eso no es lo de «Este mes».
        esperar(
            "De lo que entra, 850,00\u00A0€ son traspasos de vuestras cuentas y 1.102,00\u00A0€ llega de fuera: " +
                "los traspasos no cuentan como ingresos.",
        )
        esperar("Diferencia en ${hoy.year}")
        esperar("+1.939,50\u00A0€")
        // El saldo de hoy ya lo dice la tarjeta de las cuentas, a la vista de fábrica: aquí no se repite.
        assertEquals(0, pantalla.onAllNodesWithText("Saldo hoy").fetchSemanticsNodes().size)
        // «Queda» parecía lo que hay en la cuenta, justo encima de «Saldo hoy».
        assertEquals(0, pantalla.onAllNodesWithText("Queda en ${hoy.year}").fetchSemanticsNodes().size)
        nadaDeReparto()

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
    fun conLaTarjetaDeLasCuentasOcultaElSaldoDeHoySaleEnLaDeLaConjunta() {
        app.preferencias.disposicionInicio = "patrimonio,este_mes,destacados,proximos,-cuentas,conjunta"
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Saldo hoy")
    }

    @Test
    fun enLaVistaConjuntaLaTarjetaVaEnLugarDeEsteMesConSuPresupuesto() {
        val mes = YearMonth.from(hoy)
        runBlocking { app.presupuestos.guardar(Vista.CONJUNTA, null, Dinero(100_000), mes) }
        app.preferencias.elegirVista(Vista.CONJUNTA)
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Patrimonio · Conjunta")
        esperar("Cuenta conjunta")
        esperar("Gasto total del mes")
        assertEquals(0, pantalla.onAllNodesWithText("Este mes").fetchSemanticsNodes().size)
        // Con la tarjeta de la conjunta oculta, el mes lo cuenta «Este mes», con su presupuesto.
        pantalla.runOnIdle { app.preferencias.disposicionInicio = "patrimonio,este_mes,destacados,proximos,cuentas,-conjunta" }
        esperar("Este mes")
        esperar("Gasto total del mes")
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
    fun conSoloSalidasLaTarjetaDiceQueAunNoHaEntradoNada() {
        sql("DELETE FROM movements WHERE amount_cents > 0")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Este mes aún no ha entrado nada.")
        unaConDescripcion("Diferencia: -12,50\u00A0€")
        // En el año, lo que ha quedado: con su signo, al pie de la tarjeta.
        esperar("Diferencia en ${hoy.year}")
        esperar("-12,50\u00A0€")
    }

    @Test
    fun sinNadaQueEntreNiSalgaLaTarjetaLoDice() {
        sql("DELETE FROM movements")
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        esperar("Este mes aún no ha entrado ni salido nada.")
        assertEquals(0, pantalla.onAllNodesWithText("Diferencia en ${hoy.year}").fetchSemanticsNodes().size)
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
        unaConDescripcion("Diferencia: $IMPORTE_OCULTO")
        esperar("Diferencia en ${hoy.year}")
        // La parte que ha salido es un tanto por ciento: no delata ninguna cifra.
        esperar("Ha salido el 0,6\u00A0% de lo que ha entrado.")
        listOf("1.952,00", "12,50", "1.939,50", "1.500,00").forEach { cifra ->
            assertEquals(cifra, 0, pantalla.onAllNodesWithText(cifra, substring = true).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun laTarjetaAbreLaPantallaYDeEllaSeVuelveAInicio() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        esperar("Cuenta conjunta")
        pantalla.onNodeWithText("Cuenta conjunta").performScrollTo().performClick()
        esperar("De dónde viene")
        pantalla.onNodeWithText("Inicio").performClick()
        esperar("Personalizar Inicio")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
    }

    // ---- La pantalla ----

    @Test
    fun elMesDiceLoQueQuedaEntraYSaleConElSaldoYPorCategoria() {
        abrir()
        esperar("Diferencia en $mesLargo")
        esperar("+1.939,50\u00A0€")
        esperar("1.952,00\u00A0€")
        esperar("Saldo hoy")
        esperar("1.500,00\u00A0€")
        // De dónde viene: por categoría, sin personas.
        esperar("De dónde viene")
        esperar("Otros ingresos")
        esperar("1.100,00\u00A0€")
        esperar("Traspaso")
        esperar("850,00\u00A0€")
        esperar("Intereses y dividendos")
        esperar("2,00\u00A0€")
        // En qué se va: el supermercado, que es todo lo que ha salido.
        esperar("En qué se va")
        esperar("Supermercado")
        esperar("100,0\u00A0%")
        nadaDeReparto()
    }

    @Test
    fun estanTodosLosMovimientosDelPeriodoYSeAbreSuDetalle() {
        abrir()
        esperar("5 movimientos en el periodo")
        listOf("TRASPASO A CUENTA DE CASA", "TRANSFERENCIA DE LUIS GASTOS DE CASA", "TRANSFERENCIA RECIBIDA", "LIQUIDACION INTERESES", "SUPER INVENTADO")
            .forEach { esperar(NombreVisible.de(it)) }
        // El traspaso va sin color y sin signo de gasto: entra en la conjunta tal cual.
        esperar("+850,00\u00A0€")
        esperar("-12,50\u00A0€")
        pantalla.onNodeWithText(NombreVisible.de("SUPER INVENTADO")).performScrollTo().performClick()
        // La hoja de detalle de Movimientos, con lo que dice el banco del movimiento.
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(NombreVisible.de("SUPER INVENTADO")).fetchSemanticsNodes().size > 1
        }
    }

    @Test
    fun elGraficoDiceLoQueEntraYLoQueSaleCadaMes() {
        abrir()
        esperar("Mes a mes")
        // En «Este mes» el mes en curso sale elegido, con sus cifras debajo.
        val mayuscula = mesLargo.replaceFirstChar { it.uppercaseChar() }
        esperar("$mayuscula: entra 1.952,00\u00A0€, sale 12,50\u00A0€, diferencia +1.939,50\u00A0€")
    }

    @Test
    fun loQueSaleHaciaOtraCuentaTambienSaleYLoDiceSuCategoria() {
        DatosDePareja.movimiento(app, CASA, "vuelta-sale", hoy, -10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        DatosDePareja.movimiento(app, DE_ANA, "vuelta-entra", hoy, 10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        abrir()
        // En bruto: sale de la conjunta, así que resta de lo que queda, y en qué se va dice que es un traspaso.
        esperar("+1.839,50\u00A0€")
        esperar("112,50\u00A0€")
        esperar(NombreVisible.de("TRASPASO A ANA"))
        esperar("6 movimientos en el periodo")
    }

    /**
     * En qué se va cuenta en bruto lo que sale, también los traspasos y lo que va a la cartera; debajo de esas dos filas,
     * una línea dice que no es gasto (decidido por el dueño el 25 de octubre de 2026). Lo que entra por traspaso no la
     * lleva: de dónde viene no habla de gastos.
     */
    @Test
    fun enQueSeVaDiceQueElTraspasoYLaInversionNoSonGasto() {
        DatosDePareja.movimiento(app, CASA, "vuelta-sale", hoy, -10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        DatosDePareja.movimiento(app, DE_ANA, "vuelta-entra", hoy, 10_000, "TRASPASO A ANA", "traspaso", par = "par-vuelta")
        DatosDePareja.movimiento(app, CASA, "fondo", hoy, -5_000, "COMPRA FONDO INVENTADO", "inversion")
        abrir()
        esperar("En qué se va")
        // Cada línea, una vez y dentro de su fila: TalkBack la lee con la categoría y el importe.
        listOf("Traspaso" to "Entre vuestras cuentas: no es gasto", "Inversión" to "Pasa a la cartera: no es gasto").forEach { (categoria, nota) ->
            esperar(nota)
            assertEquals(nota, 1, pantalla.onAllNodesWithText(nota).fetchSemanticsNodes().size)
            assertEquals(nota, 1, pantalla.onAllNodes(hasText(categoria) and hasText(nota)).fetchSemanticsNodes().size)
        }
        // El supermercado sí es gasto: sin línea.
        assertEquals(0, pantalla.onAllNodes(hasText("Supermercado") and hasText("no es gasto", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun elPeriodoCambiaLasCifras() {
        // El mes pasado solo entró un traspaso; hace catorce meses no cuenta en ningún periodo.
        DatosDePareja.traspasoDeAna(app, "pasado", hoy.withDayOfMonth(1).minusMonths(1), 40_000)
        DatosDePareja.traspasoDeAna(app, "viejo", hoy.withDayOfMonth(1).minusMonths(14), 70_000)
        abrir()
        esperar("+1.939,50\u00A0€")
        pantalla.onNodeWithText("12 meses").performClick()
        esperar("Diferencia en los últimos 12 meses")
        esperar("+2.339,50\u00A0€")
        esperar("2.352,00\u00A0€")
        esperar("1.250,00\u00A0€")
        esperar("6 movimientos en el periodo")
        pantalla.onNodeWithText("Este año").performClick()
        esperar("Diferencia en ${hoy.year}")
        pantalla.onNodeWithText("Este mes").performClick()
        esperar("+1.939,50\u00A0€")
    }

    @Test
    fun conMuchosMovimientosSeVenPorTandas() {
        (1..30).forEach { DatosDePareja.movimiento(app, CASA, "cafe-$it", hoy, -150, "CAFETERIA $it", "restaurantes") }
        abrir()
        esperar("35 movimientos en el periodo")
        pantalla.onNode(hasText("Ver 10 más")).performScrollTo().performClick()
        esperar("Ver 10 más", falta = true)
    }

    @Test
    fun sinCuentaConjuntaLaPantallaDiceQueHaceFalta() {
        sql("UPDATE accounts SET owner = 'p2' WHERE id = 'casa'")
        abrir()
        esperar("Aún no hay cuenta conjunta")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
    }

    @Test
    fun sinNadaQueEntreNiSalgaLaPantallaLoDiceConElSaldo() {
        sql("DELETE FROM movements")
        abrir()
        esperar("Aún no ha entrado ni salido nada")
        esperar("Saldo hoy")
        assertEquals(0, pantalla.onAllNodesWithText("De dónde viene").fetchSemanticsNodes().size)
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

    /** Lo que el dueño no quiere ver: nada de quién pone más, de deber ni de repartos entre los dos. */
    private fun nadaDeReparto() {
        listOf("quilibrio", "a la par", "acordad", "ha puesto", "ha aportado", "le faltan", "Reparto", "debe", "Aportaci", "Sin identificar")
            .forEach { texto -> assertEquals(texto, 0, pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().size) }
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
