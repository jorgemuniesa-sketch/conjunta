package es.carteraconjunta.app.destacados

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.analisis.ListaSuscripciones
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** La pantalla «Recibos y suscripciones» con datos sembrados en Room, su detalle y la entrada desde Inicio. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class PantallaRecibosTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy: LocalDate = AppConjunta.hoyMadridFecha()
    private var n = 0

    @Before
    fun sembrar() {
        cuenta("casa", "conjunta", "Cuenta de casa inventada", 300_000)
        cuenta("ana", "p1", "Cuenta inventada de Ana", 200_000)
        // Una suscripción de cada mes que toca hoy.
        (1L..5L).forEach { movimiento("ana", hoy.minusMonths(it), -1_399, "STREAMFLIX.COM", "suscripciones") }
        // Otra que acaba de subir de 10,99 € a 11,99 €.
        (2L..7L).forEach { movimiento("ana", hoy.minusMonths(it).minusDays(2), -1_099, "MUSICA INVENTADA", "suscripciones") }
        movimiento("ana", hoy.minusMonths(1).minusDays(2), -1_199, "MUSICA INVENTADA", "suscripciones")
        // La cuota del gimnasio, que alguien dirá que no es un recibo.
        (1L..4L).forEach { movimiento("casa", hoy.minusMonths(it), -3_490, "GIMNASIO INVENTADO CUOTA", "otros_gastos") }
        // El seguro del coche, una vez al año.
        movimiento("casa", hoy.minusMonths(24).plusDays(10), -41_260, "SEGURO COCHE INVENTADO", "seguros")
        movimiento("casa", hoy.minusMonths(12).plusDays(10), -45_500, "SEGURO COCHE INVENTADO", "seguros")
        app.preferencias.elegirVista(Vista.TOTAL)
    }

    @Test
    fun laListaVaPorSeccionesConLoQueSumanYLasMarcas() {
        pantalla.setContent { TemaConjunta { PantallaRecibos(app, alVolver = {}) } }
        hay("Recibos y suscripciones")
        hay("Suscripciones")
        hay("Seguros")
        hay("Otros recibos")
        hay("Streamflix.com")
        hay("Musica Inventada")
        hay("Seguro Coche Inventado")
        hay("Gimnasio Inventado Cuota")
        // La subida, marcada; el seguro, cada año y aproximado.
        hay("Sube")
        hay("1 sube de precio")
        hay("≈ 455,00\u00A0€")
        hay("4 recibos")
        // 13,99 + 11,99 + 34,90 + 455,00 / 12 = 98,80 € al mes.
        hay("≈ 98,80\u00A0€")
    }

    @Test
    fun elDetalleDiceDeCuantoACuantoHaSubidoYSusCargos() {
        pantalla.setContent { TemaConjunta { PantallaRecibos(app, alVolver = {}) } }
        pulsar("Musica Inventada")
        hay("Sube de 10,99\u00A0€ a 11,99\u00A0€")
        hay("Cargos")
        hay("7 cargos desde el", subcadena = true)
        // La fecha como en el resto de la app («desde el 11 abr»), no «desde el 11 de abril».
        val subtitulo = pantalla.onAllNodesWithText("7 cargos desde el", substring = true).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString()
        assertTrue(subtitulo, Regex("desde el \\d{1,2}\u00A0(ene|feb|mar|abr|may|jun|jul|ago|sept|oct|nov|dic)").containsMatchIn(subtitulo))
        hay("precio nuevo")
        hay("Cuenta inventada de Ana")
        hay("No es un recibo")
        // Volver lleva a la lista.
        pulsar("Recibos")
        hay("Otros recibos")
    }

    @Test
    fun noEsUnReciboLoApartaYSePuedeDeshacer() {
        var volver = 0
        pantalla.setContent { TemaConjunta { PantallaRecibos(app, alVolver = { volver++ }) } }
        pulsar("Gimnasio Inventado Cuota")
        pulsar("No es un recibo")
        hay("Gimnasio Inventado Cuota ya no cuenta como recibo.")
        hay("No cuentan como recibos (1)")
        noHay("Otros recibos")
        // Va a los dos móviles: queda en los ajustes compartidos.
        assertEquals(1, runBlocking { app.recibosOcultos.claves.first { it.isNotEmpty() } }.size)
        pulsar("Deshacer")
        noHay("No cuentan como recibos (1)")
        hay("Otros recibos")
        assertTrue(runBlocking { app.recibosOcultos.claves.first { it.isEmpty() } }.isEmpty())
        // Y la vuelta arriba lleva a Inicio.
        pulsar("Inicio")
        assertEquals(1, volver)
    }

    @Test
    fun loQueNoEsUnReciboSeVuelveAContarDesdeSuSeccion() {
        pantalla.setContent { TemaConjunta { PantallaRecibos(app, alVolver = {}) } }
        pulsar("Gimnasio Inventado Cuota")
        pulsar("No es un recibo")
        hay("No cuentan como recibos (1)")
        pulsar("Ver")
        pulsar("Volver a contar")
        noHay("No cuentan como recibos (1)")
        hay("Otros recibos")
    }

    @Test
    fun laTarjetaDeProximosCargosLlevaATodosLosRecibos() {
        var abiertos = 0
        pantalla.setContent { TemaConjunta { TarjetaProximosCargos(app, Vista.TOTAL, alVerRecibos = { abiertos++ }) } }
        hay("Próximos cargos")
        pulsar("Ver todos los recibos")
        assertEquals(1, abiertos)
    }

    private fun hay(texto: String, subcadena: Boolean = false) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun noHay(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto).fetchSemanticsNodes().isEmpty() }
    }

    private fun pulsar(texto: String) {
        hay(texto)
        pantalla.onAllNodesWithText(texto).fetchSemanticsNodes()
        runCatching { pantalla.onNodeWithText(texto).performScrollTo() }
        pantalla.onNodeWithText(texto).performClick()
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

    /** El análisis dice lo mismo que esta pantalla: 13,99 + 11,99 + 34,90 + 455,00 / 12 al mes. */
    @Test
    fun laTarjetaDelAnalisisDiceLoMismoQueLaPantallaDeRecibos() {
        pantalla.setContent { TemaConjunta { ListaSuscripciones(app, Vista.TOTAL) } }
        hay("≈ 98,80\u00A0€ al mes · ≈ 1.185,56\u00A0€ al año")
        hay("Gimnasio Inventado Cuota")
        // Marcado como «No es un recibo» (aquí o en el otro móvil), sale también del análisis.
        val gimnasio = runBlocking {
            app.destacados.inicio.first { it != null }!!.getValue(Vista.TOTAL).prevision.recibos.single { it.nombre.startsWith("GIMNASIO") }
        }
        runBlocking { app.recibosOcultos.ocultar(gimnasio) }
        hay("≈ 63,90\u00A0€ al mes · ≈ 766,76\u00A0€ al año")
        noHay("Gimnasio Inventado Cuota")
    }
}
