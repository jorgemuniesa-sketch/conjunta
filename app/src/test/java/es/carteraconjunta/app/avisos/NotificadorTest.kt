package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import es.carteraconjunta.app.escritorio.DestinoWidget
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.Atasco
import es.carteraconjunta.core.banco.MotivoLectura
import es.carteraconjunta.core.pantallas.PestanaEntrada
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Las notificaciones: discretas con el móvil bloqueado salvo que se encienda el ajuste, se retiran al resolverse lo
 * avisado y abren la app. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificadorTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val notificador = Notificador(app)
    private val gestor = app.getSystemService(NotificationManager::class.java)

    private fun conPermiso() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun textoGrande(n: Notification) = n.extras.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT).toString()

    private val avisosDeCuentas: List<Aviso> = listOf(
        Aviso.PermisoCaduca("permiso3:c1:1", "Ibercaja (Cuenta nómina)", 3),
        Aviso.PermisoCaduca("permiso14:c2:1", "Trade Republic (Efectivo)", 12),
        Aviso.CuentaConError("error:c3", "Banco Inventado"),
    )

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
        assertTrue(texto.contains("2.500,00\u00A0€"))
        assertTrue(texto.contains("2.444,50\u00A0€"))

        val publica = checkNotNull(n.publicVersion)
        val visible = listOf(NotificationCompat.EXTRA_TITLE, NotificationCompat.EXTRA_TEXT, NotificationCompat.EXTRA_BIG_TEXT)
            .joinToString(" ") { publica.extras.getCharSequence(it)?.toString().orEmpty() }
        assertFalse(visible.contains("€"))
        assertFalse(visible.any { it.isDigit() })
    }

    @Test
    fun avisosDeCuentasNoMuestranBancoEnLaPantallaDeBloqueo() {
        conPermiso()
        assertFalse(Preferencias(app).avisosConDetalle)
        notificador.publicar(avisosDeCuentas)
        val todas = shadowOf(gestor).allNotifications
        // Una notificación por tipo, con una línea por aviso.
        assertEquals(2, todas.size)
        val permisos = todas.single { textoGrande(it).contains("Ibercaja") }
        assertTrue(textoGrande(permisos).contains("Trade Republic"))
        for (n in todas) {
            assertEquals(Notificador.CANAL, n.channelId)
            assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
            // Con el móvil bloqueado: «Cartera conjunta: tienes un aviso», y nada más.
            val publica = checkNotNull(n.publicVersion).extras
            assertEquals("Cartera conjunta", publica.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
            assertEquals("Hay un aviso nuevo", publica.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
            assertNull(publica.getCharSequence(NotificationCompat.EXTRA_BIG_TEXT))
        }
        // El canal obliga a ocultar el detalle aunque el móvil enseñe el contenido de las demás notificaciones.
        assertEquals(Notification.VISIBILITY_PRIVATE, gestor.getNotificationChannel(Notificador.CANAL).lockscreenVisibility)
        assertNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))
    }

    @Test
    fun conElAjusteEncendidoLosAvisosSeVenEnterosConElMovilBloqueado() {
        conPermiso()
        Preferencias(app).avisosConDetalle = true
        notificador.publicar(avisosDeCuentas)
        val todas = shadowOf(gestor).allNotifications
        assertEquals(2, todas.size)
        for (n in todas) {
            assertEquals(Notificador.CANAL_DETALLE, n.channelId)
            assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
            assertNull(n.publicVersion)
        }
        val permisos = todas.single { textoGrande(it).contains("Ibercaja") }
        assertTrue(textoGrande(permisos).contains("Trade Republic"))
        assertEquals(Notification.VISIBILITY_PUBLIC, gestor.getNotificationChannel(Notificador.CANAL_DETALLE).lockscreenVisibility)
    }

    @Test
    fun alApagarElAjusteSeQuitaElCanalConDetalleYLosAvisosVuelvenASerDiscretos() {
        conPermiso()
        Preferencias(app).avisosConDetalle = true
        notificador.crearCanal()
        assertNotNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))

        Preferencias(app).avisosConDetalle = false
        notificador.crearCanal()
        assertNull(gestor.getNotificationChannel(Notificador.CANAL_DETALLE))
        assertNotNull(gestor.getNotificationChannel(Notificador.CANAL))
        val n = notificador.construir("Cuenta sin leer", "Banco Inventado da error al leerse.")
        assertEquals(Notificador.CANAL, n.channelId)
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertNotNull(n.publicVersion)
    }

    @Test
    fun retirarQuitaSoloLaNotificacionDeSuTipo() {
        conPermiso()
        notificador.publicar(avisosDeCuentas)
        assertEquals(2, shadowOf(gestor).allNotifications.size)

        // El permiso se renovó: su notificación se va; la de la cuenta con error sigue.
        notificador.retirar(listOf(TipoAviso.PERMISO, TipoAviso.SINCRONIZAR))
        val queda = shadowOf(gestor).allNotifications.single()
        assertTrue(textoGrande(queda).contains("Banco Inventado"))
        notificador.retirar(listOf(TipoAviso.CUENTA))
        assertEquals(0, shadowOf(gestor).allNotifications.size)
    }

    @Test
    fun unAvisoNuevoSuenaAunqueSustituyaAOtroDelMismoTipo() {
        conPermiso()
        notificador.publicar(listOf(Aviso.PermisoCaduca("permiso14:c1:1", "Nómina", 14)))
        notificador.publicar(listOf(Aviso.PermisoCaduca("permiso3:c1:1", "Nómina", 3)))
        val n = shadowOf(gestor).allNotifications.single()
        assertTrue(textoGrande(n).contains("3 días"))
        assertEquals(0, n.flags and Notification.FLAG_ONLY_ALERT_ONCE)
    }

    @Test
    fun conLaCategoriaDeAvisosBloqueadaEnElMovilNoSeDaNadaPorPublicado() {
        conPermiso()
        // Como si el usuario hubiera bloqueado la categoría en los ajustes del móvil: la app no puede desbloquearla.
        gestor.createNotificationChannel(NotificationChannel(Notificador.CANAL, "Avisos", NotificationManager.IMPORTANCE_NONE))
        assertFalse(notificador.puedeAvisar())
        assertFalse(notificador.prueba())
        assertEquals(0, shadowOf(gestor).allNotifications.size)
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
            notificador.texto(Aviso.CuentaConError("k", "Nómina")),
        )
        assertEquals("El permiso de Nómina caduca en 1 día. Tocad la cuenta en Inicio y pulsad Reconectar.", r[0])
        assertTrue(r[1].contains("ha caducado"))
        assertTrue(r[2].contains("3 veces"))
        assertTrue(r[3].contains("9 días"))
        // Los avisos de cuentas dicen dónde se arregla: la cuenta se abre tocándola en Inicio y ahí está «Reconectar».
        for (deCuenta in listOf(r[0], r[1])) assertTrue(deCuenta, deCuenta.endsWith("Tocad la cuenta en Inicio y pulsad Reconectar."))
        // La que da error dice ahí mismo por qué (la clave o la aplicación de Enable Banking) antes de reconectar.
        assertEquals("Nómina da error al leerse. Tocad la cuenta en Inicio para ver por qué y reconectarla.", r[4])
        for (deCuenta in listOf(r[0], r[1], r[4])) assertFalse(deCuenta, deCuenta.contains("Gestionar"))
        // La app habla de tú, también en el aviso que es cosa de los dos.
        assertTrue(r[3].contains("Abrid la app en los dos"))
        assertFalse(r[3].contains("Conectad") || r[3].contains("usad"))
    }

    @Test
    fun enElMovilDeQuienNoConectoLaCuentaDiceQuienTieneQueRenovarla() {
        assertEquals(
            "El permiso de Casa caduca en 3 días. Luis tiene que renovarlo en su móvil.",
            notificador.texto(Aviso.PermisoCaduca("k", "Casa", 3, renueva = "Luis")),
        )
        assertEquals(
            "El permiso de Casa ha caducado. Luis tiene que renovarlo en su móvil.",
            notificador.texto(Aviso.CuentaCaducada("k", "Casa", renueva = "Luis")),
        )
    }

    @Test
    fun lasLecturasFallidasDicenPorQueEnPalabras() {
        assertEquals(
            "La lectura de los bancos ha fallado 2 veces seguidas. Casa ···9999: El banco no dejaba leer más por ahora. " +
                "Se vuelve a intentar en la lectura siguiente.",
            notificador.texto(Aviso.LecturasFallidas("k", 2, MotivoLectura.LIMITE_BANCO, "Casa ···9999")),
        )
        assertEquals(
            "La lectura de los bancos ha fallado 3 veces seguidas. Falta en Ajustes la clave de Enable Banking de quien conectó la cuenta.",
            notificador.texto(Aviso.LecturasFallidas("k", 3, MotivoLectura.FALTA_CLAVE)),
        )
        // Un motivo que esta versión no sabe decir: lo de siempre.
        assertTrue(notificador.texto(Aviso.LecturasFallidas("k", 2, MotivoLectura.OTRO)).endsWith("Abrid la app para reintentarlo."))
    }

    @Test
    fun losDelEstadoDeLosMovilesDicenQuéHacerYQuién() {
        assertEquals(
            "El móvil de Luis tiene una versión anterior (la 1.0.40): que instale la última. Hasta entonces no os pasáis los cambios.",
            notificador.texto(Aviso.SincronizacionAtascada("k", Atasco.VERSION, "Luis", "1.0.40", 1)),
        )
        assertEquals(
            "Este móvil tiene una versión anterior a la del móvil de Luis (la 1.0.43): instalad la última. Hasta entonces no os pasáis los cambios.",
            notificador.texto(Aviso.SincronizacionAtascada("k", Atasco.VERSION, "Luis", "1.0.43", -1)),
        )
        assertEquals(
            "El móvil de Luis tiene otra versión de la app: instalad la última en los dos. Hasta entonces no os pasáis los cambios.",
            notificador.texto(Aviso.SincronizacionAtascada("k", Atasco.VERSION, "Luis")),
        )
        assertTrue(notificador.texto(Aviso.SincronizacionAtascada("k", Atasco.RELOJ, "Luis")).contains("la hora automáticas en los dos"))
        assertEquals(
            "Casa lleva 3 días sin leerse. La conectó Luis: que abra la app en su móvil con internet.",
            notificador.texto(Aviso.CuentaSinLeer("k", "Casa", 3, "Luis")),
        )
        assertEquals("Nómina lleva 2 días sin leerse. Abrid la app con internet y se lee sola.", notificador.texto(Aviso.CuentaSinLeer("k", "Nómina", 2)))
        assertEquals(
            "Este móvil lleva 4 días sin leer ninguna y a la Trade Republic de este móvil han llegado 3 movimientos sin concepto. " +
                "En Ajustes, en «Notificaciones de Trade Republic», quitad el permiso y volved a darlo.",
            notificador.texto(Aviso.NotificacionesParadas("k", 4, 3)),
        )
        assertEquals(
            "El último dato real de la cartera es del 1\u00A0sept 2026 y desde entonces la app ha calculado 1 compra. " +
                "Mirad las participaciones en Trade Republic y apuntadlas al cuadrar.",
            notificador.texto(Aviso.CarteraPorCuadrar("k", Persona.P1, LocalDate.parse("2026-09-01"), 1)),
        )
    }

    @Test
    fun elDeCuadrarAbreLaPantallaDeCuadrarYConElMovilBloqueadoNoDiceNada() {
        conPermiso()
        notificador.publicar(listOf(Aviso.CarteraPorCuadrar("k", Persona.P2, LocalDate.parse("2026-09-01"), 4)))
        val n = shadowOf(gestor).allNotifications.single()
        val intent = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals("cartera", intent.getStringExtra(AperturaDesdeWidget.EXTRA_DESTINO))
        AperturaDesdeAviso.recoger(intent)
        assertEquals(Persona.P2, AperturaDesdeAviso.cuadre.value)
        AperturaDesdeAviso.atendido()
        assertNull(AperturaDesdeAviso.cuadre.value)
        // Con el móvil bloqueado, solo «Hay un aviso nuevo».
        val publica = checkNotNull(n.publicVersion).extras
        assertEquals("Hay un aviso nuevo", publica.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    /** Tocar un aviso lleva a donde se arregla lo que dice, también con la app ya abierta detrás. */
    @Test
    fun cadaAvisoAbreElSitioDondeSeArregla() {
        fun intentDe(vararg avisos: Aviso): Intent {
            gestor.cancelAll()
            notificador.publicar(avisos.toList())
            return shadowOf(shadowOf(gestor).allNotifications.single().contentIntent).savedIntent
        }
        conPermiso()
        // Una cuenta que se arregla aquí: ella. La de la otra persona, o varias: la lista.
        val suya = intentDe(Aviso.PermisoCaduca("k", "Nómina", 3, idCuenta = "c1"))
        assertEquals(DestinoWidget(PestanaEntrada.INICIO, "c1"), AperturaDesdeWidget.leer(suya))
        assertEquals("CUENTAS", intentDe(Aviso.PermisoCaduca("k", "Casa", 3, renueva = "Luis")).getStringExtra(AperturaDesdeAviso.EXTRA_AJUSTE))
        val varias = intentDe(Aviso.CuentaCaducada("a", "Nómina", idCuenta = "c1"), Aviso.CuentaConError("b", "Casa", "c2"))
        assertEquals("CUENTAS", varias.getStringExtra(AperturaDesdeAviso.EXTRA_AJUSTE))
        assertEquals("SINCRONIZAR", intentDe(Aviso.SinSincronizar("k", 4)).getStringExtra(AperturaDesdeAviso.EXTRA_AJUSTE))
        assertEquals("NOTIFICACIONES", intentDe(Aviso.NotificacionesParadas("k", 4, 3)).getStringExtra(AperturaDesdeAviso.EXTRA_AJUSTE))

        val sinc = intentDe(Aviso.SinSincronizar("k", 4))
        AperturaDesdeAviso.recoger(sinc)
        assertEquals(SeccionAjustes.SINCRONIZAR, AperturaDesdeAviso.ajuste.value)
        AperturaDesdeAviso.ajusteAtendido()
        assertNull(AperturaDesdeAviso.ajuste.value)

        // Con la app abierta detrás, Android solo le da el destino si el intent lo pide así y no es el del icono.
        val cuadrar = intentDe(Aviso.CarteraPorCuadrar("k", Persona.P2, LocalDate.parse("2026-09-01"), 4))
        for (i in listOf(suya, varias, sinc, cuadrar)) {
            assertTrue(i.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
            assertNotEquals(Intent.ACTION_MAIN, i.action)
        }
    }

    @Test
    fun losInteligentesAbrenMovimientosYElDePruebaSoloLaApp() {
        conPermiso()
        notificador.publicarInteligente(500, "Cargo repetido", "Bar Inventado ha cobrado 2 veces 12,00 € en Nómina, el 3 oct.")
        val inteligente = shadowOf(shadowOf(gestor).allNotifications.single().contentIntent).savedIntent
        assertEquals(DestinoWidget(PestanaEntrada.MOVIMIENTOS), AperturaDesdeWidget.leer(inteligente))
        gestor.cancelAll()
        notificador.prueba()
        val prueba = shadowOf(shadowOf(gestor).allNotifications.single().contentIntent).savedIntent
        assertEquals(Intent.ACTION_MAIN, prueba.action)
        assertNull(AperturaDesdeWidget.leer(prueba))
    }
}
