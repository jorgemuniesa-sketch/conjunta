package es.carteraconjunta.app.avisos

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Revisión diaria de avisos (WorkManager). Sin red: solo lee la base de datos de este móvil. */
class TrabajoAvisos(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.preferencias.configurada) return Result.success()
        val notificador = Notificador(app)
        app.revisionAvisos.revisar(notificador.puedeAvisar(), notificador::retirar, notificador::publicar)
        // Por si algún movimiento llegó sin que nadie lo mirase: sin nada nuevo no hace nada.
        app.revisarAvisosInteligentes()
        return Result.success()
    }

    companion object {
        const val DIARIA = "avisos.diaria"

        /** Por la mañana, después de la lectura de bancos de la persona 1 (8:00). */
        val HORA: LocalTime = LocalTime.of(9, 30)

        /** Una revisión al día. KEEP: arrancar la app no la retrasa ni la duplica. */
        fun programar(app: AppConjunta) {
            val peticion = PeriodicWorkRequestBuilder<TrabajoAvisos>(1, TimeUnit.DAYS)
                .setInitialDelay(esperaHasta(HORA, ZonedDateTime.now(AppConjunta.MADRID)).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(DIARIA, ExistingPeriodicWorkPolicy.KEEP, peticion)
        }

        /** Lo que falta hasta la próxima [hora] en Madrid (mañana si ya pasó hoy). */
        internal fun esperaHasta(hora: LocalTime, ahora: ZonedDateTime): Duration {
            var objetivo = ahora.with(hora)
            if (!objetivo.isAfter(ahora)) objetivo = objetivo.plusDays(1)
            return Duration.between(ahora, objetivo)
        }
    }
}
