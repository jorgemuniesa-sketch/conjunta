package es.carteraconjunta.app.movimientos

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.ui.PantallaPrincipal
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Persona
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Cada cifra de «Este mes» de Inicio es un botón que lleva a Movimientos, al mismo mes y vista, con esos movimientos
 * ya filtrados; con atrás se vuelve a Inicio, y la pestaña Movimientos sigue abriéndose en la lista. Desde el ahorro se
 * llega a los gastos, y desde el análisis del mes también se abren sus cifras. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class CifrasDeInicioTest {

    @get:Rule
    val pantalla = createAndroidComposeRule<ComponentActivity>()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        // Ingresos 21,89 €; gastos 12,50 + 30,00 = 42,50 €; ahorro -20,61 €; invertido 90,00 €, aparte.
        mov("m1", -1_250, "SUPER INVENTADO", "supermercado")
        mov("m2", -3_000, "ROPA INVENTADA", "compras")
        mov("m3", 2_189, "TRANSFERENCIA DE UNA AMIGA", "otros_ingresos")
        mov("m4", -9_000, "", "inversion")
    }

    private fun mov(id: String, centimos: Long, texto: String, categoria: String, par: String? = null) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, ?, ?, NULL, 'banco', ?, " +
                "'auto', ?, 1, 'movil-a', 0)",
            arrayOf<Any?>(id, AppConjunta.hoyMadrid(), centimos, texto, categoria, par),
        )
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun losGastosDeEsteMesLlevanASusMovimientosYAtrasVuelveAInicio() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Dinero en las cuentas")
        verLosGastos()

        // Los gastos del mes: su total, lo que suma cada categoría y sus movimientos. La inversión no está.
        esperar("Gastos por categoría")
        esperar("se han gastado 42,50\u00A0€, en 2\u00A0movimientos.", subcadena = true)
        esperar("Ropa Inventada")
        assertEquals(0, pantalla.onAllNodesWithText("Transferencia de una Amiga").fetchSemanticsNodes().size)
        assertEquals(1, pantalla.onAllNodes(hasText("Movimientos") and ES_PESTANA and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).fetchSemanticsNodes().size)

        // Con atrás se vuelve a Inicio, y la pestaña Movimientos se abre otra vez en la lista.
        atras()
        esperar("Dinero en las cuentas")
        pantalla.onNode(hasText("Movimientos") and ES_PESTANA).performClick()
        esperar("Palabras clave")
        assertEquals(0, pantalla.onAllNodesWithText("Gastos por categoría").fetchSemanticsNodes().size)
    }

    @Test
    fun delAhorroSeLlegaALosGastosYSeVuelvePasoAPaso() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Dinero en las cuentas")
        pulsarCifra("Ahorro")

        // Cómo sale: ingresos menos gastos, y aparte lo que no es gasto: lo invertido, que sale de lo que ahorráis.
        esperar("Cómo sale")
        esperar("los gastos pasan en 20,61\u00A0€ a los ingresos.", subcadena = true)
        esperar("No es gasto")
        esperar("Sale de lo que ahorráis · ", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("No cuenta en el ahorro").fetchSemanticsNodes().size)
        esperar("Los movimientos que cuentan")

        pantalla.onAllNodes(hasText("Gastos") and hasClickAction()).onFirst().performScrollTo().performClick()
        esperar("Gastos por categoría")
        // La vuelta dice a dónde: al ahorro, y de ahí a Inicio.
        pantalla.onNode(hasText("Ahorro") and hasClickAction()).performClick()
        esperar("Cómo sale")
        pantalla.onNode(hasText("Inicio") and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()
        esperar("Dinero en las cuentas")
    }

    @Test
    fun loRecibidoPorBizumRestaDeLosGastosYNoSaleEnLosIngresos() {
        // Un Bizum que entra sin ningún Bizum enviado: como lo deja el categorizador, una devolución de Bizum. Resta del
        // total (42,50 − 20,00 = 22,50) sin salir de ninguna categoría, y la leyenda lo dice al final.
        mov("m5", 2_000, "BIZUM DE UNA AMIGA", "bizum", par = "devolucion")
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Dinero en las cuentas")
        verLosGastos()
        esperar("Gastos por categoría")
        esperar("se han gastado 22,50\u00A0€", subcadena = true)
        esperar("Bizum recibido")
        esperar("-20,00\u00A0€")
        atras()
        esperar("Dinero en las cuentas")
        pulsarCifra("Ingresos")
        esperar("Ingresos por categoría")
        esperar("21,89\u00A0€ de ingresos", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("Bizum").fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Bizum recibido").fetchSemanticsNodes().size)
    }

    @Test
    fun loInvertidoLlevaASusMovimientosPorCuenta() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Dinero en las cuentas")
        pulsarCifra("Invertido")
        esperar("se han invertido 90,00\u00A0€, en 1\u00A0movimiento.", subcadena = true)
        // Qué cuenta y qué no, que es siempre lo mismo, va plegado.
        pantalla.onNodeWithText("Qué cuenta aquí").performClick()
        esperar("No es un gasto: el dinero pasa de las cuentas a la cartera y no baja el ahorro.")
        esperar("Por cuenta")
        esperar("90,00\u00A0€")
        atras()
        esperar("Dinero en las cuentas")
    }

    @Test
    fun lasCifrasDelAnalisisTambienSeTocan() {
        pantalla.setContent { TemaConjunta { PantallaPrincipal(app) } }
        esperar("Dinero en las cuentas")
        pantalla.onNode(hasText("Movimientos") and ES_PESTANA).performClick()
        esperar("Análisis")
        pantalla.onAllNodes(hasText("Análisis") and hasClickAction()).onFirst().performClick()
        esperar("En qué se va")
        pantalla.onNode(hasText("Ingresos") and hasClickAction()).performClick()
        esperar("Los movimientos")
        atras()
        esperar("En qué se va")
    }

    /** Los gastos del mes se abren desde su dibujo, que dice a dónde lleva. */
    private fun verLosGastos() {
        val dibujo = pantalla.onNode(hasContentDescription("Gasto del mes", substring = true) and hasClickAction())
        assertEquals("Ver los gastos del mes", dibujo.fetchSemanticsNode().config[SemanticsActions.OnClick].label)
        dibujo.performScrollTo().performClick()
    }

    private fun pulsarCifra(nombre: String) {
        val cifra = pantalla.onNode(hasText(nombre) and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        cifra.performScrollTo()
        // Dice lo que hace al tocarla, para los lectores de pantalla.
        assertEquals(true, cifra.fetchSemanticsNode().config[SemanticsActions.OnClick].label?.startsWith("Ver "))
        cifra.performClick()
    }

    private fun atras() = pantalla.runOnUiThread { pantalla.activity.onBackPressedDispatcher.onBackPressed() }

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)

    private companion object {
        val ES_PESTANA = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    }
}
