package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.graficos.Periodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
 * Un solo criterio para la línea discontinua de los gráficos de la cartera: la evolución de la cartera de Inicio es la de
 * «Aportado y valor» de Cartera, con lo que valía al empezar el periodo más lo aportado en él. Antes, la de Inicio iba
 * con lo invertido desde siempre («Invertido 23.914,33 €» frente a «Aportado 800,00 €» el mismo día). Con el mismo
 * periodo y la misma vista, las dos dicen las mismas cifras. Cifras inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class EvolucionInicioYCarteraTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.parse("2026-10-25")

    /** Lo invertido desde siempre va a 9.999 € a propósito: ninguna de las dos lo pinta ya. */
    private fun foto(fecha: String, ana: String, luis: String) = Foto(
        LocalDate.parse(fecha),
        Dinero.deEuros(ana) + Dinero.deEuros(luis),
        Dinero.deEuros("9999"),
        Dinero.deEuros(ana),
        Dinero.deEuros(luis),
        Dinero.CERO,
        false,
    )

    private fun compra(id: String, persona: Persona, fecha: String, euros: String) = Compra(
        id, persona, "IE00B4L5Y983", "plan", LocalDate.parse(fecha), Dinero.deEuros(euros), BigDecimal("100"),
        LocalDate.parse(fecha), BigDecimal("0.3"), AsignacionCompra.PLAN,
    )

    private val datos = DatosPanel(
        compras = listOf(
            compra("a1", Persona.P1, "2026-08-10", "30"),
            compra("a2", Persona.P1, "2026-10-20", "30"),
            compra("l1", Persona.P2, "2026-10-22", "50"),
        ),
        fotos = listOf(
            // Antes de tener cartera: no es un dato.
            foto("2026-06-30", "0", "0"),
            foto("2026-07-01", "2800", "1400"),
            foto("2026-08-01", "2850", "1420"),
            foto("2026-09-30", "2950", "1450"),
            foto("2026-10-14", "3000", "1500"),
            foto("2026-10-20", "3040", "1490"),
            foto("2026-10-22", "3010", "1560"),
            foto("2026-10-24", "2990", "1570"),
        ),
    )

    private val inicio = runBlocking { estadosDeInicio(flowOf(datos), hoy) { Vista.TOTAL }.first() }
    private val cartera = EstadoCartera.de(datos, emptyList(), emptyList(), hoy, Instant.parse("2026-10-25T10:00:00Z"))

    @Test
    fun losPuntosSonLosMismosEnCadaVista() {
        Vista.entries.forEach { vista ->
            assertEquals(vista.name, cartera.vistas.getValue(vista).evolucion, inicio.evolucionCartera.getValue(vista))
        }
        // Lo aportado cuenta desde el primer día con cartera, no desde siempre.
        assertEquals(listOf(Dinero.deEuros("4200"), Dinero.CERO), inicio.evolucionCartera.getValue(Vista.TOTAL).first().valores)
    }

    @Test
    fun lasDosTarjetasDicenLasMismasCifrasConElMismoPeriodoYLaMismaVista() {
        var vista by mutableStateOf(Vista.TOTAL)
        pantalla.setContent {
            TemaConjunta {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Evolucion(inicio, emptyList(), vista, "Vista", hoy)
                    AportadoYValor(cartera.vistas.getValue(vista).evolucion, hoy)
                }
            }
        }
        // En el total, Inicio empieza por el patrimonio: se elige la cartera.
        pantalla.onNode(hasText("Cartera") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performClick()

        for (v in listOf(Vista.TOTAL, Vista.P1, Vista.P2)) {
            vista = v
            for (periodo in listOf(Periodo.MES, Periodo.TRIMESTRE, Periodo.TODO)) {
                // El mismo periodo en las dos.
                pantalla.onAllNodes(hasContentDescription(periodo.nombre)).fetchSemanticsNodes().indices.forEach {
                    pantalla.onAllNodes(hasContentDescription(periodo.nombre))[it].performClick()
                }
                pantalla.waitForIdle()
                comprobarQueDicenLoMismo(v, periodo)
            }
        }
    }

    private fun comprobarQueDicenLoMismo(vista: Vista, periodo: Periodo) {
        val caso = "$vista, ${periodo.etiqueta}"
        val visibles = periodo.recortar(cartera.vistas.getValue(vista).evolucion, hoy) { it.fecha }
        val aportado = visibles.last().valores[1] - visibles.first().valores[1]
        val valor = visibles.last().valores[0]

        // La misma frase, con lo aportado en el periodo.
        val frases = pantalla.onAllNodes(hasText("Ha subido", substring = true) or hasText("Ha bajado", substring = true))
            .fetchSemanticsNodes().map { n -> n.config[SemanticsProperties.Text].joinToString { it.text } }
        assertEquals(caso, 2, frases.size)
        assertEquals(caso, frases[0], frases[1])
        assertTrue("$caso: ${frases[0]}", frases[0].endsWith("con ${aportado.formatear()} aportados."))

        // La misma leyenda: «Valor» y «Aportado», con las mismas cifras; «Invertido» ya no sale.
        assertEquals(caso, 2, pantalla.onAllNodesWithText("Aportado").fetchSemanticsNodes().size)
        assertEquals(caso, 0, pantalla.onAllNodesWithText("Invertido").fetchSemanticsNodes().size)
        assertEquals(caso, 2, pantalla.onAllNodesWithText(aportado.formatear()).fetchSemanticsNodes().size)
        assertEquals(caso, 2, pantalla.onAllNodesWithText(valor.formatear()).fetchSemanticsNodes().size)
    }
}
