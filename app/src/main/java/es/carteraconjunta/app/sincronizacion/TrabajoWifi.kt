package es.carteraconjunta.app.sincronizacion

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Tarea periódica de la sincronización en la wifi de casa: cada [PERIODO_MS], con red no medida.
 *
 * Los dos móviles tienen que estar buscándose a la vez, así que cada turno cae en la misma hora en los dos: múltiplos
 * de [PERIODO_MS] desde la época Unix, que los relojes de los dos móviles (con hora de red) calculan igual. Cada turno
 * espera al otro [SincronizacionWifi.VENTANA_MS] como mucho. Android puede retrasar un turno (ahorro de batería);
 * si así no se encuentran, lo hacen en otro turno o con "Sincronizar ahora".
 *
 * Se puede repetir sin duplicar nada (la unión es idempotente) y no sale a internet.
 */
class TrabajoWifi(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        try {
            if (app.preferencias.configurada) SincronizacionWifi(app).intentar()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Ya queda en sync_runs si llegó a sincronizar; no se reintenta en bucle: toca en el siguiente turno.
        } finally {
            programar(app)
        }
        return Result.success()
    }

    companion object {
        const val NOMBRE = "sincronizacion.wifi"
        const val PERIODO_MS = 2 * 60 * 60_000L

        /** Siguiente turno común a los dos móviles, estrictamente después de [ahora]. */
        fun proximoTurno(ahora: Long): Long = (ahora / PERIODO_MS + 1) * PERIODO_MS

        /** Programa (o reprograma) la tarea con el siguiente turno. Si está en marcha, el cambio vale para la siguiente. */
        fun programar(context: Context, ahora: Long = System.currentTimeMillis()) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoWifi>(PERIODO_MS, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setNextScheduleTimeOverride(proximoTurno(ahora))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NOMBRE, ExistingPeriodicWorkPolicy.UPDATE, pedido)
        }
    }
}
