package es.carteraconjunta.app.destacados

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/**
 * La pantalla «Calendario» con datos sembrados en Room, y cómo se llega a ella desde «Próximos cargos» y desde los
 * recibos. En la cuenta de casa, el alquiler (800 €) llega dentro de tres días y la nómina de Ana dentro de ocho, cada
 * mes. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaCalendarioTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy: LocalDate = AppConjunta.hoyMadridFecha()
    private val alquiler = hoy.plusDays(3)
    private var n = 0

    @Before
    fun preparar() {
        app.preferencias.elegirVista(Vista.CONJUNTA)
    }

    private fun sembrar(saldoCasa: Long) {
        cuenta("casa", "conjunta", "Cuenta de casa inventada", saldoCasa)
        cuenta("ana", "p1", "Cuenta inventada de Ana", 200_000)
        (1L..5L).forEach { movimiento("casa", alquiler.minusMonths(it), -80_000, "RECIBO ALQUILER INVENTADO", "vivienda") }
        (1L..5L).forEach { movimiento("ana", hoy.plusDays(8).minusMonths(it), 200_000, "NOMINA TALLERES INVENTADOS", "nomina") }
    }

    @Test
    fun diceSiLaConjuntaLlegaALaNominaYEnseñaLoDeCadaDia() {
        sembrar(saldoCasa = 100_000)
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("Calendario")
        // 1.000 € menos los 800 del alquiler: llega con 200 €, que es lo más bajo.
        hay("La conjunta llega a la nómina", subcadena = true)
        hay("200,00\u00A0€", subcadena = true)
        // La frase no repite la cifra grande de encima («Al llegar la nómina 200,00 €»).
        assertEquals(0, pantalla.onAllNodesWithText("llega a la nómina", substring = true).fetchSemanticsNodes()
            .count { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { "200,00" in it.text } })
        hay("La nómina llega a Cuenta inventada de Ana, fuera de esta vista.")
        hay("Saldo previsto")
        // El día del alquiler: lo previsto, con su categoría.
        if (YearMonth.from(alquiler) != YearMonth.from(hoy)) pulsar("Mes siguiente")
        pulsarDia(alquiler)
        hay("Previsto")
        hay("Alquiler Inventado")
        hay("-800,00\u00A0€")
    }

    @Test
    fun sinNominaLaCifraGrandeDiceDeQueDiaEs() {
        // Sin nómina en ninguna cuenta, la cifra grande es el saldo del último de los 60 días: lleva su fecha, para que no
        // se lea como lo más bajo de la frase de debajo (que aquí es la misma cifra: tras el segundo alquiler no hay más).
        cuenta("casa", "conjunta", "Cuenta de casa inventada", 1_000_000)
        (1L..5L).forEach { movimiento("casa", alquiler.minusMonths(it), -80_000, "RECIBO ALQUILER INVENTADO", "vivienda") }
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("Calendario")
        hay("Saldo previsto el " + fechaCorta(hoy.plusDays(60), hoy))
        hay("lo más bajo llega", subcadena = true)
        assertEquals(0, pantalla.onAllNodesWithText("Dentro de 60 días").fetchSemanticsNodes().size)
    }

    @Test
    fun losDiasPasadosDicenQueYaLlegoYLosQueVienenQueSonPrevistos() {
        sembrar(saldoCasa = 100_000)
        // Lo que ya llegó este mes (si hoy no es el día 1) y el alquiler que viene.
        val pasado = hoy.withDayOfMonth(1).takeIf { it != hoy }
        if (pasado != null) movimiento("casa", pasado, -2_000, "COMPRA INVENTADA", "supermercado")
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("Calendario")
        hay("Saldo previsto")
        if (pasado != null) casilla(pasado, "Llegó -20,00\u00A0€")
        if (YearMonth.from(alquiler) != YearMonth.from(hoy)) pulsar("Mes siguiente")
        casilla(alquiler, "Previsto -800,00\u00A0€")
    }

    /**
     * La tarjeta del saldo previsto dice el saldo de hoy y, si cae otro día que el de la cifra grande, lo más bajo con su
     * día (decidido por el dueño el 25 de octubre de 2026). La leyenda del mes es decorativa para TalkBack (cada casilla
     * ya dice si llegó o es previsto): se ve en las capturas.
     */
    @Test
    fun laTarjetaDiceElSaldoDeHoyYLoMasBajo() {
        // Sin nómina, 10.000 € en la cuenta de casa: los dos alquileres de los 60 días la dejan en 8.400 € tras el
        // segundo, y así se queda hasta el último día, que es la cifra grande.
        cuenta("casa", "conjunta", "Cuenta de casa inventada", 1_000_000)
        (1L..5L).forEach { movimiento("casa", alquiler.minusMonths(it), -80_000, "RECIBO ALQUILER INVENTADO", "vivienda") }
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("Calendario")
        hay("Saldo previsto el " + fechaCorta(hoy.plusDays(60), hoy))
        // Las filas se leen enteras, cada una de una vez (el día de lo más bajo lo prueba ResumenCalendarioTest).
        fila("Hoy", "10.000,00\u00A0€")
        fila("Lo más bajo", "8.400,00\u00A0€")
    }

    @Test
    fun conNominaLoMasBajoDeOtroDiaSeDiceAunqueSeaLaMismaCifra() {
        // Llega a la nómina con 200 €, que es lo más bajo desde el alquiler, cinco días antes: se dice con su día.
        sembrar(saldoCasa = 100_000)
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("La conjunta llega a la nómina", subcadena = true)
        fila("Hoy", "1.000,00\u00A0€")
        fila("Lo más bajo", fechaCorta(alquiler, hoy), "200,00\u00A0€")
        // Y la frase dice desde qué día no baja de esa cifra.
        val desde = if (YearMonth.from(alquiler) == YearMonth.from(hoy)) "el ${alquiler.dayOfMonth}" else "el " + fechaCorta(alquiler, hoy)
        hay(", sin bajar de esa cifra desde $desde.", subcadena = true)
    }

    /** Una fila de la tarjeta de arriba, con todos sus [textos] en el mismo nodo (lo que lee TalkBack de una vez). */
    private fun fila(vararg textos: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodes(textos.map { androidx.compose.ui.test.hasText(it) }.reduce { a, b -> a and b }, useUnmergedTree = false)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Espera la casilla de [fecha] y comprueba que lo que lee TalkBack lleva [texto]. */
    private fun casilla(fecha: LocalDate, texto: String) {
        val dia = FormatoDestacados.diaDeLaSemana(fecha) + ", " + fecha.dayOfMonth + " de " + FormatoDestacados.mes(YearMonth.from(fecha)).lowercase()
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodes(hasContentDescription(dia, substring = true)).fetchSemanticsNodes().any { n ->
                n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().any { texto in it }
            }
        }
    }

    @Test
    fun siNoLlegaDiceEnCuantoSeQuedaria() {
        sembrar(saldoCasa = 50_000)
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("La conjunta se quedaría en -300,00\u00A0€", subcadena = true)
        hay("cinco días antes de la nómina", subcadena = true)
    }

    @Test
    fun sinNadaQueSeRepitaDiceQueHaceFalta() {
        cuenta("casa", "conjunta", "Cuenta de casa inventada", 100_000)
        pantalla.setContent { TemaConjunta { PantallaCalendario(app, alVolver = {}) } }
        hay("Aún no hay nada previsto")
        hay("Con tres meses de movimientos", subcadena = true)
    }

    @Test
    fun desdeProximosCargosSeAbreElCalendarioYSeVuelveAInicio() {
        sembrar(saldoCasa = 100_000)
        var enInicio = 0
        pantalla.setContent {
            TemaConjunta {
                var recibos by remember { mutableStateOf(false) }
                if (recibos) {
                    PantallaRecibos(app, alVolver = { recibos = false; enInicio++ })
                } else {
                    TarjetaProximosCargos(app, Vista.CONJUNTA, alVerRecibos = { recibos = true })
                }
            }
        }
        hay("Hasta la nómina", subcadena = true)
        pulsar("Ver los próximos 60 días")
        hay("Calendario")
        hay("La conjunta llega a la nómina", subcadena = true)
        pulsar("Inicio")
        assertEquals(1, enInicio)
        // Desde la tarjeta, «Ver todos los recibos» sigue abriendo los recibos.
        pulsar("Ver todos los recibos")
        hay("Recibos y suscripciones")
    }

    @Test
    fun desdeLosRecibosSeAbreElCalendarioYSeVuelveALosRecibos() {
        sembrar(saldoCasa = 100_000)
        pantalla.setContent { TemaConjunta { PantallaRecibos(app, alVolver = {}) } }
        hay("Recibos y suscripciones")
        pulsar("Ver los próximos 60 días")
        hay("La conjunta llega a la nómina", subcadena = true)
        pulsar("Recibos")
        hay("Recibos y suscripciones")
    }

    private fun pulsarDia(fecha: LocalDate) {
        val texto = FormatoDestacados.diaDeLaSemana(fecha) + ", " + fecha.dayOfMonth + " de " + FormatoDestacados.mes(YearMonth.from(fecha)).lowercase()
        val nodo = pantalla.onAllNodes(hasContentDescription(texto, substring = true) and hasClickAction()).onFirst()
        nodo.performScrollTo()
        nodo.performClick()
        pantalla.waitForIdle()
    }

    private fun hay(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun pulsar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) {
            pantalla.onAllNodes(hasClickAction() and (hasContentDescription(texto) or androidx.compose.ui.test.hasText(texto))).fetchSemanticsNodes().isNotEmpty()
        }
        val nodo = pantalla.onAllNodes(hasClickAction() and (hasContentDescription(texto) or androidx.compose.ui.test.hasText(texto))).onFirst()
        runCatching { nodo.performScrollTo() }
        nodo.performClick()
        pantalla.waitForIdle()
    }

    private fun cuenta(id: String, titular: String, nombre: String, saldo: Long) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, ?, NULL, NULL, " +
                "'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, nombre, titular, saldo, "hash-$id"),
        )
    }

    private fun movimiento(cuenta: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String) {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, 'auto', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, "m${n++}", fecha.toString(), centimos, texto, categoria),
        )
    }
}
