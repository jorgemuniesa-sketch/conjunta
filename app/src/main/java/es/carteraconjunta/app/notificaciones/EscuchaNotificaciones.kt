package es.carteraconjunta.app.notificaciones

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.notificaciones.FuenteNotificacion

/**
 * Escucha las notificaciones del móvil, con el permiso que la persona da en los ajustes del sistema. Solo mira de qué app
 * es cada una: las que no son de Trade Republic ni de Google Wallet se ignoran sin leer nada de ellas. De esas dos lee
 * el título y el texto, y se los pasa a [Notificaciones.recibir], que guarda lo justo (nunca el texto, salvo si no se
 * entiende) y deja el resto a WorkManager. No escribe nada en el registro del sistema ni sale a internet.
 */
class EscuchaNotificaciones : NotificationListenerService() {

    /**
     * Al conectarse (tras activarlo, o cuando Android vuelve a enlazar el servicio) repasa las que siguen en la barra: así
     * no se pierde un pago avisado mientras el servicio no estaba. Las ya guardadas no se repiten.
     */
    override fun onListenerConnected() {
        runCatching { activeNotifications }.getOrNull()?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notificacion = sbn ?: return
        // Lo primero, la app: de las demás no se lee nada.
        val fuente = FuenteNotificacion.dePaquete(notificacion.packageName) ?: return
        val app = application as? AppConjunta ?: return
        if (!app.preferencias.configurada) return
        val n = notificacion.notification ?: return
        // El resumen de un grupo repite lo que ya dicen sus notificaciones.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val titulo = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val texto = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()
        Notificaciones.recibir(app, fuente, notificacion.key, notificacion.postTime, titulo, texto)
    }
}
