package es.carteraconjunta.app.cartera

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.CosteCartera
import es.carteraconjunta.core.inversiones.EtfEnMercado
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.PuntoMercado
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.LocalDate

/**
 * «Cómo va la bolsa» en la pestaña Cartera y en Inicio, con los periodos montados a mano: aquí solo se prueba lo que se
 * pinta (las cuentas, en `MercadoTest` de core). Cifras inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class MercadoPantallaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))
    private val hasta = d("2026-10-02")

    private fun d(texto: String) = LocalDate.parse(texto)
    private fun euros(texto: String) = Dinero.deEuros(texto)

    /** Una línea que acaba en [fin] pasando por [medio], con un punto cada día desde [desde]. */
    private fun serie(desde: LocalDate, medio: String, fin: String) = listOf(
        PuntoMercado(desde, BigDecimal("100.00")),
        PuntoMercado(desde.plusDays(1), BigDecimal(medio)),
        PuntoMercado(hasta, BigDecimal(fin)),
    )

    private val dia = MercadoDePeriodo(
        PeriodoMercado.DIA, d("2026-10-01"), hasta, euros("-48.20"), BigDecimal("-0.31"), euros("15548.00"), Dinero.CERO, false,
        listOf(EtfEnMercado(world.isin, BigDecimal("-0.40"), euros("-50.20")), EtfEnMercado(sp500.isin, BigDecimal("0.05"), euros("2.00"))),
        listOf(PuntoMercado(d("2026-10-01"), BigDecimal("100.00")), PuntoMercado(hasta, BigDecimal("99.69"))),
    )
    private val mes = MercadoDePeriodo(
        PeriodoMercado.MES, d("2026-09-02"), hasta, euros("412.30"), BigDecimal("2.71"), euros("15200.00"), Dinero.CERO, false,
        listOf(EtfEnMercado(world.isin, BigDecimal("3.21"), euros("310.12")), EtfEnMercado(sp500.isin, BigDecimal("1.90"), euros("102.18"))),
        serie(d("2026-09-02"), "101.10", "102.71"),
    )
    private val ano = MercadoDePeriodo(
        PeriodoMercado.ANO_EN_CURSO, d("2025-12-31"), hasta, euros("1830.55"), BigDecimal("12.46"), euros("13100.00"), Dinero.CERO, false,
        listOf(EtfEnMercado(world.isin, BigDecimal("11.02"), euros("1200.55")), EtfEnMercado(sp500.isin, BigDecimal("14.80"), euros("630.00"))),
        serie(d("2025-12-31"), "99.20", "112.46"),
    )

    private fun fila(fondo: Fondo, color: Int, conCompras: Boolean = false) = FilaCartera(
        FilaEtf(
            fondo.isin, fondo.nombre, BigDecimal("10"), euros("8000.00"), euros("7000.00"), euros("1000.00"), BigDecimal("14.29"),
            sinPrecio = false, conCompras = conCompras,
        ),
        fondo,
        BigDecimal("50.0"),
        color,
    )

    private fun cartera(vararg periodos: MercadoDePeriodo, filas: List<FilaCartera> = listOf(fila(world, 0), fila(sp500, 1))) =
        CarteraDeVista(
            cifras = CifrasPanel(
                euros("16000.00"), Dinero.CERO, euros("16000.00"), euros("14000.00"), euros("2000.00"), BigDecimal("14.29"),
                filas.map { it.etf }, Dinero.CERO, conCartera = true, fechaPrecios = hasta,
            ),
            filas = filas,
            sinPosicion = emptyList(),
            coste = CosteCartera(emptyList(), Dinero.CERO, null, emptyList()),
            aportacionSemanal = Dinero.CERO,
            planesActivos = 0,
            evolucion = emptyList(),
            mercado = periodos.associateBy { it.periodo },
        )

    private fun enCartera(cartera: CarteraDeVista, nombreVista: String = "Ana") =
        pantalla.setContent { TemaConjunta { ComoVaLaBolsa(cartera, nombreVista) } }

    private fun hay(texto: String, subcadena: Boolean = false) =
        pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().size

    /** Lo que se le lee a quien no ve la pantalla, de todos los nodos. */
    private fun voces(): List<String> {
        fun recoger(nodo: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            nodo.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + nodo.children.flatMap(::recoger)
        return recoger(pantalla.onRoot().fetchSemanticsNode())
    }

    // ---- La tarjeta de la pestaña Cartera ----

    @Test
    fun seAbreConElMesYSusCifras() {
        enCartera(cartera(dia, mes, ano))

        pantalla.onNodeWithText("Cómo va la bolsa").assertExists()
        pantalla.onNodeWithText("Los ETF de Ana, sin contar lo aportado").assertExists()
        pantalla.onNode(hasText("Mes") and hasClickAction()).assertIsSelected()
        pantalla.onNodeWithText("Del 2\u00A0sept al 2\u00A0oct").assertExists()
        pantalla.onNodeWithText("+412,30\u00A0€").assertExists()
        pantalla.onNodeWithText("+2,71\u00A0%").assertExists()
        pantalla.onNodeWithText("Al empezar, la cartera valía 15.200,00\u00A0€.").assertExists()
        // Cada ETF, con lo que ha supuesto en euros y lo que ha cambiado su precio.
        pantalla.onNodeWithText("MSCI World inventado").assertExists()
        pantalla.onNodeWithText("+310,12\u00A0€").assertExists()
        pantalla.onNodeWithText("Su precio: +3,21\u00A0%").assertExists()
        pantalla.onNodeWithText("S&P 500 inventado").assertExists()
        pantalla.onNodeWithText("+102,18\u00A0€").assertExists()
        pantalla.onNodeWithText("Su precio: +1,90\u00A0%").assertExists()
        pantalla.onNodeWithText("Con los precios de cierre de la bolsa hasta el 2\u00A0oct.", substring = true).assertExists()
        // Solo salen los periodos que se pueden contar.
        assertEquals(0, hay("Semana"))
        assertEquals(0, hay("12 meses"))
        // Sin aportaciones ni recorte no se dice nada de ellos.
        assertEquals(0, hay("se han aportado", subcadena = true))
        assertEquals(0, hay("La cuenta empieza", subcadena = true))
    }

    @Test
    fun cambiarDePeriodoCambiaLasCifras() {
        enCartera(cartera(dia, mes, ano))

        pantalla.onNode(hasText("Día") and hasClickAction()).performClick()
        pantalla.onNode(hasText("Día") and hasClickAction()).assertIsSelected()
        pantalla.onNodeWithText("Viernes, 2 de octubre, frente al cierre del 1 de octubre").assertExists()
        pantalla.onNodeWithText("-48,20\u00A0€").assertExists()
        pantalla.onNodeWithText("-0,31\u00A0%").assertExists()
        pantalla.onNodeWithText("-50,20\u00A0€").assertExists()
        pantalla.onNodeWithText("Su precio: -0,40\u00A0%").assertExists()
        assertEquals(0, hay("+412,30\u00A0€"))

        pantalla.onNode(hasText("Este año") and hasClickAction()).performClick()
        pantalla.onNodeWithText("Del 31\u00A0dic 2025 al 2\u00A0oct 2026").assertExists()
        pantalla.onNodeWithText("+1.830,55\u00A0€").assertExists()
        pantalla.onNodeWithText("+12,46\u00A0%").assertExists()
        assertEquals(0, hay("-48,20\u00A0€"))
    }

    @Test
    fun sinElMesSeAbreConElMasLargoQueNoSeaTodo() {
        val todo = ano.copy(periodo = PeriodoMercado.TODO, ganancia = euros("2100.00"))
        enCartera(cartera(dia, ano, todo))

        pantalla.onNode(hasText("Este año") and hasClickAction()).assertIsSelected()
        pantalla.onNodeWithText("+1.830,55\u00A0€").assertExists()
    }

    @Test
    fun siLaCarteraEmpiezaDespuesLoDiceClaro() {
        val recortado = ano.copy(desde = d("2026-02-06"), recortado = true)
        enCartera(cartera(dia, recortado))

        pantalla.onNodeWithText("Del 6\u00A0feb al 2\u00A0oct").assertExists()
        pantalla.onNodeWithText("La cuenta empieza el 6\u00A0feb: antes no había participaciones en esta cartera.").assertExists()
        // El precio de cada ETF sí se mide en el periodo entero, y se dice.
        pantalla.onNodeWithText("Su precio en el periodo entero: +11,02\u00A0%").assertExists()
    }

    @Test
    fun loAportadoSeDiceAparteYNoEsGanancia() {
        enCartera(cartera(mes.copy(aportado = euros("200.00"))))

        pantalla.onNodeWithText("En ese tiempo se han aportado 200,00\u00A0€, que no cuentan como ganancia.").assertExists()
        pantalla.onNodeWithText("+412,30\u00A0€").assertExists()
    }

    @Test
    fun elSavebackSeDiceAparteDeLoVuestro() {
        // 145 € entraron en la cartera: 130 € vuestros y 15 € que regaló Trade Republic.
        enCartera(cartera(mes.copy(aportado = euros("145.00"), regalado = euros("15.00"))))

        pantalla.onNodeWithText("En ese tiempo se han aportado 130,00 €, que no cuentan como ganancia.").assertExists()
        pantalla.onNodeWithText("Trade Republic ha regalado 15,00 € de Saveback, que tampoco es cosa del mercado.").assertExists()
    }

    @Test
    fun conVentasQuePasanDeLoCompradoSeDiceLoQueHaVuelto() {
        // Se vendieron 1.099 € y se compraron 240 €: antes no se decía nada y las cifras no cuadraban con el valor de hoy.
        enCartera(cartera(mes.copy(aportado = euros("-859.00"))))

        pantalla.onNodeWithText("En ese tiempo ha vuelto de la cartera 859,00 € más de lo aportado, que no cuenta como pérdida.").assertExists()
        assertEquals(0, hay("se han aportado", subcadena = true))
    }

    @Test
    fun unEtfSinPreciosTanAtrasSaleConRaya() {
        val sinVariacion = mes.copy(etfs = listOf(EtfEnMercado(world.isin, null, euros("412.30"))))
        enCartera(cartera(sinVariacion))

        pantalla.onNodeWithText("Su precio: —").assertExists()
        assertTrue(voces().any { it == "MSCI World inventado: no hay precios tan atrás; la posición gana 412,30\u00A0€." })
    }

    @Test
    fun unEtfQueYaNoEstaEnLaCarteraSaleConSuIsin() {
        // El S&P 500 tuvo participaciones en el periodo, pero ya no tiene fila en la cartera.
        enCartera(cartera(mes, filas = listOf(fila(world, 0))))

        pantalla.onNodeWithText("MSCI World inventado").assertExists()
        pantalla.onNodeWithText(sp500.isin).assertExists()
    }

    @Test
    fun conComprasDeducidasLasCifrasNoLlevanNingunaMarca() {
        // Las compras de los planes cuentan con el cierre de su día: son las cifras, sin «≈» ni «estimado».
        enCartera(cartera(mes, filas = listOf(fila(world, 0, conCompras = true), fila(sp500, 1))))

        pantalla.onNodeWithText("+102,18\u00A0€").assertExists()
        assertEquals(0, hay("≈", subcadena = true))
        assertTrue(voces().none { it.contains("estimad", ignoreCase = true) })
    }

    @Test
    fun enElTotalSeHablaDeLosDos() {
        enCartera(cartera(mes), nombreVista = "Total")

        pantalla.onNodeWithText("Vuestros ETF, sin contar lo aportado").assertExists()
    }

    @Test
    fun elCeroNoSubeNiBaja() {
        val quieto = mes.copy(ganancia = Dinero.CERO, rentabilidad = BigDecimal("0.00"), etfs = listOf(EtfEnMercado(world.isin, BigDecimal("0.00"), Dinero.CERO)))
        enCartera(cartera(quieto))

        assertEquals(2, hay("0,00\u00A0€"))
        pantalla.onNodeWithText("0,00\u00A0%").assertExists()
        assertTrue(voces().any { it == "Del 2 de septiembre al 2 de octubre: la cartera no cambia y ni gana ni pierde." })
    }

    @Test
    fun cadaCifraSeDiceConPalabrasYNoSoloConColor() {
        enCartera(cartera(dia, mes))

        val voces = voces()
        assertTrue(voces.toString(), "Del 2 de septiembre al 2 de octubre: la cartera sube un 2,71\u00A0% y gana 412,30\u00A0€." in voces)
        assertTrue(voces.toString(), "MSCI World inventado: su precio sube un 3,21\u00A0%; la posición gana 310,12\u00A0€." in voces)
        // La línea del periodo también se cuenta.
        assertTrue(voces.toString(), voces.any { it.startsWith("Línea de la cartera en el periodo") && "acaba en +2,71\u00A0%." in it })

        pantalla.onNode(hasText("Día") and hasClickAction()).performClick()
        assertTrue(voces().toString(), "MSCI World inventado: su precio baja un 0,40\u00A0%; la posición pierde 50,20\u00A0€." in voces())
        // Con dos puntos no hay línea que enseñar.
        assertEquals(0, voces().count { it.startsWith("Línea de la cartera") })
    }

    @Test
    fun tocarLaLineaDiceComoIbaUnDia() {
        enCartera(cartera(mes))
        assertEquals(0, hay("3\u00A0sept: +1,10\u00A0%"))

        // Los puntos son del 2 y el 3 de septiembre y del 2 de octubre: cerca del principio, el más cercano es el 3.
        val linea = pantalla.onNode(hasContentDescription("Línea de la cartera", substring = true))
        linea.performTouchInput { click(Offset(width * 0.2f, height / 2f)) }
        pantalla.onNodeWithText("3\u00A0sept: +1,10\u00A0%").assertExists()
        // Tocar otra vez el mismo día lo suelta.
        linea.performTouchInput { click(Offset(width * 0.2f, height / 2f)) }
        assertEquals(0, hay("3\u00A0sept: +1,10\u00A0%"))
    }

    @Test
    fun enElDiaSeDiceLoQueValiaAlCierreAnterior() {
        enCartera(cartera(dia))

        pantalla.onNodeWithText("Al cierre anterior, la cartera valía 15.548,00\u00A0€.").assertExists()
    }

    @Test
    fun sinNadaQueContarNoPintaNada() {
        enCartera(cartera())

        assertEquals(0, hay("Cómo va la bolsa"))
        assertEquals(0, pantalla.onRoot().fetchSemanticsNode().children.size)
    }

    // ---- La tarjeta de Inicio ----

    private fun enInicio(mercado: Map<PeriodoMercado, MercadoDePeriodo>, alAbrir: (() -> Unit)? = null) =
        pantalla.setContent { TemaConjunta { TarjetaMercado(mercado, "Total", alAbrir = alAbrir) } }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun elPeriodoElegidoQuedaALaVistaEnSuFila() {
        // Siete periodos no caben a lo ancho: el recordado en este móvil, al final («Todo»), quedaba fuera, a la derecha
        // de la fila, al abrir la pantalla.
        androidx.test.core.app.ApplicationProvider.getApplicationContext<es.carteraconjunta.app.AppConjunta>()
            .preferencias.guardarPeriodo(es.carteraconjunta.app.ui.graficos.Graficas.MERCADO, PeriodoMercado.TODO.name)
        val periodos = PeriodoMercado.entries.map { p -> if (p == PeriodoMercado.DIA) dia else mes.copy(periodo = p) }
        enCartera(cartera(*periodos.toTypedArray()))
        pantalla.waitForIdle()
        val ancho = pantalla.onRoot().fetchSemanticsNode().size.width
        val chip = pantalla.onNode(hasText("Todo") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        // Fuera de la fila, recortado, sus límites quedan vacíos: tiene que verse entero.
        assertTrue("«Todo» se ve en $chip de $ancho", chip.width > 0f && chip.left >= 0f && chip.right <= ancho)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun enInicioLaFechaDeCadaBaldosaSeLeeEntera() {
        // Tres baldosas a lo ancho: «desde el 31 dic 2025» no cabe en una línea, y con una sola se cortaba en «desde el
        // 31». Ahora baja a una segunda: mide más que la fecha del último día, del mismo estilo y en una línea. Con la
        // letra de verdad (NATIVE): la de por defecto de Robolectric no mide el texto.
        enInicio(listOf(dia, mes, ano).associateBy { it.periodo })
        fun alto(texto: String) = pantalla.onNodeWithText(texto, useUnmergedTree = true).fetchSemanticsNode().size.height
        val unaLinea = alto("vie 2\u00A0oct")
        assertTrue("${alto("desde el 31\u00A0dic 2025")} frente a $unaLinea", alto("desde el 31\u00A0dic 2025") > unaLinea * 3 / 2)
    }

    @Test
    fun inicioEnsenaElUltimoDiaElMesYElAno() {
        enInicio(listOf(dia, mes, ano, ano.copy(periodo = PeriodoMercado.TODO, rentabilidad = BigDecimal("31.00"))).associateBy { it.periodo })

        pantalla.onNodeWithText("Cómo va la bolsa").assertExists()
        // El mismo subtítulo que la tarjeta de Cartera: es la misma cosa.
        pantalla.onNodeWithText("Vuestros ETF, sin contar lo aportado").assertExists()
        pantalla.onNodeWithText("Último día").assertExists()
        pantalla.onNodeWithText("vie 2\u00A0oct").assertExists()
        pantalla.onNodeWithText("-0,31\u00A0%").assertExists()
        pantalla.onNodeWithText("-48,20\u00A0€").assertExists()
        pantalla.onNodeWithText("Un mes").assertExists()
        pantalla.onNodeWithText("desde el 2\u00A0sept").assertExists()
        pantalla.onNodeWithText("+2,71\u00A0%").assertExists()
        pantalla.onNodeWithText("+412,30\u00A0€").assertExists()
        pantalla.onNodeWithText("Este año").assertExists()
        pantalla.onNodeWithText("desde el 31\u00A0dic 2025").assertExists()
        pantalla.onNodeWithText("+12,46\u00A0%").assertExists()
        pantalla.onNodeWithText("+1.830,55\u00A0€").assertExists()
        // Los demás periodos son de la pestaña Cartera.
        assertEquals(0, hay("+31,00\u00A0%"))
        assertTrue(voces().toString(), "Último día, vie 2\u00A0oct: baja un 0,31\u00A0% y pierde 48,20\u00A0€." in voces())
        assertTrue(voces().toString(), "Un mes, desde el 2\u00A0sept: sube un 2,71\u00A0% y gana 412,30\u00A0€." in voces())
    }

    @Test
    fun siFaltaUnPeriodoSuCeldaNoSale() {
        enInicio(mapOf(PeriodoMercado.DIA to dia, PeriodoMercado.SEMANA to mes.copy(periodo = PeriodoMercado.SEMANA)))

        pantalla.onNodeWithText("Último día").assertExists()
        assertEquals(0, hay("Un mes"))
        assertEquals(0, hay("Este año"))
    }

    @Test
    fun conLosImportesOcultosSeQuedanLosPorcentajes() {
        var ocultos by mutableStateOf(false)
        pantalla.setContent {
            TemaConjunta {
                CompositionLocalProvider(LocalImportesOcultos provides ocultos) { TarjetaMercado(listOf(dia, mes, ano).associateBy { it.periodo }, "Total") }
            }
        }
        pantalla.onNodeWithText("+412,30\u00A0€").assertExists()

        pantalla.runOnIdle { ocultos = true }
        pantalla.waitForIdle()
        assertEquals(3, hay("••••"))
        assertEquals(0, hay("€", subcadena = true))
        listOf("-0,31\u00A0%", "+2,71\u00A0%", "+12,46\u00A0%").forEach { pantalla.onNodeWithText(it).assertExists() }
        // Tampoco se le leen a quien no ve la pantalla.
        assertEquals(0, voces().count { "€" in it })
        assertTrue(voces().toString(), "Un mes, desde el 2\u00A0sept: sube un 2,71\u00A0%. El importe está oculto." in voces())
    }

    @Test
    fun tocarLaTarjetaDeInicioAbreLaCartera() {
        var abiertas = 0
        enInicio(mapOf(PeriodoMercado.DIA to dia, PeriodoMercado.MES to mes)) { abiertas++ }

        pantalla.onNodeWithText("Cómo va la bolsa").performClick()
        assertEquals(1, abiertas)
        pantalla.onNode(hasContentDescription("Un mes", substring = true)).performClick()
        assertEquals(2, abiertas)
    }

    @Test
    fun sinNingunoDeSusPeriodosInicioNoPintaNada() {
        enInicio(mapOf(PeriodoMercado.SEMANA to mes.copy(periodo = PeriodoMercado.SEMANA), PeriodoMercado.TODO to ano.copy(periodo = PeriodoMercado.TODO)))

        assertEquals(0, hay("Cómo va la bolsa"))
        assertEquals(0, pantalla.onRoot().fetchSemanticsNode().children.size)
    }

    @Test
    fun conElMapaVacioInicioNoPintaNada() {
        enInicio(emptyMap())

        assertEquals(0, pantalla.onRoot().fetchSemanticsNode().children.size)
    }
}
