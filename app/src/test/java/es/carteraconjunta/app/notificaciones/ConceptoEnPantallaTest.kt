package es.carteraconjunta.app.notificaciones

import android.app.NotificationManager
import android.content.ComponentName
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.TR_ANA
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.TR_LUIS
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.leida
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.sinTexto
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.ZoneId

/**
 * Lo que se ve de las notificaciones fuera de Ajustes: en el detalle de un movimiento, de dónde salió su concepto; en la
 * cuenta de Trade Republic, cuántos quedan sin concepto y, una vez, la propuesta de leerlas. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp")
class ConceptoEnPantallaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val hoy = AppConjunta.hoyMadridFecha()
    private val soporte = SoporteEnMemoria()

    @Before
    fun preparar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        app.servicio(CLAVE_REPO) {
            RepositorioNotificaciones(app.db, AlmacenNotificaciones(soporte), { app.preferencias.yo }, { app.preferencias.origen }, app::ahora)
        }
        runBlocking { DatosNotificaciones.cuentas(app.db) }
    }

    private fun esperar(texto: String) {
        pantalla.waitUntil(timeoutMillis = 10_000) { pantalla.onAllNodesWithText(texto, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun guardar(vararg movimientos: es.carteraconjunta.core.modelo.Movimiento) = runBlocking {
        RepositorioBancos(app.db, { app.preferencias.origen }, app::ahora).guardarMovimientos(movimientos.first().cuentaId, movimientos.toList())
    }

    @Test
    fun elDetalleDiceDeQueNotificacionSalioElConcepto() {
        val cuando = hoy.atTime(13, 42).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        app.notificaciones.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k", cuando, leida("Trade Republic", "Has pagado 12,50 € en MERCADONA"))
        guardar(sinTexto(TR_ANA, "h:pago", hoy.toString(), -1_250))
        runBlocking { app.alCambiarMovimientos() }
        assertEquals("Pago con tarjeta · MERCADONA", runBlocking { app.db.bancos().movimientos(TR_ANA, listOf("h:pago")) }.single().description)

        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Pago con tarjeta · MERCADONA")
        pantalla.onNodeWithText("Pago con tarjeta · MERCADONA").performClick()
        esperar("Según la notificación de Trade Republic del ${Formato.fechaCorta(hoy)}, 13:42")
        // Con su categoría por la palabra del comercio, como cualquier otro.
        esperar("Supermercado")
    }

    @Test
    fun enElDetalleSePoneConUnToqueUnaNotificacionQueNoSeEmparejoSola() {
        // El aviso es de hace ocho días y el movimiento lleva fecha de hoy: solos no se emparejan.
        val cuando = hoy.minusDays(8).atTime(13, 42).atZone(ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        app.notificaciones.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k", cuando, leida("Trade Republic", "Has pagado 12,50 € en MERCADONA"))
        guardar(sinTexto(TR_ANA, "h:pago", hoy.toString(), -1_250))
        runBlocking { app.alCambiarMovimientos() }
        assertEquals("", runBlocking { app.db.bancos().movimientos(TR_ANA, listOf("h:pago")) }.single().description)

        pantalla.setContent { TemaConjunta { PantallaMovimientos(app) } }
        esperar("Sin concepto")
        pantalla.onNodeWithText("Sin concepto").performClick()
        esperar("¿Es de esta notificación?")
        esperar("Pago con tarjeta · MERCADONA")
        pantalla.onNodeWithText("Poner").performClick()
        // Queda como si se hubiera emparejado sola: su concepto, de dónde salió y su categoría.
        esperar("Según la notificación de Trade Republic del ${Formato.fechaCorta(hoy.minusDays(8))}, 13:42")
        esperar("Supermercado")
        assertEquals("Pago con tarjeta · MERCADONA", runBlocking { app.db.bancos().movimientos(TR_ANA, listOf("h:pago")) }.single().description)
        assertTrue(app.notificaciones.capturas.value.entendidas.isEmpty())
        assertTrue(pantalla.onAllNodesWithText("¿Es de esta notificación?").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun laCuentaDiceCuantosQuedanYProponeLeerlasUnaVez() {
        guardar(sinTexto(TR_ANA, "h:1", hoy.toString(), -1_250), sinTexto(TR_ANA, "h:2", hoy.minusDays(3).toString(), -800))
        val cuenta = runBlocking { app.db.bancos().cuenta(TR_ANA) }!!
        pantalla.setContent {
            TemaConjunta {
                val estado = recordarSinConcepto(app, cuenta)
                if (estado != null) AvisoSinConcepto(app, estado)
            }
        }
        esperar("2 movimientos de los últimos 30 días sin concepto")
        esperar("Esta app puede sacarlo de sus notificaciones")
        // «Leer las notificaciones» explica en corto qué lee antes de abrir el ajuste del móvil.
        pantalla.onNodeWithText("Leer las notificaciones").performClick()
        pantalla.onNode(isDialog()).assertExists()
        pantalla.onNodeWithText("Cancelar").performClick()
        // «Ahora no» no vuelve a proponerlo: se queda la línea con un botón pequeño.
        pantalla.onNodeWithText("Ahora no").performClick()
        pantalla.waitUntil(timeoutMillis = 5_000) { pantalla.onAllNodesWithText("Ahora no").fetchSemanticsNodes().isEmpty() }
        assertTrue(app.preferenciasNotificaciones.propuestaCerrada.value)
        esperar("Leer las notificaciones")
    }

    @Test
    fun conLasNotificacionesActivadasOEnLaCuentaDelOtroSoloLoDice() {
        val componente = ComponentName(app, EscuchaNotificaciones::class.java)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationListenerAccessGranted(componente, true)
        guardar(sinTexto(TR_ANA, "h:1", hoy.toString(), -1_250))
        guardar(sinTexto(TR_LUIS, "h:2", hoy.toString(), -900))
        val deAna = runBlocking { app.db.bancos().cuenta(TR_ANA) }!!
        val deLuis = runBlocking { app.db.bancos().cuenta(TR_LUIS) }!!
        pantalla.setContent {
            TemaConjunta {
                androidx.compose.foundation.layout.Column {
                    recordarSinConcepto(app, deAna)?.let { AvisoSinConcepto(app, it) }
                    recordarSinConcepto(app, deLuis)?.let { AvisoSinConcepto(app, it) }
                }
            }
        }
        esperar("Se completan solos con las notificaciones de Trade Republic de este móvil.")
        esperar("Se completan con las notificaciones de Trade Republic del móvil de Luis.")
        assertTrue(pantalla.onAllNodesWithText("Leer las notificaciones").fetchSemanticsNodes().isEmpty())
    }
}
