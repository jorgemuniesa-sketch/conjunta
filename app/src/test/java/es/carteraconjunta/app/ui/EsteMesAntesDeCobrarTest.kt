package es.carteraconjunta.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.movimientos.TarjetaEsteMes
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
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
 * «Este mes» el día 23, antes de cobrar: lo que va de mes sale en negativo, pero la nómina del 28 está por llegar. La
 * tarjeta cuenta con ella (la previsión de «Próximos cargos») y no pinta de rojo lo que solo es que aún no se ha
 * cobrado. Importes inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h1600dp")
class EsteMesAntesDeCobrarTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val hoy = LocalDate.of(2026, 10, 23)
    private val mes = YearMonth.of(2026, 10)

    /** −1.432,78 € de lo que va de mes. */
    private val totales = TotalesMes(mes, Dinero(105_289), Dinero(248_567), Dinero(10_000), emptyMap(), emptyMap())

    private fun previsto(clase: ClasePrevisto, nombre: String, categoria: Categoria, dia: Int, centimos: Long, entra: Boolean) =
        Previsto(clase, "ana", nombre, nombre, categoria, mes.atDay(dia), Dinero(centimos), entra, false, 1, false)

    private val nomina = previsto(ClasePrevisto.INGRESO, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA, 28, 224_000, true)
    private val seguro = previsto(ClasePrevisto.CARGO, "SEGUROS INVENTADOS", Categoria.SEGUROS, 26, 4_500, false)

    private fun prevision(ingresos: List<Previsto>, cargos: List<Previsto> = emptyList()) =
        PrevisionDelMes(Vista.P1, mes, hoy, cargos, ingresos, emptyList(), emptyList(), emptyList(), emptyList())

    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun conLaNominaPorLlegarDiceElAhorroPrevistoYNoLoDaPorMalo() {
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, prevision = prevision(listOf(nomina), listOf(seguro))) } }
        pantalla.waitForIdle()
        // −1.432,78 + 2.240,00 − 45,00 = 762,22 €.
        assertEquals(true, hay("Con la nómina del 28 y los recibos que faltan: +762,22 € previsto"))
        assertEquals(true, hay("Aún falta la nómina"))
        assertEquals(false, hay("Sale más de lo que entra"))
        // Cómo se prevé, plegado detrás de su (i).
        assertEquals(false, hay("El gasto del día a día no se prevé"))
        pantalla.onNodeWithText("Con la nómina del 28", substring = true).performClick()
        pantalla.waitForIdle()
        assertEquals(true, hay("El gasto del día a día no se prevé"))
    }

    @Test
    fun siAunConLoQueEntraSaleMasDeLoQueEntraSiLoDice() {
        val pequeno = previsto(ClasePrevisto.INGRESO, "VENTA INVENTADA", Categoria.OTROS_INGRESOS, 30, 20_000, true)
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, prevision = prevision(listOf(pequeno))) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con el ingreso del 30: -1.232,78 € previsto"))
        assertEquals(true, hay("Sale más de lo que entra"))
    }

    @Test
    fun conVariosIngresosYSinNadaQueEsperarDiceLoJusto() {
        val otra = previsto(ClasePrevisto.INGRESO, "NOMINA OTRA INVENTADA", Categoria.NOMINA, 30, 150_000, true)
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, prevision = prevision(listOf(nomina, otra))) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con las nóminas que faltan: +2.307,22 € previsto"))
        assertEquals(true, hay("Aún faltan las nóminas"))
    }

    @Test
    fun sinIngresosPorLlegarNoHayPrevision() {
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, prevision = prevision(emptyList(), listOf(seguro))) } }
        pantalla.waitForIdle()
        assertEquals(false, hay("previsto"))
        assertEquals(true, hay("Sale más de lo que entra"))
    }

    @Test
    fun conLosImportesOcultosLaPrevisionNoDiceCuanto() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) {
                    TarjetaEsteMes(mes, totales, null, prevision = prevision(listOf(nomina)))
                }
            }
        }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con la nómina del 28: $IMPORTE_OCULTO previsto"))
        assertEquals(false, hay("+794,22"))
    }
}
