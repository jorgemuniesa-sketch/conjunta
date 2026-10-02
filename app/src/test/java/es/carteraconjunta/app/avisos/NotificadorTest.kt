package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate

/** Las notificaciones: privadas, con versión pública genérica, y abren la app. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificadorTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notificador = Notificador(app)
    private val gestor = app.getSystemService(NotificationManager::class.java)

    private fun conPermiso() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun sinPermisoNoSePublicaNada() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(notificador.puedeAvisar())
        assertFalse(notificador.prueba())
        assertEquals(0, shadowOf(gestor).allNotifications.size)
    }

    @Test
    fun avisoDePruebaLlegaPorElCanalDeAvisos() {
        conPermiso()
        assertTrue(notificador.prueba())
        val n = shadowOf(gestor).allNotifications.single()
        assertEquals(Notificador.CANAL, n.channelId)
        assertNotNull(gestor.getNotificationChannel(Notificador.CANAL))
    }

    @Test
    fun resumenEsPrivadoYSuVersionPublicaNoLlevaImportes() {
        conPermiso()
        val resumen = ReglasAvisos.resumen(
            LocalDate.parse("2026-09-28")..LocalDate.parse("2026-10-04"),
            Dinero(250_000),
            Dinero(5_550),
        )
        notificador.publicar(listOf(resumen))
        val n = shadowOf(gestor).allNotifications.single()
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val texto = n.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString()
        assertTrue(texto.contains("2.500,00 €"))
        assertTrue(texto.contains("2.444,50 €"))

        val publica = checkNotNull(n.publicVersion)
        val visible = listOf(NotificationCompat.EXTRA_TITLE, NotificationCompat.EXTRA_TEXT, NotificationCompat.EXTRA_BIG_TEXT)
            .joinToString(" ") { publica.extras.getCharSequence(it)?.toString().orEmpty() }
        assertFalse(visible.contains("€"))
        assertFalse(visible.any { it.isDigit() })
    }

    @Test
    fun avisosDeCuentasNoMuestranBancoEnLaPantallaDeBloqueo() {
        conPermiso()
        notificador.publicar(
            listOf(
                Aviso.PermisoCaduca("permiso3:c1:1", "Ibercaja (Cuenta nómina)", 3),
                Aviso.PermisoCaduca("permiso14:c2:1", "Trade Republic (Efectivo)", 12),
                Aviso.CuentaConError("error:c3", "Banco Inventado"),
            ),
        )
        val todas = shadowOf(gestor).allNotifications
        // Una notificación por tipo, con una línea por aviso.
        assertEquals(2, todas.size)
        val permisos = todas.single { it.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString().contains("Ibercaja") }
        assertTrue(permisos.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString().contains("Trade Republic"))
        for (n in todas) {
            assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
            val publica = checkNotNull(n.publicVersion).extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString()
            assertFalse(publica.contains("Ibercaja") || publica.contains("Trade Republic") || publica.contains("Banco"))
        }
    }

    @Test
    fun tocarElAvisoAbreLaAppConUnIntentExplicitoEInmutable() {
        conPermiso()
        notificador.prueba()
        val n = shadowOf(gestor).allNotifications.single()
        val pendiente = shadowOf(n.contentIntent)
        assertTrue(pendiente.isActivity)
        assertEquals(MainActivity::class.java.name, pendiente.savedIntent.component?.className)
        assertTrue(pendiente.flags and android.app.PendingIntent.FLAG_IMMUTABLE != 0)
        assertTrue(n.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun textosDeCadaTipo() {
        val r = listOf(
            notificador.texto(Aviso.PermisoCaduca("k", "Nómina", 1)),
            notificador.texto(Aviso.CuentaCaducada("k", "Nómina")),
            notificador.texto(Aviso.LecturasFallidas("k", 3)),
            notificador.texto(Aviso.SinSincronizar("k", 9)),
        )
        assertEquals("El permiso de Nómina caduca en 1 día. Renuévalo en Inicio, en Cuentas.", r[0])
        assertTrue(r[1].contains("ha caducado"))
        assertTrue(r[2].contains("3 veces"))
        assertTrue(r[3].contains("9 días"))
    }
}
