package es.carteraconjunta.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import es.carteraconjunta.app.cartera.textoGanancia
import es.carteraconjunta.app.movimientos.LoGastado
import es.carteraconjunta.app.movimientos.mesEnFrase
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.RitmoHabitual
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.YearMonth
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO

/**
 * Lo gastado del mes en Inicio y en el análisis y la frase de Cartera, en los casos en los que podrían decir algo que no es verdad:
 * los primeros días del mes, sin meses con los que comparar, sin gastos, con lo recibido por encima de lo gastado, un mes
 * que ya acabó y los importes ocultos. Cifras inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FrasesTest {

    @get:Rule
    val pantalla = createComposeRule()

    /** Lo habitual: 1.000 € gastados desde el primer día. */
    private val habitual = List(31) { Dinero(100_000) }.let { RitmoHabitual(meses = 6, medio = it, bajo = it, alto = it) }
    private val noviembre = YearMonth.of(2026, 11)

    private fun delMes(gastado: Long, dia: Int = 15, ritmo: RitmoHabitual? = habitual, cerrado: YearMonth? = null, deCategorias: Long = gastado, ocultos: Boolean = false): List<String> {
        pantalla.setContent {
            CompositionLocalProvider(LocalImportesOcultos provides ocultos) { LoGastado(Dinero(gastado), ritmo, dia, cerrado = cerrado, deCategorias = Dinero(deCategorias)) }
        }
        pantalla.waitForIdle()
        return pantalla.onAllNodes(isRoot()).onFirst().onChildren().fetchSemanticsNodes()
            .flatMap { nodo -> nodo.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text.replace('\u00A0', ' ') }
    }

    @Test fun masDeLoHabitual() = assertEquals(listOf("Gastado", "1.300 €", "300 € más de lo habitual"), delMes(130_000))

    @Test fun menosDeLoHabitual() = assertEquals(listOf("Gastado", "700 €", "300 € menos de lo habitual"), delMes(70_000))

    @Test fun loHabitual() = assertEquals(listOf("Gastado", "1.040 €", "Lo habitual a estas alturas"), delMes(104_000))

    @Test fun losPrimerosDiasNoSeCompara() = assertEquals(listOf("Gastado", "1.300 €"), delMes(130_000, dia = 4))

    @Test fun sinMesesConLosQueCompararNoSeCompara() = assertEquals(listOf("Gastado", "1.300 €"), delMes(130_000, ritmo = null))

    @Test fun loQueRedondeariaACeroVaAlCentimo() = assertEquals(listOf("Gastado", "0,40 €"), delMes(40, dia = 1))

    /** Se gastaron 30 € y llegaron 40 por Bizum: los gastos del mes son cero, pero sí se ha gastado. */
    @Test fun siLosCubreElBizumRecibidoLoDice() = assertEquals(listOf("Gastado", "0 €", "El Bizum recibido lo cubre todo"), delMes(0, deCategorias = 3_000))

    @Test fun sinGastosNoSeCompara() = assertEquals(listOf("Gastado", "0 €"), delMes(0))

    /** El año solo se dice si no es el de hoy: «noviembre» en 2026, «noviembre de 2026» después. */
    @Test fun unMesQueYaAcaboDiceCual() =
        assertEquals(listOf("Gastado en ${mesEnFrase(noviembre)}", "1.300 €", "300 € más de lo habitual"), delMes(130_000, dia = 30, cerrado = noviembre))

    @Test fun conLosImportesOcultosNoSaleNingunaCifraEnEuros() = assertEquals(listOf("Gastado", IMPORTE_OCULTO, "30 % más de lo habitual"), delMes(130_000, ocultos = true))

    @Test
    fun loGanadoDiceSiSeGanaOSePierdeYUnaGananciaPequenaNoEsCero() {
        var dichas = emptyList<String>()
        pantalla.setContent {
            dichas = listOf(ganancia(30_000, "30.0"), ganancia(-30_000, "-30.0"), ganancia(0, "0.0"), ganancia(30, "0.0"), ganancia(30_000, null))
        }
        pantalla.waitForIdle()
        // Aquí se escriben con espacios normales: entre la cifra y su unidad va el que no se parte.
        assertEquals(
            listOf("Gana 300 €, un 30,0 %", "Pierde 300 €, un 30,0 %", "Ni gana ni pierde", "Gana 0,30 €, un 0,0 %", "Gana 300 €"),
            dichas.map { it.replace('\u00A0', ' ') },
        )
    }

    @Composable
    private fun ganancia(ganancia: Long, rentabilidad: String?) = textoGanancia(Dinero(ganancia), rentabilidad?.let(::BigDecimal))
}
