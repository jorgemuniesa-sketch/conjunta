package es.carteraconjunta.app.analisis

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * La tarjeta del resumen del análisis cuando la previsión de fin de mes la marcan los recibos que faltan: lo dice en una
 * línea plegada. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1400dp")
class PrevisionConRecibosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.parse("2026-10-23")
    private val octubre = YearMonth.of(2026, 10)
    private val casa = Cuenta(
        "casa", "Banco Inventado", "ES", "Cuenta de casa", "1111", "EUR", Titular.CONJUNTA, Persona.P1, null, Dinero(100_000), hoy,
        null, EstadoCuenta.ACTIVA, null, "hash-casa",
    )

    private fun mov(id: String, fecha: String, centimos: Long, texto: String, categoria: Categoria) = Movimiento(
        casa.id, id, LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria, OrigenCategoria.AUTO, null,
    )

    /** El seguro de 45 € cada mes desde julio y 100 € de súper en octubre: faltan 8 días y el seguro del 26. */
    private val movimientos = listOf("07", "08", "09").map { mov("s-$it", "2026-$it-05", -4_500, "SEGUROS INVENTADOS", Categoria.SEGUROS) } +
        mov("super", "2026-10-10", -10_000, "SUPER INVENTADO", Categoria.SUPERMERCADO)

    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun cuandoMandanLosRecibosQueFaltanSeDicePlegado() {
        val analisis = Analisis.calcular(movimientos, listOf(casa), Vista.CONJUNTA, octubre, hoy, recibosQueFaltan = mapOf(Categoria.SEGUROS to Dinero(4_500)))
        // La media de los 8 días que quedan daría 11,61 €; la previsión es lo gastado más el seguro que falta.
        assertEquals(Dinero(14_500), analisis.acumulado.proyeccion!!.estimada)
        pantalla.setContent { TemaConjunta { ResumenMensual(analisis) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("A este ritmo, el gasto del mes acabaría en 145\u00A0€."))
        assertEquals(true, hay("Incluye los recibos que faltan: 45,00 €"))
        assertEquals(false, hay("no llegaba a cubrir los recibos"))
        pantalla.onNodeWithText("Incluye los recibos que faltan", substring = true).performClick()
        pantalla.waitForIdle()
        assertEquals(true, hay("no llegaba a cubrir los recibos"))
    }

    @Test
    fun cuandoMandaLaMediaNoSeDiceNada() {
        val analisis = Analisis.calcular(movimientos, listOf(casa), Vista.CONJUNTA, octubre, hoy)
        pantalla.setContent { TemaConjunta { ResumenMensual(analisis) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("A este ritmo, el gasto del mes"))
        assertEquals(false, hay("Incluye los recibos que faltan"))
    }
}
