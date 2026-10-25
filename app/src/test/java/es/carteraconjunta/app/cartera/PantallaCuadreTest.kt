package es.carteraconjunta.app.cartera

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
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
 * Cuadrar con Trade Republic desde la pestaña Cartera: se copia lo que pone el bróker en cada ETF y desde ese día la
 * app cuenta con esas participaciones. Datos inventados.
 *
 * Ana tiene 10 participaciones del MSCI World de partida y una compra suelta de 51 € (1 € de comisión) que, con el
 * cierre de su día, son 0,5: la app calcula 10,5. Benito tiene 2 de partida, sin compras.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaCuadreTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()
    private val world = BaseDePrueba.WORLD.isin

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        app.preferencias.elegirVista(Vista.TOTAL)
        runBlocking {
            app.cartera.guardarFondo(BaseDePrueba.WORLD)
            app.cartera.guardarFondo(BaseDePrueba.SP500)
            app.precios.guardar(
                listOf(
                    Precio(world, hoy.minusDays(40), BigDecimal("100"), FuentePrecio.EODHD),
                    Precio(world, hoy.minusDays(1), BigDecimal("110"), FuentePrecio.EODHD),
                ),
            )
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
            )
            app.cartera.guardarParticipaciones(
                Participaciones(Persona.P2, world, BigDecimal("2"), BigDecimal("100"), hoy.minusDays(40), OrigenParticipaciones.MANUAL),
            )
            // La compra sale de una salida de la Trade Republic de Ana marcada como inversión en ese ETF: así sigue ahí
            // cada vez que la app vuelve a deducir las compras.
            val sql = app.db.openHelper.writableDatabase
            sql.execSQL(
                "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                    "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                    "actualizado_en, origen, borrado) VALUES ('tr-p1', 'Trade Republic', 'DE', 'Cuenta inventada', NULL, 'EUR', " +
                    "'p1', 'p1', NULL, 10000, NULL, NULL, 'activa', NULL, 'hash-tr-p1', NULL, 1, 'movil-a', 0)",
            )
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('tr-p1', 'm1', ?, -5100, '', NULL, " +
                    "'banco', 'inversion', 'manual', NULL, 1, 'movil-a', 0)",
                arrayOf<Any>(hoy.minusDays(10).toString()),
            )
            app.db.cartera().guardarCompras(
                listOf(CompraE("m1", "p1", world, null, hoy.minusDays(10).toString(), 5_100, "100", hoy.minusDays(40).toString(), "0.500000", "manual", 1, "movil-a")),
            )
            Inversiones.recalcular(app)
        }
    }

    private fun abrir() = pantalla.setContent { TemaConjunta { PantallaCartera(app) } }

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.waitUntil(timeoutMillis = 10_000) {
        pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
    }

    private fun cuadres(): List<Cuadre> = runBlocking { app.cartera.cuadres.first() }

    /** Abre la pantalla de cuadrar desde el aviso de la pestaña. */
    private fun abrirCuadre() {
        abrir()
        esperar("Participaciones por cuadrar")
        pantalla.onNode(hasText("Cuadrar") and hasClickAction()).performScrollTo().performClick()
        esperar("Cuadrar con Trade Republic")
    }

    /** El campo de las participaciones del primer ETF de la persona elegida. */
    private fun campo() = pantalla.onAllNodes(hasText("En Trade Republic") and hasSetTextAction())[0]

    @Test
    fun conComprasDeducidasSeOfreceCuadrarYAlGuardarLasParticipacionesSonLasDeVerdad() {
        abrirCuadre()
        // Se abre con quien usa el móvil: Ana, con lo que la app calcula.
        pantalla.onNodeWithText("La app calcula 10,5").assertExists()
        pantalla.onNodeWithText("Lo que hay a día de hoy, ${Fechas.corta(hoy)}.").assertExists()
        // El ETF que Ana no tiene va aparte.
        pantalla.onNodeWithText("ETF que Ana no tiene").assertExists()

        campo().performTextInput("10,48")
        esperar("0,02 participaciones menos de las que calculaba la app.")
        // 0,02 de 0,5 compradas desde la partida es un 4 %: lo explica haber calculado con el cierre del día.
        assertEquals(0, pantalla.onAllNodesWithText("Es más de lo que explica", substring = true).fetchSemanticsNodes().size)

        pantalla.onNodeWithText("Guardar el cuadre").performScrollTo().performClick()
        // Se dice en un aviso breve, abajo, que se va solo.
        esperar("Cuadre guardado. Las participaciones de Ana ya son las de Trade Republic.")

        pantalla.waitUntil(timeoutMillis = 10_000) { cuadres().isNotEmpty() }
        assertEquals(listOf(Cuadre(Persona.P1, world, hoy, BigDecimal("10.48"))), cuadres())
        // De vuelta en la pestaña, ya son las de Trade Republic.
        esperar("Participaciones exactas")
        assertEquals(0, pantalla.onAllNodesWithText("Participaciones por cuadrar").fetchSemanticsNodes().size)
        // En el total están las de Ana, cuadradas hoy, y las de Benito, que siguen siendo las de partida.
        pantalla.onNodeWithText("Son las de partida o las del último cuadre, sin compras después.").assertExists()
        // 12,48 participaciones a 110 €.
        esperar("1.372,80\u00A0€")
        // En la vista de Ana se dice de cuándo es su cuadre.
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        esperar("Cuadradas con Trade Republic el ${Fechas.corta(hoy)}, sin compras después.")
    }

    @Test
    fun coincideCopiaLoQueCalculaLaAppYTambienEsUnCuadre() {
        abrirCuadre()
        pantalla.onAllNodes(hasText("Coincide") and hasClickAction())[0].performClick()
        esperar("Coincide con lo que calculaba la app.")
        pantalla.onNodeWithText("Guardar el cuadre").performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { cuadres().isNotEmpty() }
        assertEquals(0, BigDecimal("10.5").compareTo(cuadres().single().participaciones))
        assertNull(cuadres().single().precioMedio)
    }

    @Test
    fun unaDiferenciaQueNoExplicaElCierreDelDiaSeAvisa() {
        abrirCuadre()
        campo().performTextInput("11")
        esperar("0,5 participaciones más de las que calculaba la app.")
        esperar("Es más de lo que explica calcular con el cierre del día", subcadena = true)
    }

    @Test
    fun sinEscribirNadaOConUnNumeroQueNoValeNoSeGuarda() {
        abrirCuadre()
        pantalla.onNodeWithText("Guardar el cuadre").performScrollTo().performClick()
        esperar("Escribid las participaciones de algún ETF")
        campo().performTextInput("muchas")
        pantalla.onNodeWithText("Guardar el cuadre").performScrollTo().performClick()
        esperar("Número de participaciones no válido, por ejemplo 147,1016")
        assertTrue(cuadres().isEmpty())
    }

    @Test
    fun cadaPersonaTieneSusParticipacionesYLoEscritoDeUnaNoSePierdeAlMirarLaOtra() {
        abrirCuadre()
        campo().performTextInput("10,49")
        pantalla.onNode(hasText("Benito") and hasClickAction()).performClick()
        esperar("La app calcula 2")
        pantalla.onNodeWithText("ETF que Benito no tiene").assertExists()
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        esperar("La app calcula 10,5")
        pantalla.onNode(hasText("10,49") and hasSetTextAction()).assertExists()
    }

    @Test
    fun elPrecioMedioDelBrokerSeGuardaConElCuadre() {
        abrirCuadre()
        // El precio medio sale al escribir las participaciones.
        assertEquals(0, pantalla.onAllNodesWithText("Precio medio de compra (opcional)").fetchSemanticsNodes().size)
        campo().performTextInput("10,5")
        esperar("Precio medio de compra (opcional)")
        pantalla.onNode(hasText("Precio medio de compra (opcional)") and hasSetTextAction()).performTextInput("81,20")
        pantalla.onNodeWithText("Guardar el cuadre").performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { cuadres().isNotEmpty() }
        assertEquals(listOf(Cuadre(Persona.P1, world, hoy, BigDecimal("10.5"), BigDecimal("81.20"))), cuadres())
    }

    @Test
    fun unCuadreAnteriorSeVeYSePuedeBorrar() {
        val ayer = hoy.minusDays(1)
        runBlocking { app.cartera.guardarCuadres(listOf(Cuadre(Persona.P1, world, ayer, BigDecimal("10.47"), BigDecimal("81.20")))) }
        abrir()
        // Cuadrada ayer y sin compras después: son las de Trade Republic, y se puede volver a cuadrar.
        esperar("Participaciones exactas")
        pantalla.onNode(hasText("Cuadrar") and hasClickAction()).performScrollTo().performClick()
        esperar("Cuadres anteriores")
        pantalla.onNodeWithText("La app calcula 10,47 · cuadrado el ${Fechas.corta(ayer)}").assertExists()
        pantalla.onNodeWithText("${Fechas.corta(ayer)} · MSCI World inventado").assertExists()
        pantalla.onNodeWithText("10,47 participaciones · precio medio 81,20\u00A0€").assertExists()

        pantalla.onNode(hasContentDescription("Borrar el cuadre del ${Fechas.corta(ayer)} de MSCI World inventado")).performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { cuadres().isEmpty() }
        esperar("La app calcula 10,5")
        assertEquals(0, pantalla.onAllNodesWithText("Cuadres anteriores").fetchSemanticsNodes().size)
    }

    @Test
    fun desdeLaPantallaDeUnEtfSeCuadraYSeVuelveAElla() {
        app.preferencias.elegirVista(Vista.P1)
        abrir()
        esperar("ETF de Ana")
        pantalla.onNode(hasText("MSCI World inventado") and hasClickAction()).performScrollTo().performClick()
        esperar("Las compras desde el último dato cuentan con el precio de cierre de la bolsa de su día. Cuadradlas con lo que pone Trade Republic.")
        pantalla.onNode(hasText("Cuadrar") and hasClickAction()).performScrollTo().performClick()
        esperar("Cuadrar con Trade Republic")
        pantalla.onNodeWithText("La app calcula 10,5").assertExists()
        pantalla.onNodeWithText("Cartera").performClick()
        // Se vuelve al ETF, que es donde se estaba.
        esperar("Las compras desde el último dato cuentan con el precio de cierre de la bolsa de su día. Cuadradlas con lo que pone Trade Republic.")
    }
}
