package es.carteraconjunta.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.destacados.InicioDeVista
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

    private fun deVista(prevision: PrevisionDelMes) = InicioDeVista(Vista.P1, prevision, emptyList(), emptyMap())

    private fun hay(texto: String) = pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun conLaNominaPorLlegarDiceElAhorroPrevistoYNoLoDaPorMalo() {
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(listOf(nomina), listOf(seguro)))) } }
        pantalla.waitForIdle()
        // Sin previsión de gasto, solo el seguro que falta: −1.432,78 + 2.240,00 − 45,00 = 762,22 €.
        assertEquals(true, hay("Con la nómina del 28 y el gasto previsto, el ahorro del mes acabaría en +762\u00A0€."))
        assertEquals(true, hay("Aún falta la nómina"))
        // Es una frase normal; cómo se calcula va plegado detrás de su (i).
        assertEquals(false, hay("No es el saldo previsto de «Próximos cargos»"))
        pantalla.onNodeWithText("Cómo se prevé").performClick()
        pantalla.waitForIdle()
        assertEquals(true, hay("No es el saldo previsto de «Próximos cargos»"))
    }

    @Test
    fun restaLaPrevisionDeGastoAFinDeMesYNoDosVecesElSeguro() {
        // La «Previsión a fin de mes» del presupuesto: 2.800 € de gasto. Faltan 314,33 € (más que el seguro, que va dentro):
        // −1.432,78 + 2.240,00 − 314,33 = 492,89 €, lo que entra en el mes menos lo que se prevé gastar.
        val conGasto = prevision(listOf(nomina), listOf(seguro)).copy(gastoPrevisto = Dinero(280_000))
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(conGasto)) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con la nómina del 28 y el gasto previsto, el ahorro del mes acabaría en +493\u00A0€."))
        assertEquals(true, hay("Aún falta la nómina"))
    }

    @Test
    fun unaNominaQueLlegaConRetrasoDelMesPasadoNoDiceSuDia() {
        // La del 30 de septiembre, aún por llegar a primeros de octubre: «del 30» confundiría.
        val atrasada = nomina.copy(fecha = mes.minusMonths(1).atEndOfMonth(), atrasado = true)
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(listOf(atrasada)))) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con la nómina que falta y el gasto previsto, el ahorro del mes acabaría en +807\u00A0€."))
        assertEquals(false, hay("del 30"))
    }

    @Test
    fun siAunConLoQueEntraSaleMasDeLoQueEntraSiLoDice() {
        val pequeno = previsto(ClasePrevisto.INGRESO, "VENTA INVENTADA", Categoria.OTROS_INGRESOS, 30, 20_000, true)
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(listOf(pequeno)))) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con el ingreso del 30 y el gasto previsto, el ahorro del mes acabaría en -1.233\u00A0€"))
        assertEquals(false, hay("Aún falta"))
    }

    @Test
    fun conVariosIngresosYSinNadaQueEsperarDiceLoJusto() {
        val otra = previsto(ClasePrevisto.INGRESO, "NOMINA OTRA INVENTADA", Categoria.NOMINA, 30, 150_000, true)
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(listOf(nomina, otra)))) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con las nóminas que faltan y el gasto previsto, el ahorro del mes acabaría en +2.307\u00A0€"))
        assertEquals(true, hay("Aún faltan las nóminas"))
    }

    @Test
    fun sinIngresosPorLlegarNoHayPrevision() {
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(emptyList(), listOf(seguro)))) } }
        pantalla.waitForIdle()
        assertEquals(false, hay("previsto"))
        assertEquals(false, hay("Aún falta"))
    }

    @Test
    fun unMesSinGastosDiceCeroSinSigno() {
        val sinGastos = TotalesMes(mes, Dinero(25_289), Dinero.CERO, Dinero(10_000), emptyMap(), emptyMap())
        pantalla.setContent { TemaConjunta { TarjetaEsteMes(mes, sinGastos, null) } }
        pantalla.waitForIdle()
        assertEquals(true, hay("Gastado"))
        assertEquals(true, hay("0\u00A0€"))
        assertEquals(false, hay("-0"))
        assertEquals(true, hay("+253\u00A0€"))
    }

    @Test
    fun conLosImportesOcultosLaPrevisionNoDiceCuanto() {
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides true) {
                    TarjetaEsteMes(mes, totales, null, deLaVista = deVista(prevision(listOf(nomina))))
                }
            }
        }
        pantalla.waitForIdle()
        assertEquals(true, hay("Con la nómina del 28 y el gasto previsto, el ahorro del mes acabaría en $IMPORTE_OCULTO"))
        assertEquals(false, hay("+794"))
    }
}
