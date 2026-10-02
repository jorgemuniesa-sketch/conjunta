package es.carteraconjunta.app.bancos

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Lectura de todas las cuentas en segundo plano (WorkManager). */
class TrabajoLecturaBancos(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.preferencias.configurada) return Result.success()
        val presencia = if (inputData.getBoolean(TrabajoBancos.PRESENCIA, false)) ServicioBancos.cabecerasPresencia() else null
        app.bancos.leerTodas(presencia)
        // Los fallos quedan en sync_runs y se reintentan en la pasada siguiente: no hace falta que WorkManager repita.
        return Result.success()
    }
}

/**
 * Cuándo se lee: una vez al día (el móvil de la persona 1 por la mañana y el de la persona 2 por la tarde, para que
 * cada cuenta se lea dos veces al día sin pasar del cupo de lecturas de fondo del banco) y al abrir la app si la
 * última lectura tiene más de 3 horas. Todas esperan a tener red.
 */
object TrabajoBancos {
    const val DIARIA = "bancos.diaria"
    const val AHORA = "bancos.ahora"
    const val PRESENCIA = "presencia"

    val HORA_P1: LocalTime = LocalTime.of(8, 0)
    val HORA_P2: LocalTime = LocalTime.of(19, 0)
    val ANTIGUEDAD_AL_ABRIR: Duration = Duration.ofHours(3)

    private val registrado = AtomicBoolean(false)

    private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun programar(app: AppConjunta) {
        if (registrado.compareAndSet(false, true)) {
            // Al volver a la app (MainActivity visible), lectura con el usuario delante si la última es antigua.
            app.registerActivityLifecycleCallbacks(object : CallbacksVacios() {
                override fun onActivityStarted(activity: Activity) {
                    if (activity is MainActivity) leerSiHaceFalta(app)
                }
            })
        }
        programarDiaria(app)
    }

    /** Lectura diaria a la hora de este móvil. Sin persona elegida todavía, se programa en el siguiente arranque. */
    fun programarDiaria(app: AppConjunta) {
        val yo = app.preferencias.yo ?: return
        val hora = if (yo == Persona.P1) HORA_P1 else HORA_P2
        val peticion = PeriodicWorkRequestBuilder<TrabajoLecturaBancos>(1, TimeUnit.DAYS)
            .setInitialDelay(esperaHasta(hora, ZonedDateTime.now(AppConjunta.MADRID)).toMinutes(), TimeUnit.MINUTES)
            .setConstraints(conRed)
            .build()
        trabajos(app)?.enqueueUniquePeriodicWork(DIARIA, ExistingPeriodicWorkPolicy.UPDATE, peticion)
    }

    /** Lectura ya, con el usuario delante (botón *Actualizar*). No duplica una que esté en marcha o esperando red. */
    fun leerAhora(app: AppConjunta) {
        val peticion = OneTimeWorkRequestBuilder<TrabajoLecturaBancos>()
            .setInputData(workDataOf(PRESENCIA to true))
            .setConstraints(conRed)
            .build()
        trabajos(app)?.enqueueUniqueWork(AHORA, ExistingWorkPolicy.KEEP, peticion)
    }

    /** Al abrir la app o la pestaña: lee si hay cuentas y la última lectura tiene más de 3 horas. */
    fun leerSiHaceFalta(app: AppConjunta) {
        if (!app.preferencias.configurada) return
        app.ambito.launch {
            val repo = app.bancos.repo
            if (repo.leerCuentas().isEmpty()) return@launch
            val ultima = repo.ultimaEjecucionAhora()?.startedAt
            if (ultima == null || app.ahora() - ultima > ANTIGUEDAD_AL_ABRIR.toMillis()) leerAhora(app)
        }
    }

    /** Lo que falta hasta la próxima [hora] en Madrid (mañana si ya pasó hoy). */
    internal fun esperaHasta(hora: LocalTime, ahora: ZonedDateTime): Duration {
        var objetivo = ahora.with(hora)
        if (!objetivo.isAfter(ahora)) objetivo = objetivo.plusDays(1)
        return Duration.between(ahora, objetivo)
    }

    /** null si WorkManager no está inicializado (en las pruebas con Robolectric que arrancan la app sin él). */
    private fun trabajos(app: AppConjunta): WorkManager? = try {
        WorkManager.getInstance(app)
    } catch (e: IllegalStateException) {
        null
    }
}

private abstract class CallbacksVacios : Application.ActivityLifecycleCallbacks {
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
