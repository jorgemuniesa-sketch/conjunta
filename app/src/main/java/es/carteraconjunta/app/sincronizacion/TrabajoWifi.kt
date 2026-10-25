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
 * de [PERIODO_MS] desde la época Unix, que los relojes de los dos móviles (con hora de red) calculan igual. En cada
 * turno se buscan hasta que pasan [SincronizacionWifi.VENTANA_MS] desde su comienzo. Android retrasa las tareas cuando
 * el móvil está en reposo y sin cargar; una ejecución que llega tarde a su turno no busca a nadie (el otro ya no
 * estaría) y solo deja programado el siguiente. Así los turnos coinciden cuando los dos móviles están en uso o
 * cargando en casa, y el resto del tiempo la tarea no gasta nada.
 *
 * Se puede repetir sin duplicar nada (la unión es idempotente) y no sale a internet.
 */
class TrabajoWifi(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.emparejado()) {
            // Sin emparejar no hay con quién hablar: la tarea (de antes de desemparejar o de una versión anterior de la
            // app, que la programaba siempre) se retira sola.
            if (WorkManager.isInitialized()) WorkManager.getInstance(app).cancelUniqueWork(NOMBRE)
            return Result.success()
        }
        try {
            val fin = finDelTurno(System.currentTimeMillis())
            // Cuándo corre de verdad cada turno y si llega a tiempo, para *Ajustes* → *Estado de este móvil*.
            es.carteraconjunta.app.avisos.MarcasDeFondo(app).anotarTurnoWifi(aTiempo = fin != null)
            if (fin != null && app.preferencias.configurada) SincronizacionWifi(app).intentar(fin)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Si llegó a ver al otro móvil, el fallo ya queda apuntado con su motivo (Ajustes lo dice en palabras); no se
            // reintenta en bucle: toca en el siguiente turno.
        } finally {
            // El siguiente turno, salvo que el móvil se haya desemparejado mientras tanto.
            if (app.emparejado()) programar(app, desdeLaTarea = true)
        }
        return Result.success()
    }

    companion object {
        const val NOMBRE = "sincronizacion.wifi"
        const val PERIODO_MS = 2 * 60 * 60_000L

        /** Lo mínimo que tiene que quedar de turno para que merezca la pena buscar al otro. */
        const val MINIMO_UTIL_MS = 60_000L

        /** Siguiente turno común a los dos móviles, estrictamente después de [ahora]. */
        fun proximoTurno(ahora: Long): Long = (ahora / PERIODO_MS + 1) * PERIODO_MS

        /**
         * Hasta cuándo se busca al otro móvil en el turno en curso, o null si [ahora] ya es tarde para ese turno.
         * La hora de fin es la misma en los dos móviles, empiece cada uno un poco antes o un poco después.
         */
        fun finDelTurno(ahora: Long): Long? {
            val fin = ahora / PERIODO_MS * PERIODO_MS + SincronizacionWifi.VENTANA_MS
            return fin.takeIf { it - ahora >= MINIMO_UTIL_MS }
        }

        /**
         * Deja la tarea programada para el siguiente turno.
         *
         * Al arrancar la app (y al emparejar) solo la programa si no lo estaba. Actualizarla ahí la aplazaría al turno
         * siguiente justo cuando Android acaba de despertar al proceso para ejecutarla: WorkManager descarta esa
         * ejecución y la tarea no llega a ejecutarse nunca, salvo que la app ya estuviera abierta a la hora del turno.
         * Desde la propia tarea ([desdeLaTarea]) sí se actualiza: el cambio vale para su siguiente ejecución.
         */
        fun programar(context: Context, ahora: Long = System.currentTimeMillis(), desdeLaTarea: Boolean = false) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoWifi>(PERIODO_MS, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .setNextScheduleTimeOverride(proximoTurno(ahora))
                .build()
            val siYaExiste = if (desdeLaTarea) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NOMBRE, siYaExiste, pedido)
        }
    }
}
