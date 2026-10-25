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
        try {
            if (!app.preferencias.configurada) return Result.success()
            val notificador = Notificador(app)
            app.revisionAvisos.revisar(notificador.puedeAvisar(), notificador::retirar, notificador::publicar)
            // Por si algún movimiento llegó sin que nadie lo mirase: sin nada nuevo no hace nada.
            app.revisarAvisosInteligentes()
            return Result.success()
        } finally {
            // Una tarea periódica de un día se va retrasando: cada ejecución deja fijada la hora de la siguiente.
            programar(app, desdeLaTarea = true)
        }
    }

    companion object {
        const val DIARIA = "avisos.diaria"

        /** Por la mañana, después de la lectura de bancos de la persona 1 (8:00). */
        val HORA: LocalTime = LocalTime.of(9, 30)

        /**
         * Una revisión al día, siempre a [HORA]: se fija con `setNextScheduleTimeOverride` (como `TrabajoWifi`), porque
         * una tarea periódica de un día cuenta desde que termina la anterior y se va retrasando. Al arrancar la app, KEEP:
         * no la retrasa ni la duplica. Desde la propia tarea ([desdeLaTarea]) se actualiza para la siguiente.
         */
        fun programar(app: Context, desdeLaTarea: Boolean = false) {
            val peticion = PeriodicWorkRequestBuilder<TrabajoAvisos>(1, TimeUnit.DAYS)
                .setNextScheduleTimeOverride(proximaVez(HORA, ZonedDateTime.now(AppConjunta.MADRID)).toInstant().toEpochMilli())
                .build()
            val siYaExiste = if (desdeLaTarea) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
            val trabajos = try {
                WorkManager.getInstance(app)
            } catch (e: IllegalStateException) {
                // Sin WorkManager (pruebas que arrancan la app sin él): no hay nada que programar.
                return
            }
            trabajos.enqueueUniquePeriodicWork(DIARIA, siYaExiste, peticion)
        }

        /** Lo que falta hasta la próxima [hora] en Madrid (mañana si ya pasó hoy). */
        internal fun esperaHasta(hora: LocalTime, ahora: ZonedDateTime): Duration = Duration.between(ahora, proximaVez(hora, ahora))

        /** La próxima [hora] en Madrid, estrictamente después de [ahora]. */
        internal fun proximaVez(hora: LocalTime, ahora: ZonedDateTime): ZonedDateTime {
            val enMadrid = ahora.withZoneSameInstant(AppConjunta.MADRID)
            val hoy = enMadrid.with(hora)
            return if (hoy.isAfter(enMadrid)) hoy else enMadrid.plusDays(1).with(hora)
        }
    }
}
