package es.carteraconjunta.app.movimientos

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PeticionCsv
import es.carteraconjunta.app.cartera.importacionCsv
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La bandeja «Por revisar»: la lista del mes dice cuántos movimientos no ha sabido clasificar la app y lleva a ellos,
 * agrupados por comercio. Elegir la categoría de un grupo crea su regla y lo saca de la bandeja; dejarlo como está,
 * también. Cuando no queda ninguno, la fila de la lista desaparece. Datos inventados, ya clasificados por la app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class PantallaPorRevisarTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        cuenta("conjunta", "Banco Inventado", "conjunta")
        cuenta("de-ana", "Banco Inventado", "p1")
        cuenta("broker", "Trade Republic", "p2")
    }

    @Test
    fun sinNadaPorRevisarLaListaNoLoDice() {
        movimiento("conjunta", "m1", -1_250, "MERCADONA INVENTADA")
        // Lo que entra sin concepto (unos intereses de Trade Republic) no se revisa: no hay nada que proponer.
        movimiento("broker", "m2", 300, "")
        clasificar()
        abrir()
        esperar("Mercadona Inventada")
        assertEquals(0, pantalla.onAllNodesWithText("sin saber de qué", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun laListaDiceCuantosHayYLaBandejaLosAgrupaPorComercioDeMayorAMenor() {
        tresComercios()
        abrir()
        esperar("4 movimientos sin saber de qué son")
        pantalla.onNodeWithText("4 movimientos sin saber de qué son").performClick()

        esperar("Por revisar")
        esperar("Artesania Inventada")
        // Cada comercio, una sola vez, con cuántos movimientos son y lo que suman.
        assertEquals(1, pantalla.onAllNodesWithText("Artesania Inventada").fetchSemanticsNodes().size)
        esperar("2 movimientos · el último, ${Formato.fechaCorta(hoy)}")
        esperar("-29,00\u00A0€")
        esperar("-9,00\u00A0€")
        esperar("+120,00\u00A0€")
        // De mayor a menor importe.
        val alturas = listOf("Transferencia de un Amigo Inventado", "Artesania Inventada", "Alfareria Inventada").map {
            pantalla.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y
        }
        assertEquals(alturas.sorted(), alturas)
        // La primera parte lleva su cabecera, como las otras dos, encima de su primer comercio.
        val cabecera = pantalla.onNodeWithText("Transferencias y recibos").fetchSemanticsNode().positionInRoot.y
        assertTrue(cabecera < alturas.first())

        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Palabras clave")
    }

    @Test
    fun elegirLaCategoriaDeUnGrupoCreaLaReglaYLoSacaDeLaBandeja() {
        tresComercios()
        abrir()
        esperar("4 movimientos sin saber de qué son")
        pantalla.onNodeWithText("4 movimientos sin saber de qué son").performClick()
        esperar("Artesania Inventada")
        pantalla.onNodeWithText("Artesania Inventada").performClick()

        esperar("Regla nueva")
        pantalla.onNode(hasText("Supermercado") and hasClickAction()).performClick()
        esperar("Cambiarán 2 movimientos")
        pantalla.onNode(hasText("Guardar") and hasClickAction()).performClick()

        // De vuelta en la bandeja, el grupo ya no está y los demás siguen.
        esperar("Por revisar")
        esperarQueNoEste("Artesania Inventada")
        esperar("Alfareria Inventada")
        assertEquals("supermercado" to "regla", categoriaDe("f1"))
        assertEquals("supermercado" to "regla", categoriaDe("f2"))

        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("2 movimientos sin saber de qué son")
    }

    @Test
    fun dejarUnGrupoComoEstaLoSacaDeLaBandejaSinCambiarSuCategoria() {
        movimiento("conjunta", "q1", -900, "ALFARERIA INVENTADA 0001")
        clasificar()
        abrir()
        esperar("1 movimiento sin saber de qué es")
        pantalla.onNodeWithText("1 movimiento sin saber de qué es").performClick()
        esperar("Alfareria Inventada")
        pantalla.onNodeWithText("Alfareria Inventada").performClick()

        esperar("Dejarlo en otros gastos")
        pantalla.onNodeWithText("Dejarlo en otros gastos").performScrollTo().performClick()

        // Sigue en otros gastos, pero ya por una regla: la bandeja queda vacía y la fila de la lista desaparece.
        esperar("Todo clasificado")
        pantalla.waitUntil(timeoutMillis = 10_000) { categoriaDe("q1") == ("otros_gastos" to "regla") }
        val regla = runBlocking { app.db.movimientos().reglas() }.single { it.keyword == "alfareria inventada" }
        assertEquals("otros_gastos", regla.category)
        assertEquals(RepositorioMovimientos.PRIORIDAD_DEJAR, regla.priority)

        pantalla.onNodeWithText("Movimientos").performClick()
        esperar("Palabras clave")
        esperar("Alfareria Inventada")
        assertEquals(0, pantalla.onAllNodesWithText("sin saber de qué", substring = true).fetchSemanticsNodes().size)

        // Lo que se dejó así se ve, y se puede deshacer, en las palabras clave.
        pantalla.onNodeWithText("Palabras clave").performClick()
        esperar("mercadona")
        // Entre centenares de palabras, se busca: solo quedan las que llevan lo escrito y su categoría.
        pantalla.onNode(hasSetTextAction()).performTextInput("Alfarería")
        esperar("alfareria inventada")
        pantalla.waitUntil(10_000) { pantalla.onAllNodesWithText("mercadona").fetchSemanticsNodes().isEmpty() }
        pantalla.onNode(hasSetTextAction()).performTextReplacement("no hay ninguna así")
        esperar("Ninguna palabra ni categoría lleva «no hay ninguna así».")
        pantalla.onNode(hasSetTextAction()).performTextReplacement("alfar")
        esperar("alfareria inventada")
        assertTrue(pantalla.onAllNodesWithText("Otros gastos").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun laBandejaEsLaDeLaVistaElegida() {
        tresComercios()
        abrir()
        esperar("4 movimientos sin saber de qué son")
        pantalla.onNodeWithText("4 movimientos sin saber de qué son").performClick()
        esperar("Artesania Inventada")

        // En la vista de Ana solo está lo de su cuenta.
        pantalla.onNodeWithText("Ana").performClick()
        esperarQueNoEste("Artesania Inventada")
        esperar("Transferencia de un Amigo Inventado")
        // Benito no tiene nada por revisar: se dice, en vez de enseñar lo de otra vista.
        pantalla.onNodeWithText("Benito").performClick()
        esperar("Todo clasificado")
    }

    @Test
    fun unaSalidaSinConceptoSePoneEnBizumConUnToqueYSeDeshace() {
        // Un Bizum enviado desde Trade Republic: ni concepto ni notificación.
        movimiento("broker", "z1", -3_000, "")
        clasificar()
        abrir()
        esperar("1 movimiento sin saber de qué es")
        pantalla.onNodeWithText("1 movimiento sin saber de qué es").performClick()
        esperar("Sin concepto")
        esperar("Cuenta broker · ${Formato.fechaCorta(hoy)}")
        pantalla.onNode(hasText("Es un Bizum") and hasClickAction()).performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { categoriaDe("z1", "broker") == ("bizum" to "manual") }
        esperar("-30,00\u00A0€ puesto en Bizum")
        esperar("Todo clasificado")
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { categoriaDe("z1", "broker") == ("otros_gastos" to "auto") }
        esperar("Es un Bizum")
        // Tocar la fila abre su detalle, para elegir cualquier otra categoría.
        pantalla.onNodeWithText("Cuenta broker · ${Formato.fechaCorta(hoy)}").performClick()
        esperar("Categoría")
    }

    @Test
    fun conVariosSinConceptoProponeElCsvDeTradeRepublic() {
        repeat(3) { movimiento("broker", "z$it", -1_000L - it, "") }
        clasificar()
        abrir()
        esperar("3 movimientos sin saber de qué son")
        pantalla.onNodeWithText("3 movimientos sin saber de qué son").performClick()
        esperar("Ponedles nombre a todos de una vez")
        pantalla.onNodeWithText("Ya tengo el archivo").performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) { app.importacionCsv.peticion.value == PeticionCsv.Elegir }
        app.importacionCsv.peticion.value = null
    }

    @Test
    fun lasComprasSupuestasSalenPorComercioYSePuedenDejarEnCompras() {
        movimiento("conjunta", "c1", -1_200, "COMPRA TARJ. 5402XXXX ZOQUETE INVENTADO 01/10")
        movimiento("conjunta", "c2", -800, "PAGO MOVIL EN ZOQUETE INVENTADO")
        // Una suelta y pequeña no merece una regla.
        movimiento("conjunta", "c3", -700, "COMPRA TARJ. 5402XXXX QUIOSCO INVENTADO")
        clasificar()
        assertEquals("compras" to "auto", categoriaDe("c1"))
        abrir()
        // Ya cuentan en compras: la fila no dice que no se sepa de qué son.
        esperar("2 compras supuestas")
        assertEquals(0, pantalla.onAllNodesWithText("sin saber de qué", substring = true).fetchSemanticsNodes().size)
        // Con una salida sin concepto, las dos cosas.
        movimiento("broker", "z1", -3_000, "")
        clasificar()
        esperar("1 movimiento sin saber de qué es y 2 compras supuestas")
        pantalla.onNodeWithText("1 movimiento sin saber de qué es y 2 compras supuestas").performClick()
        esperar("Compras supuestas")
        esperar("-20,00\u00A0€")
        assertEquals(0, pantalla.onAllNodesWithText("Quiosco", substring = true).fetchSemanticsNodes().size)
        pantalla.onNodeWithText("2 movimientos · el último, ${Formato.fechaCorta(hoy)}").performClick()
        esperar("Regla nueva")
        pantalla.onNode(hasSetTextAction()).assertTextContains("zoquete inventado")
        pantalla.onNodeWithText("Dejarlo en compras").performScrollTo().performClick()
        // Sale de la bandeja; la salida sin concepto sigue.
        esperarQueNoEste("Compras supuestas")
        esperar("Es un Bizum")
        pantalla.waitUntil(timeoutMillis = 10_000) { categoriaDe("c2") == ("compras" to "regla") }
    }

    /** Dos pagos en una artesanía y uno en una alfarería con la cuenta conjunta, y una entrada en la de Ana. */
    private fun tresComercios() {
        movimiento("conjunta", "f1", -2_000, "ARTESANIA INVENTADA")
        movimiento("conjunta", "f2", -900, "ARTESANIA INVENTADA 0002")
        movimiento("conjunta", "q1", -900, "ALFARERIA INVENTADA")
        movimiento("de-ana", "t1", 12_000, "TRANSFERENCIA DE UN AMIGO INVENTADO")
        movimiento("conjunta", "s1", -4_000, "MERCADONA INVENTADA")
        clasificar()
    }

    private fun clasificar() = runBlocking { app.alCambiarMovimientos() }

    private fun abrir() {
        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Palabras clave")
    }

    private fun categoriaDe(id: String, cuenta: String = "conjunta"): Pair<String?, String?> =
        runBlocking { app.db.movimientos().buscarMovimiento(cuenta, id) }!!.let { it.category to it.categorySource }

    private fun cuenta(id: String, banco: String, titular: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, ?, 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, NULL, NULL, NULL, " +
                "'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, banco, "Cuenta $id", titular, "hash-$id"),
        )
    }

    private fun movimiento(cuenta: String, id: String, centimos: Long, descripcion: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', NULL, NULL, " +
                "NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, id, hoy.toString(), centimos, descripcion),
        )
    }

    private fun esperar(texto: String) = pantalla.esperarTexto(texto)

    private fun esperarQueNoEste(texto: String) = pantalla.esperarTexto(texto, falta = true)
}
