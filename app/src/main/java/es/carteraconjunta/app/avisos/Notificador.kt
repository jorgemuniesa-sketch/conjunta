package es.carteraconjunta.app.avisos

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Fechas

/**
 * Notificaciones locales del módulo. Todas son privadas: en la pantalla de bloqueo solo se ve una versión pública
 * genérica, sin bancos ni importes. Tocarlas abre la app, que pide huella o PIN.
 */
class Notificador(private val context: Context) {

    private val gestor = NotificationManagerCompat.from(context)

    fun crearCanal() {
        val nombre = context.getString(R.string.avisos_canal)
        val canal = NotificationChannel(CANAL, nombre, NotificationManager.IMPORTANCE_DEFAULT)
        canal.description = context.getString(R.string.avisos_canal_descripcion)
        canal.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        gestor.createNotificationChannel(canal)
    }

    /** Si Android deja publicar avisos: permiso concedido (Android 13 o posterior) y avisos de la app activados. */
    fun puedeAvisar(): Boolean = permisoConcedido() && gestor.areNotificationsEnabled()

    fun permisoConcedido(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == CONCEDIDO

    /** Publica los avisos agrupados por tipo: una notificación por tipo, con una línea por aviso. */
    fun publicar(avisos: List<Aviso>) {
        for ((tipo, delTipo) in avisos.groupBy { it.tipo }) {
            publicar(tipo, titulo(tipo), delTipo.joinToString("\n", transform = ::texto))
        }
    }

    /** Aviso de prueba desde Ajustes. Devuelve false si Android no deja publicarlo. */
    fun prueba(): Boolean =
        publicar(TipoAviso.PRUEBA, context.getString(R.string.avisos_prueba_titulo), context.getString(R.string.avisos_prueba_texto))

    private fun publicar(tipo: TipoAviso, titulo: String, texto: String): Boolean {
        crearCanal()
        if (!gestor.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != CONCEDIDO
        ) {
            return false
        }
        gestor.notify(tipo.idNotificacion, construir(titulo, texto))
        return true
    }

    internal fun construir(titulo: String, texto: String): Notification {
        val publica = NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_cartera)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.avisos_publico))
            .setContentIntent(abrirApp())
            .setAutoCancel(true)
            .build()
        return NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(R.drawable.ic_cartera)
            .setContentTitle(titulo)
            .setContentText(texto.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publica)
            .setContentIntent(abrirApp())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    /** Abre la app como desde el icono: si ya estaba abierta vuelve a ella, y el bloqueo pide huella o PIN. */
    private fun abrirApp(): PendingIntent {
        // Explícito (componente concreto), igual que el del icono de la app.
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal fun titulo(tipo: TipoAviso): String = context.getString(
        when (tipo) {
            TipoAviso.PERMISO -> R.string.avisos_titulo_permiso
            TipoAviso.CUENTA -> R.string.avisos_titulo_cuenta
            TipoAviso.LECTURAS -> R.string.avisos_titulo_lecturas
            TipoAviso.SINCRONIZAR -> R.string.avisos_titulo_sincronizar
            TipoAviso.RESUMEN -> R.string.avisos_titulo_resumen
            TipoAviso.PRUEBA -> R.string.avisos_prueba_titulo
        },
    )

    internal fun texto(aviso: Aviso): String {
        val r = context.resources
        return when (aviso) {
            is Aviso.PermisoCaduca -> r.getQuantityString(R.plurals.avisos_permiso, aviso.dias, aviso.cuenta, aviso.dias)
            is Aviso.CuentaCaducada -> r.getString(R.string.avisos_cuenta_caducada, aviso.cuenta)
            is Aviso.CuentaConError -> r.getString(R.string.avisos_cuenta_error, aviso.cuenta)
            is Aviso.LecturasFallidas -> r.getQuantityString(R.plurals.avisos_lecturas, aviso.veces, aviso.veces)
            is Aviso.SinSincronizar -> r.getQuantityString(R.plurals.avisos_sin_sincronizar, aviso.dias, aviso.dias)
            is Aviso.ResumenSemanal -> r.getString(
                R.string.avisos_resumen,
                Fechas.corta(aviso.desde),
                Fechas.corta(aviso.hasta),
                aviso.ingresos.formatear(),
                aviso.gastos.formatear(),
                aviso.ahorro.formatear(),
            )
        }
    }

    companion object {
        const val CANAL = "avisos"
        private const val CONCEDIDO = PackageManager.PERMISSION_GRANTED
    }
}
