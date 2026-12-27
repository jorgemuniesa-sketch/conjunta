package es.carteraconjunta.app.cartera

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * «Aportado y valor» de la pestaña Cartera con el caso de la revisión (cifras inventadas): la foto del 13 oct es de antes
 * de tener cartera y vale 0 €; desde el 14 oct la cartera vale 4.533,17 € y acaba en 4.517,41 €, con 30 € aportados el
 * 20 oct. Antes, el gráfico empezaba en 0 €, decía «Ha subido 4.517,41 € en este periodo» y la leyenda daba otro
 * aportado (3.961,07 €, lo invertido desde siempre).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class AportadoYValorTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.parse("2026-10-25")

    private fun foto(fecha: String, valor: String, invertido: String) = Foto(
        LocalDate.parse(fecha), Dinero.deEuros(valor), Dinero.deEuros(invertido), Dinero.deEuros(valor), Dinero.CERO, Dinero.CERO, false,
    )

    private val datos = DatosPanel(
        compras = listOf(
            Compra(
                "m1", Persona.P1, "IE00B4L5Y983", "plan", LocalDate.parse("2026-10-20"), Dinero(3_000), BigDecimal("100"),
                LocalDate.parse("2026-10-20"), BigDecimal("0.3"), AsignacionCompra.PLAN,
            ),
        ),
        fotos = listOf(
            foto("2026-10-13", "0", "0"),
            foto("2026-10-14", "4533.17", "3931.07"),
            foto("2026-10-20", "4555.00", "3961.07"),
            foto("2026-10-24", "4517.41", "3961.07"),
        ),
    )

    private val puntos = EstadoCartera.de(datos, emptyList(), emptyList(), hoy, Instant.parse("2026-10-25T10:00:00Z"))
        .vistas.getValue(Vista.TOTAL).evolucion

    @Test
    fun elGraficoEmpiezaElPrimerDiaConCarteraYLoAportadoEsElDelPeriodo() {
        assertEquals(LocalDate.parse("2026-10-14"), puntos.first().fecha)
        // El valor y lo aportado desde el primer día: 0 € el 14, 30 € desde el 20.
        assertEquals(listOf(Dinero.deEuros("4533.17"), Dinero.CERO), puntos.first().valores)
        assertEquals(listOf(Dinero.deEuros("4517.41"), Dinero(3_000)), puntos.last().valores)
    }

    @Test
    fun laFraseYElGraficoDicenLoMismoQueComoVaLaBolsa() {
        pantalla.setContent { TemaConjunta { AportadoYValor(puntos, hoy) } }

        // Los datos empiezan dentro de los 3 meses: se dice desde cuándo cuenta.
        pantalla.onNodeWithText("Ha bajado 15,76 € desde el 14 oct 2026, con 30,00 € aportados.").assertExists()
        // La leyenda dice qué es cada línea, sin repetir las cifras que ya están en las frases.
        pantalla.onNodeWithText("Valor").assertExists()
        pantalla.onNodeWithText("Aportado").assertExists()
        pantalla.onNodeWithText("30,00\u00A0€").assertDoesNotExist()
        assertEquals(0, pantalla.onAllNodesWithText("3.961,07", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, pantalla.onAllNodesWithText("Ha subido", substring = true).fetchSemanticsNodes().size)

        // El gráfico ya no parte de 0 €.
        val grafico = pantalla.onAllNodes(hasContentDescription("Aportado y valor en", substring = true), useUnmergedTree = true)
            .fetchSemanticsNodes().single().config[SemanticsProperties.ContentDescription].single()
        assertTrue(grafico, grafico.contains("de 4.533,17 € el 14 oct 2026"))
        assertFalse(grafico, grafico.contains("0,00 € el 13"))
    }
}
