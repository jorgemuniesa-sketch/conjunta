package es.carteraconjunta.app.notificaciones

import android.app.Notification
import android.os.BadParcelableException
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.hora
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.Capturas
import es.carteraconjunta.core.notificaciones.TipoNotificacion
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El servicio que escucha las notificaciones, con `StatusBarNotification` simuladas: de Trade Republic y de Google Wallet
 * guarda lo justo y pide la pasada de WorkManager; de las demás apps no guarda nada. Textos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EscuchaNotificacionesTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val soporte = SoporteEnMemoria()
    private lateinit var servicio: EscuchaNotificaciones
    private var n = 0

    @Before
    fun preparar() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.servicio(CLAVE_REPO) {
            RepositorioNotificaciones(app.db, AlmacenNotificaciones(soporte), { app.preferencias.yo }, { app.preferencias.origen }, app::ahora)
        }
        servicio = Robolectric.buildService(EscuchaNotificaciones::class.java).create().get()
    }

    /** Con una fecha fija, a los 60 días la limpieza de lo viejo se llevaba lo que la prueba acababa de guardar. */
    private val ayer = LocalDate.now(Fechas.MADRID).minusDays(1)

    private fun configurar() = app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")

    private fun llega(paquete: String, titulo: String?, texto: String?, cuando: String = "${ayer}T13:42", resumen: Boolean = false) {
        val notificacion = Notification.Builder(app, "canal-inventado")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .apply { if (titulo != null) setContentTitle(titulo) }
            .apply { if (texto != null) setContentText(texto) }
            .apply { if (resumen) setGroup("grupo").setGroupSummary(true) }
            .build()
        @Suppress("DEPRECATION")
        val sbn = StatusBarNotification(paquete, paquete, ++n, null, 10_123, 0, 0, notificacion, Process.myUserHandle(), hora(cuando))
        servicio.onNotificationPosted(sbn)
    }

    /** Espera a que el servicio guarde lo que va en segundo plano. */
    private fun guardado(condicion: (Capturas) -> Boolean): Capturas {
        val limite = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < limite) {
            val c = Capturas.deTexto(soporte.texto)
            if (condicion(c)) return c
            Thread.sleep(20)
        }
        return Capturas.deTexto(soporte.texto)
    }

    private fun pasadaPedida(): Boolean =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork(Notificaciones.TRABAJO).get().isNotEmpty()

    @Test
    fun deTradeRepublicGuardaLoJustoYPideLaPasada() {
        configurar()
        llega("de.traderepublic.app", "Trade Republic", "Has pagado 12,50 € en MERCADONA")
        val c = guardado { it.entendidas.isNotEmpty() }
        val una = c.entendidas.single()
        assertEquals(TipoNotificacion.PAGO.id, una.tipo)
        assertEquals(1_250L, una.centimos)
        assertEquals("MERCADONA", una.comercio)
        assertEquals("tr", una.fuente)
        assertEquals(hora("${ayer}T13:42"), c.ultima)
        // Ni el texto ni la clave de Android se guardan tal cual.
        assertTrue(!soporte.texto!!.contains("Has pagado") && !soporte.texto!!.contains("de.traderepublic.app"))
        assertTrue(pasadaPedida())
    }

    @Test
    fun elImporteSeLeeAunqueVengaEnLasLineasDeUnaBandeja() {
        configurar()
        // Una notificación de bandeja: el texto corto no dice nada y el pago va en sus líneas.
        val notificacion = Notification.Builder(app, "canal-inventado")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Trade Republic")
            .setStyle(Notification.InboxStyle().addLine("Has pagado 21,78 € en COMERCIO INVENTADO"))
            .build()
        @Suppress("DEPRECATION")
        val sbn = StatusBarNotification("de.traderepublic.app", "de.traderepublic.app", ++n, null, 10_123, 0, 0, notificacion, Process.myUserHandle(), hora("${ayer}T09:12"))
        servicio.onNotificationPosted(sbn)
        val una = guardado { it.entendidas.isNotEmpty() }.entendidas.single()
        assertEquals(TipoNotificacion.PAGO.id, una.tipo)
        assertEquals(2_178L, una.centimos)
        assertEquals("COMERCIO INVENTADO", una.comercio)
    }

    @Test
    fun deGoogleWalletSoloLaDeUnaTarjetaQueNoEsDeOtroBanco() {
        configurar()
        llega("com.google.android.apps.walletnfcrel", "MERCADONA", "12,50 € con Ibercaja Visa ••1234", "${ayer}T10:00")
        llega("com.google.android.apps.walletnfcrel", "Lidl", "7,99 € con Visa ••4821", "${ayer}T11:00")
        val c = guardado { it.entendidas.isNotEmpty() }
        assertEquals(listOf("Lidl"), c.entendidas.map { it.comercio })
        assertEquals("wallet", c.ultimaFuente)
    }

    @Test
    fun lasDeOtrasAppsYLosResumenesNoSeLeen() {
        configurar()
        llega("com.whatsapp", "Marta", "Te he pagado 12,50 € de la cena")
        llega("es.ibercaja.ibercajaapp", "Ibercaja", "Pago con tarjeta: 12,50 € en MERCADONA")
        llega("de.traderepublic.app", "Trade Republic", "2 nuevos movimientos", resumen = true)
        Thread.sleep(300)
        assertNull(soporte.texto)
        assertTrue(!pasadaPedida())
    }

    @Test
    fun loQueNoSeEntiendeSeQuedaConSuTextoYLosAvisosNo() {
        configurar()
        llega("de.traderepublic.app", "Trade Republic", "Apple ha subido un 5 %: 180,00 €")
        llega("de.traderepublic.app", "Trade Republic", "Movimiento en tu cuenta: 3,00 €")
        val c = guardado { it.sinEntender.isNotEmpty() }
        assertEquals(listOf("Trade Republic · Movimiento en tu cuenta: 3,00 €"), c.sinEntender.map { it.texto })
        assertTrue(c.entendidas.isEmpty())
    }

    @Test
    fun unaNotificacionQueAndroidNoSabeLeerNoCierraLaAppYLasDemasSiguen() {
        configurar()
        // Unos extras que no se pueden deshacer (lo que pasa con un Parcelable de otra app): Android lanza al leerlos.
        val notificacion = Notification.Builder(app, "canal-inventado").setSmallIcon(android.R.drawable.ic_dialog_info).build()
        var deshecha = false
        @Suppress("DEPRECATION")
        val rota = object : StatusBarNotification(
            "de.traderepublic.app", "de.traderepublic.app", ++n, null, 10_123, 0, 0, notificacion, Process.myUserHandle(),
            hora("${ayer}T13:00"),
        ) {
            override fun getNotification(): Notification =
                if (deshecha) throw BadParcelableException("ClassNotFoundException when unmarshalling") else super.getNotification()
        }
        deshecha = true
        servicio.onNotificationPosted(rota)
        llega("de.traderepublic.app", "Trade Republic", "Has pagado 12,50 € en MERCADONA")
        assertEquals(listOf("MERCADONA"), guardado { it.entendidas.isNotEmpty() }.entendidas.map { it.comercio })
    }

    @Test
    fun sinLaAppConfiguradaNoHaceNada() {
        llega("de.traderepublic.app", "Trade Republic", "Has pagado 12,50 € en MERCADONA")
        Thread.sleep(300)
        assertNull(soporte.texto)
        assertTrue(!pasadaPedida())
    }
}
