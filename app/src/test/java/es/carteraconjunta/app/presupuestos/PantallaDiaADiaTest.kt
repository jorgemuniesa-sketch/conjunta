package es.carteraconjunta.app.presupuestos

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La tarjeta del gasto del día a día con los presupuestos y su pantalla, que dice de dónde sale la cifra y lleva a los
 * movimientos de cada categoría. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaDiaADiaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val mes = YearMonth.from(AppConjunta.hoyMadridFecha())

    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val sql = app.db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, currency, owner, connected_by, balance_cents, status, " +
                "identification_hash, actualizado_en, origen, borrado) VALUES ('casa', 'Banco Inventado', 'ES', 'Cuenta de casa', " +
                "'EUR', 'conjunta', 'p1', 300000, 'activa', 'hash-casa', 1, 'movil-a', 0)",
        )
        listOf("FRUTERIA ALAMO" to -4_000L, "CAFE BREZO" to -1_500L).forEachIndexed { i, (texto, centimos) ->
            sql.execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, source, category, category_source, " +
                    "actualizado_en, origen, borrado) VALUES ('casa', ?, ?, ?, ?, 'banco', ?, 'manual', 1, 'movil-a', 0)",
                arrayOf<Any>("m$i", mes.atDay(1).toString(), centimos, texto, if (i == 0) "supermercado" else "restaurantes"),
            )
        }
        runBlocking { app.presupuestos.guardar(Vista.TOTAL, null, Dinero(20_000), mes, diaADia = true) }
    }

    private fun esperar(texto: String, subcadena: Boolean = false) = pantalla.waitUntil(timeoutMillis = 10_000) {
        pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun laTarjetaSeMideConSuPresupuestoYSeAbre() {
        var abierta = false
        pantalla.setContent { TemaConjunta { TarjetasPresupuesto(app, Vista.TOTAL, mes, alVerDiaADia = { abierta = true }) } }
        esperar("Sin recibos · frente a su presupuesto")
        esperar("55,00\u00A0€ de 200,00\u00A0€")
        esperar("27\u00A0%")
        // El del día a día es un presupuesto: debajo no se dice que no hay ninguno.
        pantalla.waitForIdle()
        assertTrue(pantalla.onAllNodesWithText("No hay presupuestos", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(pantalla.onAllNodesWithText("No habéis puesto ningún presupuesto", substring = true).fetchSemanticsNodes().isEmpty())
        pantalla.onNodeWithText("Gasto del día a día").performClick()
        assertTrue(abierta)
    }

    @Test
    fun laPantallaDiceDeDondeSaleYLlevaACadaCategoria() {
        var volver = 0
        val categorias = mutableListOf<Categoria>()
        pantalla.setContent {
            TemaConjunta {
                PantallaDiaADia(app, Vista.TOTAL, mes, "Análisis", alVolver = { volver++ }, alVerCategoria = { categorias += it })
            }
        }
        esperar("2 movimientos")
        esperar("Presupuesto")
        esperar("Fruteria Alamo")
        esperar("Cafe Brezo")
        pantalla.onNodeWithText("Supermercado").performScrollTo().performClick()
        assertEquals(listOf(Categoria.SUPERMERCADO), categorias)
        pantalla.onNodeWithText("Análisis").performClick()
        assertEquals(1, volver)
    }

    @Test
    fun unMesCerradoSinPresupuestoNoRepiteLoHabitual() {
        // Septiembre ya cerrado, sin presupuesto: la barra va contra lo habitual del mes entero, y «lo habitual a estas
        // alturas» es esa misma cifra. Solo se dice una vez que se ha pasado, y con «101 %», no «100 %».
        val septiembre = YearMonth.of(2026, 9)
        val gasto = es.carteraconjunta.core.presupuestos.GastoDelDiaADia(
            vista = Vista.TOTAL,
            mes = septiembre,
            hoy = septiembre.plusMonths(1).atDay(24),
            gastado = Dinero(149_803),
            recibos = Dinero.CERO,
            cargosDeRecibos = 0,
            habitualHastaHoy = Dinero(148_595),
            habitualDelMes = Dinero(148_595),
            mesesPrevios = 3,
            presupuesto = null,
            diasRestantes = 0,
        )
        pantalla.setContent { TemaConjunta { TarjetaDiaADia(gasto) } }
        // Sin presupuesto no hay límite del que pasarse: se dice frente a qué.
        esperar("12,08\u00A0€ más que lo habitual en un mes")
        assertTrue(pantalla.onAllNodesWithText("Os habéis pasado", substring = true).fetchSemanticsNodes().isEmpty())
        esperar("101\u00A0%")
        assertTrue(pantalla.onAllNodesWithText("a estas alturas", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aMitadDeMesSiDiceComoVaFrenteALoHabitual() {
        val gasto = es.carteraconjunta.core.presupuestos.GastoDelDiaADia(
            vista = Vista.TOTAL,
            mes = mes,
            hoy = mes.atDay(10),
            gastado = Dinero(60_000),
            recibos = Dinero.CERO,
            cargosDeRecibos = 0,
            habitualHastaHoy = Dinero(45_000),
            habitualDelMes = Dinero(148_595),
            mesesPrevios = 3,
            presupuesto = null,
            diasRestantes = mes.lengthOfMonth() - 9,
        )
        pantalla.setContent { TemaConjunta { TarjetaDiaADia(gasto) } }
        esperar("150,00\u00A0€ más que lo habitual a estas alturas (450,00\u00A0€)")
        // La barra va contra lo habitual en un mes, y lo dice: son dos «lo habitual» distintos.
        esperar("Quedan 885,95\u00A0€ hasta lo habitual en un mes", subcadena = true)
    }
}
