package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** La fila «Según el banco» del detalle de un movimiento. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatosDelBancoTest {

    @get:Rule
    val pantalla = createComposeRule()

    private fun mov(centimos: Long, mcc: String? = null, codigo: String? = null) = Movimiento(
        "tr", "m$centimos", LocalDate.parse("2026-09-30"), Dinero(centimos), "", null, OrigenMovimiento.BANCO,
        null, null, null, mcc = mcc, codigoBanco = codigo,
    )

    @Test
    fun diceLaOperacionYElComercioONadaSiElBancoNoDiceNada() {
        val nada = mov(-100)
        assertFalse(hayDatosDelBanco(nada))
        pantalla.setContent {
            TemaConjunta {
                Column {
                    DatosDelBanco(mov(-3_800, mcc = "5812", codigo = "CCRD/POSD"))
                    DatosDelBanco(mov(-6_000, codigo = "PMNT-CCRD-CWDL"))
                    DatosDelBanco(mov(-15_000, codigo = "SECU: Compra de valores"))
                    DatosDelBanco(mov(-200, mcc = "1234"))
                    DatosDelBanco(mov(-300, codigo = "017/02"))
                    DatosDelBanco(nada)
                }
            }
        }
        pantalla.onNodeWithText("Pago con tarjeta · Restaurantes (MCC 5812)").assertExists()
        pantalla.onNodeWithText("Retirada de efectivo").assertExists()
        pantalla.onNodeWithText("Compra de valores").assertExists()
        pantalla.onNodeWithText("Comercio con MCC 1234").assertExists()
        pantalla.onNodeWithText("Código del banco 017/02").assertExists()
        // Una fila por movimiento con datos: el que no tiene no pinta nada.
        assertEquals(5, pantalla.onAllNodesWithText("Según el banco").fetchSemanticsNodes().size)
    }
}
