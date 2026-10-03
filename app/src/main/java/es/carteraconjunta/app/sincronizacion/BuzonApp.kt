package es.carteraconjunta.app.sincronizacion

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.sincronizacion.ClienteBuzon
import es.carteraconjunta.core.sincronizacion.ErrorBuzon
import es.carteraconjunta.core.sincronizacion.ResultadoBuzon
import es.carteraconjunta.core.sincronizacion.TransporteBuzon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Buzón cifrado en la app: por dónde se llega al servicio y cuándo se hace una pasada. Lo que cifra y decide está en
 * core (`Buzon`); el servicio, en la carpeta `buzon/` del repositorio. Reglas en docs/PLAN.md, «Buzón cifrado».
 */

/**
 * Dirección del servicio del buzón cifrado. No es secreta: sin el token, que sale de la clave de emparejamiento, el
 * servicio no deja leer ni escribir. Vacía, la app no usa el buzón y sincroniza solo estando juntos.
 */
internal const val URL_BUZON = ""

/** El buzón cifrado de esta app. [transporte] es null si la app no tiene la dirección del servicio. */
class BuzonApp(private val app: AppConjunta, private val transporte: TransporteBuzon?) {

    /** Si esta versión de la app tiene buzón al que ir. */
    val configurado: Boolean get() = transporte != null

    private val cambiosSinSubir = AtomicBoolean(false)

    /** Ha cambiado alguna tabla de las que viajan: la pasada que esté en marcha no lo lleva en su bloque. */
    fun anotarCambio() = cambiosSinSubir.set(true)

    /**
     * Una pasada por el buzón (ver [Sincronizador.porBuzon]). Bloquea: se llama desde un hilo de fondo. Devuelve null
     * si no hay buzón o si el móvil no está emparejado.
     *
     * Si mientras dura cambia algo en este móvil, hace otra a continuación (una sola) para que ese cambio no espere a
     * la siguiente: casi siempre es una pregunta al servicio que contesta «sin cambios».
     */
    fun pasada(): ResultadoBuzon? {
        val servicio = transporte ?: return null
        cambiosSinSubir.set(false)
        val resultado = app.sincronizador.porBuzon(servicio) ?: return null
        if (cambiosSinSubir.getAndSet(false)) app.sincronizador.porBuzon(servicio)
        return resultado
    }
}

val AppConjunta.buzon: BuzonApp
    get() = servicio("sincronizacion.buzon") {
        BuzonApp(this, URL_BUZON.takeIf { it.isNotBlank() }?.let { ClienteBuzon(ClienteBuzon.httpPorDefecto(), it) })
    }

/** Una pasada por el buzón en segundo plano, cuando hay conexión. */
class TrabajoBuzon(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.preferencias.configurada) return Result.success()
        if (!app.emparejado()) {
            // Sin emparejar no hay buzón que mirar: la pasada periódica (de antes de desemparejar o de una versión
            // anterior de la app, que la programaba siempre) se retira sola.
            if (WorkManager.isInitialized()) WorkManager.getInstance(app).cancelUniqueWork(PERIODICA)
            return Result.success()
        }
        return try {
            withContext(Dispatchers.IO) { app.buzon.pasada() }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErrorBuzon.Red) {
            // Se cortó la conexión a medias: se reintenta con espera creciente, unas pocas veces.
            if (runAttemptCount < MAX_INTENTOS) Result.retry() else Result.success()
        } catch (e: SincronizacionOcupada) {
            // Hay una sincronización directa en marcha: después de ella puede haber algo que subir.
            if (runAttemptCount < MAX_INTENTOS) Result.retry() else Result.success()
        } catch (e: Exception) {
            // Queda anotado en `sync_runs` y en Ajustes. No se reintenta en bucle: toca en la siguiente pasada.
            Result.success()
        }
    }

    companion object {
        const val UNA = "sincronizacion.buzon"
        const val PERIODICA = "sincronizacion.buzon.periodica"
        const val PERIODO_HORAS = 6L
        const val MAX_INTENTOS = 4

        /** Espera tras el último cambio antes de subirlo: los cambios llegan a rachas (una lectura de bancos entera). */
        const val ESPERA_TRAS_CAMBIOS_S = 20L

        private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /**
         * Pide una pasada dentro de [retrasoSegundos]. Si ya hay una pedida o en marcha no se pide otra: la que
         * espera leerá los datos cuando le toque, y la que está en marcha repite si algo cambia mientras dura
         * ([BuzonApp.pasada]). Nunca se cancela una pasada a medias.
         */
        fun pedir(context: Context, retrasoSegundos: Long = 0) {
            val pedido = OneTimeWorkRequestBuilder<TrabajoBuzon>()
                .setConstraints(conRed)
                .setInitialDelay(retrasoSegundos, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNA, ExistingWorkPolicy.KEEP, pedido)
        }

        /** Una pasada cada [PERIODO_HORAS] horas aunque no se abra la app ni cambie nada en este móvil. */
        fun programarPeriodica(context: Context) {
            val pedido = PeriodicWorkRequestBuilder<TrabajoBuzon>(PERIODO_HORAS, TimeUnit.HOURS).setConstraints(conRed).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODICA, ExistingPeriodicWorkPolicy.KEEP, pedido)
        }

        /**
         * Pide una pasada poco después de cada cambio en las tablas que viajan. Vive con el proceso. Cada cambio
         * nuevo reinicia la espera, para no pedir una pasada por cada fila que se escribe.
         *
         * Solo cuentan los cambios, no el arranque: si arrancar el proceso pidiera una pasada, la propia pasada, que
         * arranca el proceso cuando Android lo ha cerrado, se pediría a sí misma sin parar. Y solo con el móvil
         * emparejado: tras desemparejar sigue vigilando (por si se vuelve a emparejar) pero no pide nada.
         */
        fun vigilarCambios(app: AppConjunta) {
            app.ambito.launch {
                app.db.invalidationTracker
                    .createFlow(*TABLAS_SINCRONIZADAS.toTypedArray(), emitInitialState = false)
                    .collectLatest {
                        app.buzon.anotarCambio()
                        delay(ESPERA_AGRUPAR_MS)
                        if (app.emparejado()) pedir(app, ESPERA_TRAS_CAMBIOS_S)
                    }
            }
        }

        private const val ESPERA_AGRUPAR_MS = 3_000L
    }
}
