package es.carteraconjunta.app.escritorio

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/*
 * Puntos de enganche del módulo de escritorio: los widgets «Este mes» y «Patrimonio» de la pantalla de inicio del móvil.
 * Este paquete es del agente de widgets.
 */

/** El servicio que pinta los widgets, uno por proceso. */
internal val AppConjunta.escritorio: ServicioEscritorio
    get() = servicio("escritorio.servicio") { ServicioEscritorio(this) }

/**
 * Pone al día los widgets de la pantalla de inicio que haya, con las cifras de ahora. No espera: lee y calcula fuera del
 * hilo principal, y varias llamadas seguidas se juntan en una sola pasada. Sin widgets no hace nada, así que se puede
 * llamar siempre. Hay que llamarla tras leer los bancos, sincronizar con el otro móvil, recategorizar y llegar precios.
 */
fun AppConjunta.actualizarEscritorio() {
    escritorio.pedir()
}

/** Cuándo se ponen al día los widgets solos. */
object ProgramacionEscritorio {

    /**
     * Al arrancar la app: el trabajo de cada pocas horas si hay widgets (por si no, lo programa el primero que se pone)
     * y que tapar o destapar los importes con el ojo de Inicio se vea al momento en los widgets.
     */
    fun programar(app: AppConjunta) {
        if (Widgets.hay(app)) TareasEscritorio.programar(app)
        app.servicio("escritorio.ojo") {
            app.ambito.launch { app.preferencias.importesOcultos.drop(1).collect { app.actualizarEscritorio() } }
        }
    }
}

/**
 * Los widgets se pintan de nuevo cada [HORAS] horas aunque no cambie nada en la app: para que el mes cambie el día 1 y
 * para recoger lo que haya llegado sin pasar por la app. Es un cálculo con lo que ya hay en el móvil, sin red: no pide
 * ninguna condición. No despierta al móvil (no se usa `updatePeriodMillis`): Android lo junta con sus ratos de trabajo.
 */
internal object TareasEscritorio {
    const val PERIODICA = "escritorio.periodica"
    const val HORAS = 3L

    /** null en las pruebas con Robolectric, donde WorkManager no está inicializado. */
    private fun gestor(context: Context): WorkManager? = try {
        WorkManager.getInstance(context)
    } catch (_: IllegalStateException) {
        null
    }

    fun programar(context: Context) {
        val trabajo = PeriodicWorkRequestBuilder<TrabajoEscritorio>(HORAS, TimeUnit.HOURS).build()
        gestor(context)?.enqueueUniquePeriodicWork(PERIODICA, ExistingPeriodicWorkPolicy.KEEP, trabajo)
    }

    fun cancelar(context: Context) {
        gestor(context)?.cancelUniqueWork(PERIODICA)
    }
}

/** Pinta los widgets con las cifras de ahora. Se puede repetir sin más: solo vuelve a pintar. */
class TrabajoEscritorio(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppConjunta ?: return Result.failure()
        app.escritorio.actualizarAhora()
        return Result.success()
    }
}
