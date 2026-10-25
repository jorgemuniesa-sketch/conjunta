package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El detalle de cada tipo de movimiento se abre sin cerrar la app, y desde él se llega a «Cambiar la categoría», a la
 * nota y a las etiquetas y se vuelve. Con los datos de [DatosDetalle]: compras de ETF por plan, por concepto, sin dar de
 * alta, sin ETF y sin precio; traspasos, devoluciones, Bizum, sin texto, con MCC y código del banco, categorías a mano
 * y desconocidas, cuentas borradas o que no existen, importes enormes y de cero y textos con emojis.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class DetalleDeTodosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun datos() = runBlocking { DatosDetalle.sembrar(app) }

    @Test
    fun comprasDeEtf() =
        recorrer("plan", "plan-sin-precio", "concepto", "por-dar-de-alta", "concepto-con-eszett", "sin-etf", "plan-sin-etf", "venta")

    @Test
    fun traspasosDevolucionesYBizum() = recorrer("traspaso-sale", "traspaso-entra", "gasto-devuelto", "devolucion", "bizum")

    @Test
    fun loQueDiceElBanco() = recorrer("sin-texto", "mcc", "mcc-desconocido", "codigo", "codigo-raro")

    @Test
    fun categoriasNotasYCuentasRaras() =
        recorrer("nota", "a-mano", "aprender", "categoria-desconocida", "cuenta-borrada", "sin-cuenta", "enorme", "cero", "emojis", "bisiesto")

    @Test
    fun elConceptoDeLaNotificacionYLaCompraSeVen() {
        abrir()
        abrirMovimiento("concepto")
        esperar("Según la notificación", subcadena = true)
        esperar("iShares Core MSCI World (EUNL)")
        esperar("Por el ISIN del concepto", subcadena = true)
        cerrarLaHoja()
        abrirMovimiento("por-dar-de-alta")
        esperar(DatosDetalle.SIN_ALTA)
        cerrarLaHoja()
        abrirMovimiento("plan")
        esperar("#inversión")
    }

    @Test
    fun elBizumDiceQuienLoMandaSinJerga() {
        abrir()
        abrirMovimiento("bizum")
        esperar("Quién lo manda")
        esperar("LUIS INVENTADO")
        assertEquals(0, pantalla.onAllNodesWithText("Contraparte").fetchSemanticsNodes().size)
        // Por qué es Bizum, en su fila; lo que resta de los gastos lo dice la línea de debajo, una sola vez.
        esperar("Es un Bizum: todos van a Bizum")
        assertEquals(0, pantalla.onAllNodesWithText("si entra, resta de lo gastado", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun cambiarLaCategoriaAprendeYSeDeshace() {
        abrir()
        abrirMovimiento("aprender")
        pantalla.onNode(hasText("Categoría") and hasClickAction()).performScrollTo().performClick()
        esperar("Mascotas")
        pantalla.onNode(hasText("Mascotas") and hasClickAction()).performScrollTo().performClick()
        esperar("Puesta a mano")
        esperar("A partir de ahora", subcadena = true)
        pantalla.onNodeWithText("Deshacer").performClick()
        esperar("Regla quitada", subcadena = true, opcional = true)
        pantalla.onNodeWithText("Volver a automática").performScrollTo().performClick()
        cerrarLaHoja()
    }

    private fun recorrer(vararg claves: String) {
        abrir()
        claves.forEach { clave ->
            abrirMovimiento(clave)
            if (pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty()) return@forEach
            // Cambiar la categoría: la rejilla y vuelta.
            pantalla.onNode(hasText("Categoría") and hasClickAction()).performScrollTo().performClick()
            esperar("Mascotas")
            pantalla.onNode(hasContentDescription("Volver al detalle") and hasClickAction()).performClick()
            esperar("Categoría")
            // La nota: su página y vuelta.
            pantalla.onNode(hasText("Nota") and hasClickAction()).performScrollTo().performClick()
            esperar("Listo")
            pantalla.onNodeWithText("Listo").performClick()
            esperar("Categoría")
            // Las etiquetas: su página y vuelta.
            pantalla.onNode((hasText("Añadir etiqueta") or hasText("Añadir")) and hasClickAction()).performScrollTo().performClick()
            esperar("En este movimiento")
            pantalla.onNodeWithText("Listo").performClick()
            esperar("Categoría")
            cerrarLaHoja()
        }
    }

    private fun abrir() {
        pantalla.setContent {
            TemaConjunta {
                ConDetalle(app, volverA = "Pruebas") { alTocar ->
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        DatosDetalle.movimientos.forEach { (clave, donde) ->
                            Text("abrir $clave", Modifier.clickable { alTocar(falso(donde.first, donde.second)) }.padding(4.dp))
                        }
                    }
                }
            }
        }
        esperar("abrir plan")
    }

    /** Abre el detalle de [clave] y espera a que se pinte (o a que se cierre solo, si el movimiento no está). */
    private fun abrirMovimiento(clave: String) {
        pantalla.onNodeWithText("abrir $clave").performScrollTo().performClick()
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun cerrarLaHoja() {
        pantalla.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performSemanticsAction(SemanticsActions.Dismiss)
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText("Categoría").fetchSemanticsNodes().isEmpty() }
    }

    private fun esperar(texto: String, subcadena: Boolean = false, opcional: Boolean = false) {
        runCatching {
            pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() }
        }.onFailure { if (!opcional) throw it }
    }

    /** Lo único que usa el detalle de lo que le llega al tocar: la cuenta y el id. */
    private fun falso(cuentaId: String, id: String) =
        Movimiento(cuentaId, id, AppConjunta.hoyMadridFecha(), Dinero.CERO, "", null, OrigenMovimiento.BANCO, null, null, null)
}
