package es.carteraconjunta.app.bancos

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.core.content.edit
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
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.EstadoCuenta
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lectura en segundo plano (WorkManager): de todas las cuentas o, si lleva [TrabajoBancos.CUENTA], solo de esa. La de
 * una cuenta deja en su salida cómo fue ([TrabajoBancos.OK], [TrabajoBancos.PROBLEMA] y [TrabajoBancos.HECHA]) para que
 * su pantalla lo diga. La diaria, al terminar, deja fijada la hora de la siguiente.
 */
class TrabajoLecturaBancos(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        val presencia = inputData.getBoolean(TrabajoBancos.PRESENCIA, false)
        val cuenta = inputData.getString(TrabajoBancos.CUENTA)
        val antiguas = inputData.getBoolean(TrabajoBancos.SOLO_ANTIGUAS, false)
        // La diaria lleva su marca; la de versiones anteriores no llevaba nada.
        val diaria = inputData.getBoolean(TrabajoBancos.ES_DIARIA, false) || (cuenta == null && !presencia && !antiguas)
        // Cuándo corre de verdad la diaria, para *Ajustes* → *Estado de este móvil*: Android la retrasa a su gusto.
        if (diaria) es.carteraconjunta.app.avisos.MarcasDeFondo(app).anotarLectura()
        try {
            if (!app.preferencias.configurada) return Result.success()
            val cabeceras = if (presencia) ServicioBancos.cabecerasPresencia() else null
            if (cuenta == null) {
                app.bancos.leerTodas(cabeceras, antiguedad = if (antiguas) TrabajoBancos.ANTIGUEDAD_AL_ABRIR else null)
                // Los fallos quedan en sync_runs y se reintentan en la pasada siguiente: no hace falta que WorkManager repita.
                return Result.success()
            }
            val r = app.bancos.leerCuenta(cuenta, cabeceras) ?: return Result.success()
            return Result.success(
                workDataOf(TrabajoBancos.OK to r.ok, TrabajoBancos.PROBLEMA to r.problemas.firstOrNull(), TrabajoBancos.HECHA to app.ahora()),
            )
        } finally {
            // Una tarea periódica de un día se va retrasando: cada ejecución deja fijada la hora de la siguiente.
            if (diaria) TrabajoBancos.programarDiaria(app, desdeLaTarea = true)
        }
    }
}

/**
 * Cuándo se lee: una vez al día (el móvil de la persona 1 por la mañana y el de la persona 2 por la tarde, para que
 * cada cuenta se lea dos veces al día sin pasar del cupo de lecturas de fondo del banco), siempre a la misma hora, y al
 * abrir la app las cuentas que nadie ha leído en [ANTIGUEDAD_AL_ABRIR] (su `last_sync` es común a los dos móviles). Todas
 * esperan a tener red.
 */
object TrabajoBancos {
    const val DIARIA = "bancos.diaria"
    const val AHORA = "bancos.ahora"
    const val PRESENCIA = "presencia"

    /** Entrada de la lectura diaria: al terminar deja fijada la hora de la siguiente. */
    const val ES_DIARIA = "diaria"

    /** Entrada de la lectura al abrir la app: solo las cuentas que nadie ha leído en [ANTIGUEDAD_AL_ABRIR]. */
    const val SOLO_ANTIGUAS = "solo_antiguas"

    /** Entrada y salida de la lectura de una sola cuenta. */
    const val CUENTA = "cuenta"
    const val OK = "ok"
    const val PROBLEMA = "problema"
    const val HECHA = "hecha"

    /** El trabajo único de la lectura de una cuenta: uno por cuenta, para que leer una no deje esperando a otra. */
    fun deCuenta(cuentaId: String) = "bancos.cuenta.$cuentaId"

    val HORA_P1: LocalTime = LocalTime.of(8, 0)
    val HORA_P2: LocalTime = LocalTime.of(19, 0)

    /**
     * Al abrir la app se leen las cuentas que nadie (ni este móvil ni el otro) ha leído en este tiempo: con las dos
     * diarias y las del otro móvil, así no se pasa de las lecturas al día que permite el banco.
     */
    val ANTIGUEDAD_AL_ABRIR: Duration = Duration.ofHours(6)

    /** Entre dos intentos al abrir la app en este móvil, aunque fallen (un banco con su límite de lecturas, sin red). */
    val ENTRE_INTENTOS_AL_ABRIR: Duration = Duration.ofHours(1)

    private val registrado = AtomicBoolean(false)

    private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun programar(app: AppConjunta) {
        if (registrado.compareAndSet(false, true)) {
            // Al volver a la app (MainActivity visible), lectura con el usuario delante de las cuentas que lo necesitan.
            app.registerActivityLifecycleCallbacks(object : CallbacksVacios() {
                override fun onActivityStarted(activity: Activity) {
                    if (activity is MainActivity) leerSiHaceFalta(app)
                }
            })
        }
        programarDiaria(app)
    }

    /**
     * Lectura diaria a la hora de este móvil, fijada con `setNextScheduleTimeOverride` (como `TrabajoWifi`): una tarea
     * periódica de un día cuenta desde que termina la anterior y se va retrasando. Sin persona elegida todavía, se
     * programa en el siguiente arranque.
     *
     * Al arrancar solo la programa si no lo estaba, o si cambió la hora (otra persona): actualizarla justo cuando Android
     * despierta la app para ejecutarla la aplazaría al día siguiente. Desde la propia tarea ([desdeLaTarea]) sí se
     * actualiza: vale para su siguiente ejecución.
     */
    fun programarDiaria(app: AppConjunta, desdeLaTarea: Boolean = false) {
        val yo = app.preferencias.yo ?: return
        val hora = if (yo == Persona.P1) HORA_P1 else HORA_P2
        val siguiente = proximaVez(hora, ZonedDateTime.now(AppConjunta.MADRID))
        val peticion = PeriodicWorkRequestBuilder<TrabajoLecturaBancos>(1, TimeUnit.DAYS)
            .setNextScheduleTimeOverride(siguiente.toInstant().toEpochMilli())
            .setInputData(workDataOf(ES_DIARIA to true))
            .setConstraints(conRed)
            .build()
        val prefs = app.getSharedPreferences(PREFERENCIAS, Context.MODE_PRIVATE)
        val otraHora = prefs.getString(HORA_PROGRAMADA, null) != hora.toString()
        val siYaExiste = if (desdeLaTarea || otraHora) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        val trabajos = trabajos(app) ?: return
        trabajos.enqueueUniquePeriodicWork(DIARIA, siYaExiste, peticion)
        if (otraHora) prefs.edit { putString(HORA_PROGRAMADA, hora.toString()) }
    }

    /** Lectura ya de todas las cuentas, con el usuario delante (botón *Actualizar*). No duplica una en marcha o esperando red. */
    fun leerAhora(app: AppConjunta) = encolarAhora(app, soloAntiguas = false)

    private fun encolarAhora(app: AppConjunta, soloAntiguas: Boolean) {
        val peticion = OneTimeWorkRequestBuilder<TrabajoLecturaBancos>()
            .setInputData(workDataOf(PRESENCIA to true, SOLO_ANTIGUAS to soloAntiguas))
            .setConstraints(conRed)
            .build()
        trabajos(app)?.enqueueUniqueWork(AHORA, ExistingWorkPolicy.KEEP, peticion)
    }

    /**
     * *Leer ahora* en la pantalla de una cuenta: solo esa, con el usuario delante. No duplica una lectura de esa cuenta
     * que esté en marcha o esperando red, ni toca la de todas ([AHORA]).
     */
    fun leerCuenta(app: AppConjunta, cuentaId: String) {
        val peticion = OneTimeWorkRequestBuilder<TrabajoLecturaBancos>()
            .setInputData(workDataOf(PRESENCIA to true, CUENTA to cuentaId))
            .setConstraints(conRed)
            .build()
        trabajos(app)?.enqueueUniqueWork(deCuenta(cuentaId), ExistingWorkPolicy.KEEP, peticion)
    }

    /**
     * Al abrir la app o la pestaña: lee, con el usuario delante, las cuentas que nadie ha leído en [ANTIGUEDAD_AL_ABRIR]
     * ([hayQueLeer]). Lo que el otro móvil acaba de leer no se vuelve a pedir al banco.
     */
    fun leerSiHaceFalta(app: AppConjunta) {
        if (!app.preferencias.configurada) return
        app.ambito.launch {
            val repo = app.bancos.repo
            val ultimoIntento = repo.ultimaEjecucionAhora()?.startedAt
            val ahora = app.ahora()
            // Si el almacén de secretos no se puede leer, como si no hubiera sesión renovada: la lectura la saltaría igual.
            val renovada = { c: CuentaE ->
                runCatching { LectorBancos.sesionRenovada(c, app.bancos.sesiones.leer(c.id), Instant.ofEpochMilli(ahora)) }.getOrDefault(false)
            }
            if (hayQueLeer(repo.leerCuentas(), ultimoIntento, ahora, renovada)) encolarAhora(app, soloAntiguas = true)
        }
    }

    /**
     * Si al abrir la app hay que leer: alguna cuenta que nadie ha leído entera en [ANTIGUEDAD_AL_ABRIR] (o nunca), y este
     * móvil no lo ha intentado en [ENTRE_INTENTOS_AL_ABRIR] ([ultimoIntento], su última pasada de todas las cuentas). Una
     * caducada solo cuenta si ya tiene aquí su sesión renovada ([renovada], ver `LectorBancos.sesionRenovada`): sin ella la
     * lectura la saltaría, y como su `last_sync` no avanza, cada vez que se abre la app se encolaría una tarea para nada.
     */
    internal fun hayQueLeer(
        cuentas: List<CuentaE>,
        ultimoIntento: Long?,
        ahora: Long,
        renovada: (CuentaE) -> Boolean = { false },
    ): Boolean {
        val antiguas = cuentas
            .filter { it.status != EstadoCuenta.CADUCADA.id || renovada(it) }
            .any { c -> c.lastSync.let { it == null || ahora - it > ANTIGUEDAD_AL_ABRIR.toMillis() } }
        return antiguas && (ultimoIntento == null || ahora - ultimoIntento > ENTRE_INTENTOS_AL_ABRIR.toMillis())
    }

    /** Lo que falta hasta la próxima [hora] en Madrid (mañana si ya pasó hoy). */
    internal fun esperaHasta(hora: LocalTime, ahora: ZonedDateTime): Duration = Duration.between(ahora, proximaVez(hora, ahora))

    /** La próxima [hora] en Madrid, estrictamente después de [ahora] (mañana si ya pasó hoy). */
    internal fun proximaVez(hora: LocalTime, ahora: ZonedDateTime): ZonedDateTime {
        val enMadrid = ahora.withZoneSameInstant(AppConjunta.MADRID)
        val hoy = enMadrid.with(hora)
        return if (hoy.isAfter(enMadrid)) hoy else enMadrid.plusDays(1).with(hora)
    }

    /** null si WorkManager no está inicializado (en las pruebas con Robolectric que arrancan la app sin él). */
    private fun trabajos(app: AppConjunta): WorkManager? = try {
        WorkManager.getInstance(app)
    } catch (e: IllegalStateException) {
        null
    }

    private const val PREFERENCIAS = "bancos.programacion"
    private const val HORA_PROGRAMADA = "hora_diaria"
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
