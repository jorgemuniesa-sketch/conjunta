package es.carteraconjunta.app.objetivos

import androidx.compose.ui.test.junit4.v2.createComposeRule
import es.carteraconjunta.app.ui.inicioEntero
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/**
 * La tarjeta «Vuestro colchón» de Inicio y su pantalla: los meses cubiertos, la meta que se elige y la vuelta a Inicio.
 * Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaColchonTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val mes = YearMonth.from(AppConjunta.hoyMadridFecha())

    /** Ana y Benito, con 3.000 € en la cuenta conjunta y 5.000 € en la de Ana; 1.000 € de gasto en cada uno de los tres últimos meses. */
    @Before
    fun datos() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        // «Vuestro colchón» viene oculto en Inicio: se enseña, como haría quien la quiere ver.
        app.inicioEntero()
        cuenta("casa", "Cuenta de casa", "conjunta", 300_000)
        cuenta("nomina", "Cuenta de Ana", "p1", 500_000)
        listOf("FRUTERIA ALAMO" to 3L, "MERCADO BREZO" to 2L, "TIENDA CEDRO" to 1L).forEach { (texto, hace) ->
            gasto("casa", texto, mes.minusMonths(hace).atDay(3).toString(), -100_000)
        }
    }

    private fun cuenta(id: String, nombre: String, titular: String, saldo: Long) = app.db.openHelper.writableDatabase.execSQL(
        "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
            "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
            "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, ?, " +
            "NULL, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
        arrayOf<Any>(id, nombre, titular, saldo, "hash-$id"),
    )

    private fun gasto(cuenta: String, texto: String, fecha: String, centimos: Long) = app.db.openHelper.writableDatabase.execSQL(
        "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
            "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', 'supermercado', " +
            "'manual', NULL, 1, 'movil-a', 0)",
        arrayOf<Any>(cuenta, "m-$fecha", fecha, centimos, texto),
    )

    private fun esperar(texto: String, subcadena: Boolean = false) = try {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()
        }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        val textos = pantalla.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().flatMap { raiz ->
            fun todos(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
                n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.map { it.text } + n.children.flatMap(::todos)
            todos(raiz)
        }
        throw AssertionError("No sale «$texto». En pantalla: $textos", e)
    }

    private fun pulsar(texto: String) = pantalla.onNodeWithText(texto).performScrollTo().performClick()

    @Test
    fun laTarjetaDiceLosMesesCubiertosYAbreSuPantallaConLaMeta() {
        pantalla.setContent { TemaConjunta { PantallaPanel(app) } }
        // 8.000 € en las cuentas y 1.000 € al mes: 8 meses, más que la meta de fábrica.
        esperar("8 meses")
        esperar("Meta de 6 meses cumplida")
        esperar("1.000,00\u00A0€")

        pulsar("Vuestro colchón")
        esperar("Lo que cuesta vivir un mes")
        esperar("Para 6 meses hacen falta 6.000,00\u00A0€.")
        pulsar("12 meses")
        esperar("Faltan 4.000,00\u00A0€ para 12 meses")
        // La meta va en los ajustes compartidos: viaja al otro móvil.
        assertEquals(12, runBlocking { app.colchon.meta.first { it == 12 } })

        // La vista de Ana no tiene gastos: aún no se sabe lo que le cuesta vivir un mes.
        pulsar("Ana")
        esperar("Aún no se sabe")

        // De vuelta en Inicio, la tarjeta sigue la vista elegida, la de toda la app.
        pulsar("Inicio")
        esperar("Aún no se sabe lo que cuesta vivir un mes: faltan 3 meses completos de movimientos.")
        esperar("En las cuentas hay 5.000,00\u00A0€.")
    }
}
