package es.carteraconjunta.app.analisis

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.esperarTexto
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * El resumen del año: el año en curso al entrar, los anteriores con datos a elegir, las cifras del año, las barras de
 * cada mes, la media mensual con el mes de más y de menos gasto y las categorías de mayor a menor. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class PantallaResumenAnualTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()
    private val esteAno = hoy.year
    private val anterior = esteAno - 1
    private val categoriasVistas = mutableListOf<Categoria>()
    private val mesesVistos = mutableListOf<YearMonth>()

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, NULL, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
        // El año pasado, desde junio: una nómina cada mes, compras en junio y supermercado en junio y en septiembre.
        (6..12).forEach { mes -> movimiento("n$mes", "$anterior-${"%02d".format(mes)}-28", 100_000, "NOMINA INVENTADA", "nomina") }
        // El primero, en los primeros días de junio: junio es un mes completo.
        movimiento("a1", "$anterior-06-02", -30_000, "TIENDA INVENTADA", "compras")
        movimiento("a2", "$anterior-06-12", -10_000, "SUPER INVENTADO", "supermercado")
        movimiento("a3", "$anterior-09-12", -2_000, "SUPER INVENTADO", "supermercado")
        movimiento("a4", "$anterior-09-13", -5_000, "TRASPASO INVENTADO", "traspaso")
        movimiento("a5", "$anterior-09-14", -7_000, "BROKER INVENTADO", "inversion")
        // Este año, hoy.
        movimiento("h1", hoy.toString(), 150_000, "NOMINA INVENTADA", "nomina")
        movimiento("h2", hoy.toString(), -4_550, "SUPER INVENTADO", "supermercado")
    }

    @Test
    fun alEntrarSeVeElAnoEnCursoConSusCifras() {
        abrir()
        esperar("Lleváis ahorrados 1.455\u00A0€, el 97\u00A0% de los ingresos.")
        esperar("1.500\u00A0€")
        esperar("Mes a mes")
        esperar("Media mensual")
        esperar("En qué se ha ido")
        // Hay datos de dos años: se puede elegir, y el elegido es el de ahora.
        chip(esteAno).assertIsSelected()
        assertEquals(1, pantalla.onAllNodes(hasText(anterior.toString()) and isSelectable()).fetchSemanticsNodes().size)
    }

    @Test
    fun unAnoAnteriorEnteroConSuMediaYSuMesDeMasYDeMenosGasto() {
        abrir()
        esperar("Mes a mes")
        chip(anterior).performClick()

        // Ingresos 7.000, gastos 420 (ni el traspaso ni la inversión), invertido 70.
        esperar("Ahorrasteis 6.580\u00A0€, el 94\u00A0% de los ingresos.")
        esperar("7.000\u00A0€")
        esperar("420\u00A0€")
        esperar("70\u00A0€")
        // De junio a diciembre: siete meses. Junio gastó 400 y septiembre 20; de los cinco a cero, el primero es julio.
        esperar("De 7 meses completos")
        esperar("-60,00\u00A0€")
        esperar("Junio")
        esperar("Julio")
        assertEquals(0, pantalla.onAllNodesWithText("Septiembre").fetchSemanticsNodes().size)
    }

    @Test
    fun siSeGastaMasDeLoIngresadoLoDiceSinHablarDeLosTraspasosQueEntran() {
        // Un seguro de 2.000 € hoy, y 3.000 € que llegan de otra cuenta de la app: entran, pero no son ingresos.
        movimiento("h3", hoy.toString(), -200_000, "SEGURO INVENTADO", "seguros")
        movimiento("h4", hoy.toString(), 300_000, "TRASPASO INVENTADO", "traspaso")
        abrir()
        // 1.500 € de nómina frente a 45,50 + 2.000 € de gastos.
        esperar("Los gastos pasan en 546\u00A0€ a los ingresos.")
    }

    @Test
    fun lasCategoriasVanDeMayorAMenorYTocarUnaLlevaASusMovimientos() {
        abrir()
        esperar("Mes a mes")
        chip(anterior).performClick()
        esperar("Ahorrasteis", subcadena = true)

        val compras = pantalla.onNode(hasText("Compras") and hasClickAction())
        val supermercado = pantalla.onNode(hasText("Supermercado") and hasClickAction())
        esperar("71,4\u00A0%")
        esperar("28,6\u00A0%")
        assertEquals(true, compras.fetchSemanticsNode().positionInRoot.y < supermercado.fetchSemanticsNode().positionInRoot.y)

        supermercado.performScrollTo().performClick()
        assertEquals(listOf(Categoria.SUPERMERCADO), categoriasVistas)
    }

    @Test
    fun tocarUnMesDelGraficoEnsenaSusCifrasYLlevaAEl() {
        abrir()
        esperar("Mes a mes")
        chip(anterior).performClick()
        esperar("Ahorrasteis", subcadena = true)

        // Junio es el sexto de los doce meses del gráfico (el eje de la derecha se lleva una parte del ancho).
        pantalla.onNode(hasContentDescription("Ingresos y gastos de cada mes de $anterior", substring = true))
            .performScrollTo()
            .performTouchInput { click(Offset(width * 5.5f / 12f * 0.88f, height / 2f)) }
        // En lugar del mes de más y el de menos gasto, el mes tocado: lo que entró, lo que salió y lo que quedó.
        esperar("1.000\u00A0€ de ingresos y 400\u00A0€ de gastos")
        esperar("+600,00\u00A0€")

        pantalla.onNode(hasText("+600,00\u00A0€") and hasClickAction()).performClick()
        assertEquals(listOf(YearMonth.of(anterior, 6)), mesesVistos)
    }

    @Test
    fun enUnaVistaSinMovimientosSeDiceYEnOtraSalen() {
        abrir()
        esperar("Lleváis ahorrados", subcadena = true)
        pantalla.onNode(hasText("Ana") and isSelectable()).performClick()
        esperar("Sin movimientos en $esteAno")
        assertEquals(0, pantalla.onAllNodesWithText("Mes a mes").fetchSemanticsNodes().size)
        pantalla.onNode(hasText("Conjunta") and isSelectable()).performClick()
        // La conjunta se llena con traspasos, que no son ingresos: se dice lo gastado, no lo que «queda».
        esperar("De la cuenta conjunta se han gastado 46\u00A0€ en $esteAno.")
    }

    private fun abrir() {
        pantalla.setContent {
            TemaConjunta {
                var ano by remember { mutableIntStateOf(esteAno) }
                PantallaResumenAnual(
                    app = app,
                    vista = vistaElegida(app),
                    ano = ano,
                    volverA = "Análisis",
                    alCambiarVista = { app.preferencias.elegirVista(it) },
                    alElegirAno = { ano = it },
                    alVerCategoria = { categoriasVistas += it },
                    alVerMes = { mesesVistos += it },
                    alVolver = {},
                )
            }
        }
        esperar(esteAno.toString())
    }

    /** El chip de un año. */
    private fun chip(ano: Int) = pantalla.onNode(hasText(ano.toString()) and isSelectable())

    private fun movimiento(id: String, fecha: String, centimos: Long, descripcion: String, categoria: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('conjunta', ?, ?, ?, ?, NULL, 'banco', ?, " +
                "'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, fecha, centimos, descripcion, categoria),
        )
    }

    /** Espera a que haya en pantalla un texto: el resumen se lee de Room y se calcula fuera del hilo principal. */
    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.esperarTexto(texto, subcadena)
}
