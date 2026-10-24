package es.carteraconjunta.app.notificaciones

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
        conectado.value = true
        runCatching { activeNotifications }.getOrNull()?.forEach(::onNotificationPosted)
    }

    /** Android lo ha desenganchado (tras actualizar la app o para ahorrar batería): ya no recibe nada. */
    override fun onListenerDisconnected() {
        conectado.value = false
    }

    override fun onDestroy() {
        conectado.value = false
        super.onDestroy()
    }

    companion object {
        private val conectado = MutableStateFlow(false)

        /**
         * Si el servicio está enganchado ahora y recibe las notificaciones, en este proceso: con el permiso dado y false,
         * Android lo ha parado. Lo enseña *Ajustes* → *Estado de este móvil*.
         */
        val enMarcha: StateFlow<Boolean> = conectado.asStateFlow()

        /** Solo para las pruebas y las capturas. */
        internal fun ponerEnMarcha(valor: Boolean) {
            conectado.value = valor
        }
    }

    /**
     * Nada de lo que traiga una notificación puede cerrar la app (el servicio corre en su proceso): unos extras que
     * Android no sabe deshacer (`BadParcelableException`) o un campo con otro tipo se ignoran, sin anotar nada de ellos.
     */
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            leer(sbn)
        } catch (e: RuntimeException) {
            // Esa notificación se pierde; las demás siguen llegando.
        }
    }

    private fun leer(sbn: StatusBarNotification?) {
        val notificacion = sbn ?: return
        // Lo primero, la app: de las demás no se lee nada.
        val fuente = FuenteNotificacion.dePaquete(notificacion.packageName) ?: return
        val app = application as? AppConjunta ?: return
        if (!app.preferencias.configurada) return
        val n = notificacion.notification ?: return
        // El resumen de un grupo repite lo que ya dicen sus notificaciones.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val titulo = (extras.getCharSequence(Notification.EXTRA_TITLE_BIG) ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString()
        Notificaciones.recibir(app, fuente, notificacion.key, notificacion.postTime, titulo, texto(extras))
    }

    /**
     * Todo el texto de la notificación, esté donde esté: cada app lo pone en un sitio (el texto largo, el corto, las
     * líneas de una notificación de bandeja, los mensajes de una de conversación, el subtexto o el resumen). Las partes
     * repetidas van una vez, separadas por « · ».
     */
    private fun texto(extras: android.os.Bundle): String? {
        val partes = mutableListOf<CharSequence?>()
        partes += extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.let { partes += it }
        @Suppress("DEPRECATION")
        extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { m -> partes += (m as? android.os.Bundle)?.getCharSequence("text") }
        partes += extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
        partes += extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)
        return partes.mapNotNull { it?.toString()?.trim() }.filter { it.isNotEmpty() }.distinct()
            .joinToString(" · ").ifEmpty { null }
    }
}
