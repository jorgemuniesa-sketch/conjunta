package es.carteraconjunta.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import es.carteraconjunta.app.cartera.fraseDeGanancia
import es.carteraconjunta.app.movimientos.fraseDelMes
import es.carteraconjunta.app.movimientos.mesEnFrase
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.RitmoHabitual
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.YearMonth

/**
 * Las frases con las que abren Inicio, el análisis y Cartera, en los casos en los que podrían decir algo que no es verdad:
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

    /** El año solo se dice si no es el de hoy: «noviembre» en 2026, «noviembre de 2026» después. */
    private val noviembreEnFrase = mesEnFrase(noviembre)

    @Composable
    private fun delMes(gastado: Long, dia: Int = 15, vista: Vista = Vista.TOTAL, ritmo: RitmoHabitual? = habitual, cerrado: YearMonth? = null, deCategorias: Long = gastado) =
        fraseDelMes(vista, "Ana", Dinero(gastado), ritmo, dia, cerrado, Dinero(deCategorias))

    @Test
    fun elMesEnCursoDiceLoGastadoYCuantoMasOMenosDeLoHabitual() = comprobar(
        esperada("Lleváis gastados **1.300 €** este mes, **300 € más** de lo habitual.") { delMes(130_000) },
        esperada("Ana lleva gastados **700 €** este mes, **300 € menos** de lo habitual.") { delMes(70_000, vista = Vista.P1) },
        esperada("De la cuenta conjunta se han gastado **1.040 €** este mes, **lo habitual** a estas alturas.") { delMes(104_000, vista = Vista.CONJUNTA) },
        // Los primeros días, y sin meses con los que comparar, no se compara.
        esperada("Lleváis gastados **1.300 €** este mes.") { delMes(130_000, dia = 4) },
        esperada("Lleváis gastados **1.300 €** este mes.") { delMes(130_000, ritmo = null) },
        // Lo que redondearía a cero va al céntimo.
        esperada("Lleváis gastados **0,40 €** este mes.") { delMes(40, dia = 1) },
    )

    @Test
    fun sinGastosLoDiceSalvoSiLosCubreElBizumRecibido() = comprobar(
        esperada("Aún no habéis gastado nada este mes.") { delMes(0) },
        esperada("Ana aún no ha gastado nada este mes.") { delMes(0, vista = Vista.P1) },
        // Se gastaron 30 € y llegaron 40 por Bizum: los gastos del mes son cero, pero sí se ha gastado.
        esperada("Lo recibido por Bizum **cubre todo lo gastado** este mes.") { delMes(0, deCategorias = 3_000) },
        esperada("En $noviembreEnFrase lo recibido por Bizum **cubrió todo lo gastado**.") { delMes(0, cerrado = noviembre, deCategorias = 3_000) },
        esperada("En $noviembreEnFrase no hubo gastos.") { delMes(0, cerrado = noviembre) },
    )

    @Test
    fun unMesQueYaAcaboVaEnPasadoYLaConjuntaNoDiceQueSalioLoQueSeGasto() = comprobar(
        esperada("En $noviembreEnFrase gastasteis **1.300 €**, **300 € más** de lo habitual.") { delMes(130_000, dia = 30, cerrado = noviembre) },
        esperada("En $noviembreEnFrase Ana gastó **1.300 €**.") { delMes(130_000, dia = 30, vista = Vista.P1, ritmo = null, cerrado = noviembre) },
        // De la conjunta sale también lo traspasado y lo invertido: lo gastado se dice gastado.
        esperada("En $noviembreEnFrase se gastaron de la cuenta conjunta **700 €**, **300 € menos** de lo habitual.") {
            delMes(70_000, dia = 30, vista = Vista.CONJUNTA, cerrado = noviembre)
        },
    )

    @Test
    fun conLosImportesOcultosNoSaleNingunaCifraEnEuros() = comprobar(
        esperada("Este mes se gasta un **30 % más** de lo habitual.") { delMes(130_000) },
        esperada("Este mes se gasta un **30 % menos** de lo habitual.") { delMes(70_000) },
        esperada("Este mes se gasta **lo habitual** a estas alturas.") { delMes(100_000) },
        esperada("Los importes están tapados.") { delMes(130_000, dia = 2) },
        esperada("Los importes están tapados.") { delMes(130_000, dia = 30, cerrado = noviembre) },
        ocultos = true,
    )

    @Test
    fun loQueValenLosEtfDiceSiGananOPierdenYUnaGananciaPequenaNoEsCero() = comprobar(
        esperada("Vuestros ETF valen **1.300 €**: **300 € más** de lo invertido, un **30,0 %**.") { ganancia(130_000, 30_000, "30.0") },
        esperada("Vuestros ETF valen **700 €**: **300 € menos** de lo invertido, un **30,0 %**.") { ganancia(70_000, -30_000, "-30.0") },
        esperada("Vuestros ETF valen **1.000 €**, lo mismo que lo invertido.") { ganancia(100_000, 0, "0.0") },
        esperada("Vuestros ETF valen **1.000 €**: **0,30 € más** de lo invertido, un **0,0 %**.") { ganancia(100_030, 30, "0.0") },
        esperada("Vuestros ETF valen **1.300 €**: **300 € más** de lo invertido.") { ganancia(130_000, 30_000, null) },
    )

    @Composable
    private fun ganancia(valor: Long, ganancia: Long, rentabilidad: String?) =
        fraseDeGanancia("Vuestros ETF valen", Dinero(valor), Dinero(ganancia), rentabilidad?.let(::BigDecimal))

    private class Caso(val esperada: String, val frase: @Composable () -> String)

    private fun esperada(texto: String, frase: @Composable () -> String) = Caso(texto, frase)

    private fun comprobar(vararg casos: Caso, ocultos: Boolean = false) {
        var dichas = emptyList<String>()
        pantalla.setContent { CompositionLocalProvider(LocalImportesOcultos provides ocultos) { dichas = casos.map { it.frase() } } }
        pantalla.waitForIdle()
        // Aquí se escriben con espacios normales: entre la cifra y su unidad va el que no se parte.
        assertEquals(casos.map { it.esperada }, dichas.map { it.replace('\u00A0', ' ') })
    }
}
