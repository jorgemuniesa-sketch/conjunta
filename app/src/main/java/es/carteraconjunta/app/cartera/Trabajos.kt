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
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Precios de EODHD: una vez al día tras el cierre de Xetra y al abrir la app si falta el último cierre. */
class TrabajoPrecios(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? AppConjunta ?: return Result.failure()
        var seReintenta = false
        try {
            seReintenta = pasar(app) && runAttemptCount < MAX_REINTENTOS
            return if (seReintenta) Result.retry() else Result.success()
        } finally {
            // Una tarea periódica de un día se va retrasando: cada ejecución deja fijada la hora de la siguiente. No si va a
            // reintentarse, porque la hora fijada manda sobre el reintento, ni la que se pide al abrir la app.
            if (!seReintenta && AL_ABRIR !in tags) Tareas.programarPrecios(app, desdeLaTarea = true)
        }
    }

    /** Lee los cierres que falten y rehace lo que dependa de ellos. true si conviene reintentarlo en un rato. */
    private suspend fun pasar(app: AppConjunta): Boolean {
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
        return r.reintentar
    }

    companion object {
        private const val MAX_REINTENTOS = 3

        /** La marca de la lectura que se pide al abrir la app, que no es la diaria. */
        const val AL_ABRIR = "cartera.precios.al_abrir"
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
        try {
            app.panel.hacerFoto()
            return Result.success()
        } finally {
            Tareas.programarFoto(app, desdeLaTarea = true)
        }
    }
}

/** Cuándo se lanzan las tareas de la cartera. */
object Calendario {
    /** Tras el cierre de Xetra (17:30) y la publicación del cierre en EODHD (ver CalendarioXetra.CIERRE_DISPONIBLE). */
    val HORA_PRECIOS: LocalTime = LocalTime.of(18, 30)

    /** Por la noche, cuando ya han llegado los precios del día, y con margen para que un retraso no la pase al día siguiente. */
    val HORA_FOTO: LocalTime = LocalTime.of(22, 0)

    /** La próxima vez que el reloj de Madrid marque [hora] (hoy si aún no ha pasado, si no mañana), también con el cambio de hora. */
    fun proximaVez(ahora: ZonedDateTime, hora: LocalTime): ZonedDateTime {
        val madrid = ahora.withZoneSameInstant(AppConjunta.MADRID)
        val hoy = madrid.with(hora)
        return if (hoy.isAfter(madrid)) hoy else madrid.plusDays(1).with(hora)
    }
}

internal object Tareas {
    const val PRECIOS_DIARIOS = "cartera.precios.diario"
    const val PRECIOS_AL_ABRIR = TrabajoPrecios.AL_ABRIR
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

    /** Al arrancar la app: las dos tareas diarias, si no lo estaban ya. */
    fun programarDiarias(context: Context) {
        val wm = gestor(context) ?: return
        wm.cancelUniqueWork(FOTO_DIARIA_ANTERIOR)
        programarPrecios(context)
        programarFoto(context)
    }

    /**
     * Los precios, siempre a [Calendario.HORA_PRECIOS]. La hora se fija con `setNextScheduleTimeOverride` (como
     * `TrabajoAvisos`): una tarea periódica de un día cuenta desde que termina la anterior, así que un retraso se
     * quedaba para siempre y los precios de la tarde acababan leyéndose por la mañana. Al arrancar la app no se toca la
     * que haya; desde la propia tarea ([desdeLaTarea]) se deja fijada la siguiente.
     */
    fun programarPrecios(context: Context, ahora: ZonedDateTime = ZonedDateTime.now(AppConjunta.MADRID), desdeLaTarea: Boolean = false) {
        val peticion = PeriodicWorkRequestBuilder<TrabajoPrecios>(1, TimeUnit.DAYS)
            .setNextScheduleTimeOverride(Calendario.proximaVez(ahora, Calendario.HORA_PRECIOS).toInstant().toEpochMilli())
            .setConstraints(conRed)
            .build()
        gestor(context)?.enqueueUniquePeriodicWork(PRECIOS_DIARIOS, siYaExiste(desdeLaTarea), peticion)
    }

    /** La foto, siempre a [Calendario.HORA_FOTO], fijada igual que [programarPrecios]. */
    fun programarFoto(context: Context, ahora: ZonedDateTime = ZonedDateTime.now(AppConjunta.MADRID), desdeLaTarea: Boolean = false) {
        val peticion = PeriodicWorkRequestBuilder<TrabajoFoto>(1, TimeUnit.DAYS)
            .setNextScheduleTimeOverride(Calendario.proximaVez(ahora, Calendario.HORA_FOTO).toInstant().toEpochMilli())
            .build()
        gestor(context)?.enqueueUniquePeriodicWork(FOTO_DIARIA, siYaExiste(desdeLaTarea), peticion)
    }

    private fun siYaExiste(desdeLaTarea: Boolean) =
        if (desdeLaTarea) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP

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
                    OneTimeWorkRequestBuilder<TrabajoPrecios>().setConstraints(conRed).addTag(TrabajoPrecios.AL_ABRIR).build(),
                )
            }
        }
        app.panel.hacerFoto()
    }
}
