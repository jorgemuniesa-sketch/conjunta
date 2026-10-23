package es.carteraconjunta.app.cartera

import android.content.Context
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
import es.carteraconjunta.core.precios.PlanificadorPrecios
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Precios de EODHD: una vez al día tras el cierre de Xetra y al abrir la app si falta el último cierre. */
class TrabajoPrecios(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppConjunta ?: return Result.failure()
        val r = app.pasadaPrecios.ejecutar(Instant.now())
        if (r.guardados > 0) {
            // Las compras sin precio se recalculan cuando llega el cierre de su día, y la foto de hoy pasa a llevarlo:
            // así el día tiene su cierre aunque la tarea de la noche se retrase hasta el día siguiente.
            // La de un día pasado que se hizo sin su cierre (EODHD lo publicó tarde y la de las 22:00 se quedó con el de la
            // víspera) se rehace con él.
            Inversiones.recalcular(app)
            app.panel.rehacerFotos(r.dias)
            app.panel.hacerFoto()
        }
        return if (r.reintentar && runAttemptCount < MAX_REINTENTOS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_REINTENTOS = 3
    }
}

/**
 * Foto diaria del patrimonio, por la noche. La fecha la pone la propia foto con el día de Madrid del momento en que
 * se hace: si Android retrasa la tarea hasta pasada la medianoche, es la primera foto del día nuevo (que las
 * siguientes de ese día sustituyen), nunca una foto de ayer con los datos de hoy.
 */
class TrabajoFoto(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppConjunta ?: return Result.failure()
        app.panel.hacerFoto()
        return Result.success()
    }
}

/** Cuándo se lanzan las tareas de la cartera. */
object Calendario {
    /** Tras el cierre de Xetra (17:30) y la publicación del cierre en EODHD (ver CalendarioXetra.CIERRE_DISPONIBLE). */
    val HORA_PRECIOS: LocalTime = LocalTime.of(18, 30)

    /**
     * Por la noche, cuando ya han llegado los precios del día. A las 22:00 y no más tarde: la tarea se repite cada 24
     * horas de reloj, así que el cambio de hora la mueve una hora (a las 21:00 o a las 23:00). Programada a las 23:00
     * en invierno, en verano corría a las 00:00 y la foto caía en el día siguiente.
     */
    val HORA_FOTO: LocalTime = LocalTime.of(22, 0)

    /** Tiempo hasta la próxima vez que el reloj de Madrid marque [hora] (hoy si aún no ha pasado, si no mañana). */
    fun retrasoHasta(ahora: ZonedDateTime, hora: LocalTime): Duration {
        val madrid = ahora.withZoneSameInstant(AppConjunta.MADRID)
        var objetivo = madrid.with(hora)
        if (!objetivo.isAfter(madrid)) objetivo = objetivo.plusDays(1)
        return Duration.between(madrid, objetivo)
    }
}

internal object Tareas {
    const val PRECIOS_DIARIOS = "cartera.precios.diario"
    const val PRECIOS_AL_ABRIR = "cartera.precios.al_abrir"
    const val FOTO_DIARIA = "cartera.foto.noche"

    /** La tarea de la foto de las versiones anteriores, programada a las 23:00: se quita para programar la de ahora. */
    private const val FOTO_DIARIA_ANTERIOR = "cartera.foto.diaria"

    private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** null en las pruebas con Robolectric, donde WorkManager no está inicializado. */
    fun gestor(context: Context): WorkManager? = try {
        WorkManager.getInstance(context)
    } catch (_: IllegalStateException) {
        null
    }

    fun programarDiarias(context: Context) {
        val wm = gestor(context) ?: return
        val ahora = ZonedDateTime.now(AppConjunta.MADRID)
        val precios = PeriodicWorkRequestBuilder<TrabajoPrecios>(1, TimeUnit.DAYS)
            .setInitialDelay(Calendario.retrasoHasta(ahora, Calendario.HORA_PRECIOS))
            .setConstraints(conRed)
            .build()
        wm.enqueueUniquePeriodicWork(PRECIOS_DIARIOS, ExistingPeriodicWorkPolicy.KEEP, precios)
        val foto = PeriodicWorkRequestBuilder<TrabajoFoto>(1, TimeUnit.DAYS)
            .setInitialDelay(Calendario.retrasoHasta(ahora, Calendario.HORA_FOTO))
            .build()
        wm.cancelUniqueWork(FOTO_DIARIA_ANTERIOR)
        wm.enqueueUniquePeriodicWork(FOTO_DIARIA, ExistingPeriodicWorkPolicy.KEEP, foto)
    }

    /**
     * Al abrir la app: precios solo si falta algún cierre y queda cupo, y la foto de hoy, que se rehace con lo que
     * haya cambiado desde la anterior (si no ha cambiado nada, no se escribe).
     */
    suspend fun alAbrir(app: AppConjunta): Unit = withContext(Dispatchers.IO) {
        val repo = app.precios
        val ahora = Instant.now()
        // Si las claves no se pueden descifrar, Ajustes ya lo avisa: aquí solo no se piden precios.
        val conClave = try {
            !app.secretos.tokenEodhd().isNullOrBlank()
        } catch (_: Exception) {
            false
        }
        if (conClave) {
            val hechas = ContadorPreferencias(app).hechas(PlanificadorPrecios.diaDelContador(ahora))
            val plan = PlanificadorPrecios.planificar(
                repo.fondos(), repo.ultimasFechas(), ahora, PlanificadorPrecios.presupuestoRestante(hechas),
                MemoriaSinCierrePreferencias(app).pedidos(),
            )
            if (plan.peticiones.isNotEmpty()) {
                gestor(app)?.enqueueUniqueWork(
                    PRECIOS_AL_ABRIR,
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<TrabajoPrecios>().setConstraints(conRed).build(),
                )
            }
        }
        app.panel.hacerFoto()
    }
}
