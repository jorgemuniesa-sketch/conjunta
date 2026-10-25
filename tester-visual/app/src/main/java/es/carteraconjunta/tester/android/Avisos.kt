package es.carteraconjunta.tester.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import es.carteraconjunta.tester.R
import es.carteraconjunta.tester.logica.Progreso
import es.carteraconjunta.tester.logica.Resultado
import es.carteraconjunta.tester.ui.MainActivity

/**
 * La notificación con el progreso (paso, pantalla y hallazgos) y el botón «Parar», para seguir la revisión sin
 * abrir el tester (abrirlo la pone en pausa). Si no hay permiso de notificaciones, simplemente no se ve.
 */
object Avisos {
    private const val CANAL = "revision"
    private const val ID = 1

    /** Android 13+ pide permiso para las notificaciones; antes bastaba con que no estuvieran apagadas. */
    fun permisoConcedido(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun puede(ctx: Context): Boolean = permisoConcedido(ctx) && NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun canal(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CANAL) == null) {
            nm.createNotificationChannel(NotificationChannel(CANAL, "Revisión en marcha", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun abrirTester(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun progreso(ctx: Context, p: Progreso) {
        if (!puede(ctx)) return
        canal(ctx)
        val parar = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, ReceptorParar::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("${p.estado.nombre} · paso ${p.paso} de ${p.pasosMax}")
            .setContentText("${p.pantalla} · ${p.hallazgos.size} hallazgos · ${p.tokens.total} tokens")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${p.pantalla} · ${p.hallazgos.size} hallazgos · ${p.tokens.total} tokens\n${p.mensaje}"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(abrirTester(ctx))
            .addAction(0, "Parar", parar)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(ID, n)
        } catch (_: SecurityException) {
        }
    }

    fun terminada(ctx: Context, r: Resultado) {
        if (!puede(ctx)) return
        canal(ctx)
        val n = NotificationCompat.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("Revisión terminada")
            .setContentText("${r.hallazgos.size} hallazgos · ${r.tokens.total} tokens. Toca para ver el informe y el prompt.")
            .setAutoCancel(true)
            .setContentIntent(abrirTester(ctx))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(ID, n)
        } catch (_: SecurityException) {
        }
    }
}

/** El botón «Parar» de la notificación. Solo lo puede lanzar la propia app (no exportado). */
class ReceptorParar : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Controlador.parar()
    }
}
