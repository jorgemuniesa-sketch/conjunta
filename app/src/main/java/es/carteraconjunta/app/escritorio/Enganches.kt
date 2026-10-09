package es.carteraconjunta.app.escritorio

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/*
 * Puntos de enganche del módulo de escritorio: los widgets «Este mes», «Cuentas» y «Cartera» de la pantalla de inicio
 * del móvil. Este paquete es del agente de widgets.
 */

/** El servicio que pinta los widgets, uno por proceso. */
internal val AppConjunta.escritorio: ServicioEscritorio
    get() = servicio("escritorio.servicio") { ServicioEscritorio(this) }

/**
 * Pone al día los widgets de la pantalla de inicio que haya, con las cifras de ahora. No espera: lee y calcula fuera del
 * hilo principal, y varias llamadas seguidas se juntan en una sola pasada. Sin widgets no hace nada, así que se puede
 * llamar siempre. No hace falta llamarla tras escribir en Room: los widgets ya se enteran solos (ver
 * [ProgramacionEscritorio.vigilar]); sí, si algún día cambia algo que no está en Room y que enseñan.
 */
fun AppConjunta.actualizarEscritorio() {
    escritorio.pedir()
}

/** Cuándo se ponen al día los widgets. Ninguna de estas cosas sale a internet ni despierta al móvil. */
object ProgramacionEscritorio {

    /**
     * Al arrancar la app (`AppConjunta.onCreate`): los widgets se pintan una vez (tapados: al arrancar, la app está
     * bloqueada), siguen a la app cuando se desbloquea y se bloquea, al ojo de Inicio y a la vista elegida, y se enteran
     * de cada cambio en lo que enseñan.
     */
    fun programar(app: AppConjunta) {
        app.servicio("escritorio.programado") {
            app.registerActivityLifecycleCallbacks(SeguirAlBloqueo(app))
            app.ambito.launch {
                merge(app.preferencias.importesOcultos.drop(1), app.preferencias.vista.drop(1)).collect { app.actualizarEscritorio() }
            }
            true
        }
        if (Widgets.hay(app)) {
            vigilar(app)
            TareasEscritorio.programarMedianoche(app)
            app.escritorio.pedir(inmediato = true)
        }
    }

    /**
     * Pinta de nuevo los widgets cuando cambia en Room algo que enseñan: cuentas y saldos, movimientos y su categoría,
     * precios, compras, cuadres y ETF. Es el aviso de cambios de Room, sin sondeos: no gasta nada mientras no cambia
     * nada. Se pone una vez por proceso, al arrancar si hay widgets o al poner el primero.
     */
    internal fun vigilar(app: AppConjunta) {
        app.servicio("escritorio.vigilancia") {
            app.ambito.launch {
                app.db.invalidationTracker.createFlow(*TABLAS, emitInitialState = false).collect { app.actualizarEscritorio() }
            }
        }
    }

    /** Las tablas de lo que enseñan los widgets. */
    private val TABLAS = arrayOf("accounts", "movements", "prices", "purchases", "holdings", "share_checks", "funds", "people")
}

/**
 * Sigue a la pantalla principal de la app para saber cuándo pueden verse cifras en los widgets ([VentanaCifras]): al
 * salir de ella desbloqueada se destapan, y pasado el margen del bloqueo se vuelven a tapar.
 */
private class SeguirAlBloqueo(private val app: AppConjunta) : Application.ActivityLifecycleCallbacks {

    private var tapar: Job? = null

    override fun onActivityStarted(activity: Activity) {
        if (activity !is MainActivity) return
        tapar?.cancel()
        app.escritorio.ventana.alVolver()
    }

    override fun onActivityStopped(activity: Activity) {
        // Al girar el móvil la pantalla se para y vuelve al momento: no es salir de la app.
        if (activity !is MainActivity || activity.isChangingConfigurations) return
        val servicio = app.escritorio
        val ahora = SystemClock.elapsedRealtime()
        servicio.ventana.alSalir(ahora, desbloqueada = !app.bloqueo.bloqueada)
        servicio.pedir(inmediato = true)
        val falta = servicio.ventana.tapanEn(ahora) ?: return
        if (!Widgets.hay(app)) return
        // Con la app viva, a su hora; si Android la para o la cierra antes, lo hace WorkManager (el proceso nuevo empieza
        // tapado).
        tapar = app.ambito.launch {
            delay(falta)
            app.escritorio.pedir(inmediato = true)
        }
        TareasEscritorio.programarTapar(app, falta)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}

/**
 * Los trabajos de WorkManager de los widgets, sin condiciones porque no usan la red: pintan con lo que ya hay en el
 * móvil. Ninguno despierta al móvil (no se usa `updatePeriodMillis`): Android los junta con sus ratos de trabajo.
 *
 * - **Medianoche**: al cambiar de día, para que «a estas alturas» y el mes sigan al calendario. Se vuelve a programar
 *   para la siguiente cada vez que corre.
 * - **Tapar**: al acabar el margen del bloqueo tras salir de la app, por si el proceso ya no está para hacerlo.
 */
internal object TareasEscritorio {
    const val MEDIANOCHE = "escritorio.medianoche"
    const val TAPAR = "escritorio.tapar"

    /** Un poco después de la medianoche de Madrid, por si el reloj del móvil va justo. */
    private const val MARGEN_MEDIANOCHE_S = 60L

    /** null en las pruebas con Robolectric, donde WorkManager no está inicializado. */
    private fun gestor(context: Context): WorkManager? = try {
        WorkManager.getInstance(context)
    } catch (_: IllegalStateException) {
        null
    }

    /** Lo que falta desde [ahora] hasta pasada la próxima medianoche de Madrid. */
    fun hastaMedianoche(ahora: ZonedDateTime): Duration {
        val enMadrid = ahora.withZoneSameInstant(AppConjunta.MADRID)
        val manana = enMadrid.toLocalDate().plusDays(1).atStartOfDay(AppConjunta.MADRID)
        return Duration.between(enMadrid, manana).plusSeconds(MARGEN_MEDIANOCHE_S)
    }

    fun programarMedianoche(context: Context, politica: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val espera = hastaMedianoche(ZonedDateTime.now(AppConjunta.MADRID))
        val trabajo = OneTimeWorkRequestBuilder<TrabajoEscritorio>()
            .setInitialDelay(espera.toMillis(), TimeUnit.MILLISECONDS)
            .addTag(MEDIANOCHE)
            .build()
        gestor(context)?.enqueueUniqueWork(MEDIANOCHE, politica, trabajo)
    }

    fun programarTapar(context: Context, enMs: Long) {
        val trabajo = OneTimeWorkRequestBuilder<TrabajoEscritorio>()
            .setInitialDelay(enMs, TimeUnit.MILLISECONDS)
            .addTag(TAPAR)
            .build()
        gestor(context)?.enqueueUniqueWork(TAPAR, ExistingWorkPolicy.REPLACE, trabajo)
    }

    fun cancelar(context: Context) {
        gestor(context)?.apply {
            cancelUniqueWork(MEDIANOCHE)
            cancelUniqueWork(TAPAR)
        }
    }
}

/** Pinta los widgets con las cifras de ahora. Se puede repetir sin más: solo vuelve a pintar. */
class TrabajoEscritorio(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppConjunta ?: return Result.failure()
        if (!Widgets.hay(app)) return Result.success()
        app.escritorio.actualizarAhora()
        // El de medianoche deja programado el de la siguiente.
        if (TareasEscritorio.MEDIANOCHE in tags) TareasEscritorio.programarMedianoche(app, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
