package es.carteraconjunta.app.notificaciones

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.cartera.SavebackApp
import es.carteraconjunta.core.notificaciones.Capturas
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.LectorNotificaciones
import es.carteraconjunta.core.notificaciones.Lectura
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/*
 * Puntos de enganche del módulo de notificaciones: leer en este móvil las notificaciones de Trade Republic (y las de
 * Google Wallet de su tarjeta) para poner el comercio en los movimientos que el banco da sin concepto.
 *
 * - El servicio que escucha es [EscuchaNotificaciones] (en el manifiesto, en su bloque).
 * - [Notificaciones.ponerConceptos] se llama antes de recategorizar (`Categorizacion.recalcular`): así cada lectura del
 *   banco y cada paso de cambios del otro móvil ponen los conceptos que falten.
 * - La pantalla de Ajustes es [PantallaNotificaciones], con [estadoEnAjustes] para su fila del menú; el detalle de un
 *   movimiento enseña [FilaConceptoDeNotificacion]; la pantalla de una cuenta de Trade Republic, [AvisoSinConcepto].
 */

/** Clave del repositorio en [AppConjunta.servicio]: una prueba puede crearlo antes con otro almacén. */
const val CLAVE_REPO = "notificaciones.repo"

val AppConjunta.notificaciones: RepositorioNotificaciones
    get() = servicio(CLAVE_REPO) {
        RepositorioNotificaciones(db, AlmacenNotificaciones(SoporteCifrado(this)), { preferencias.yo }, { preferencias.origen }, ::ahora)
    }

object Notificaciones {

    /** Trabajo único de WorkManager que pone los conceptos tras llegar notificaciones. */
    const val TRABAJO = "notificaciones.conceptos"

    /**
     * Espera antes de emparejar: Trade Republic y Google Wallet avisan del mismo pago casi a la vez, y así se juntan
     * antes. Si llegan varias seguidas, va una sola pasada.
     */
    private const val ESPERA_S = 20L

    /** Lo más que se espera a WorkManager al pedir la pasada (es una consulta a su base de datos). */
    private const val ESPERA_WORKMANAGER_S = 10L

    /**
     * Lo que hace el servicio con una notificación de Trade Republic o de Google Wallet: la lee, guarda lo justo y deja
     * a WorkManager el emparejado. Sin la app configurada no hace nada.
     */
    fun recibir(app: AppConjunta, fuente: FuenteNotificacion, claveAndroid: String, hora: Long, titulo: String?, texto: String?) {
        if (!app.preferencias.configurada) return
        app.ambito.launch {
            val lectura = LectorNotificaciones.leer(fuente, titulo, texto)
            // Solo una huella del texto, nunca el texto: distingue dos pagos iguales que la app avisa con la misma clave.
            app.notificaciones.anotar(fuente, claveAndroid, hora, lectura, Capturas.huella("${titulo.orEmpty()}\n${texto.orEmpty()}"))
            // Un Saveback invertido no tiene movimiento: lo apunta la cartera (si su persona elige ETF, es una compra).
            (lectura as? Lectura.Entendida)?.let { runCatching { SavebackApp.alLeerNotificacion(app, it.leida, hora) } }
            programar(app)
        }
    }

    /**
     * Pide la pasada que pone los conceptos, en segundo plano y sin necesitar red. Nunca hay más de una esperando: si
     * ya hay una que no ha empezado, esa verá también lo que acaba de llegar (se guarda antes de llamar aquí); si hay
     * una en marcha, que pudo leer antes de que llegara, va otra detrás. Así no se encadena una por notificación y
     * ninguna se queda sin su pasada. Mira el estado de WorkManager: fuera del hilo de la pantalla.
     */
    fun programar(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper() && app is AppConjunta) {
            app.ambito.launch { pedirPasada(app) }
        } else {
            pedirPasada(app ?: context)
        }
    }

    /** De una en una: dos notificaciones a la vez no ven las dos «ninguna esperando» y piden dos. */
    @Synchronized
    private fun pedirPasada(context: Context) {
        // Si WorkManager aún no está listo (una prueba sin él), lo hará la siguiente lectura del banco.
        runCatching {
            val trabajos = WorkManager.getInstance(context)
            // Si no se puede saber cómo están, una detrás de lo que haya: puede sobrar una pasada, pero no falta ninguna.
            val estados = runCatching {
                trabajos.getWorkInfosForUniqueWork(TRABAJO).get(ESPERA_WORKMANAGER_S, TimeUnit.SECONDS).map { it.state }
            }.getOrNull()
            val politica = if (estados == null) ExistingWorkPolicy.APPEND_OR_REPLACE else politicaPara(estados) ?: return
            val peticion = OneTimeWorkRequestBuilder<TrabajoConceptos>().setInitialDelay(ESPERA_S, TimeUnit.SECONDS).build()
            trabajos.enqueueUniqueWork(TRABAJO, politica, peticion).result.get(ESPERA_WORKMANAGER_S, TimeUnit.SECONDS)
        }
    }

    /**
     * Qué hacer con una pasada nueva según cómo están las de antes: nada si alguna aún no ha empezado (la verá), una
     * detrás si solo hay una en marcha, y una nueva si no queda ninguna por hacer.
     */
    internal fun politicaPara(estados: List<WorkInfo.State>): ExistingWorkPolicy? = when {
        estados.any { it == WorkInfo.State.ENQUEUED || it == WorkInfo.State.BLOCKED } -> null
        estados.any { it == WorkInfo.State.RUNNING } -> ExistingWorkPolicy.APPEND_OR_REPLACE
        else -> ExistingWorkPolicy.REPLACE
    }

    /** Pone los conceptos que falten antes de recategorizar. Lo llama `Categorizacion.recalcular`. */
    suspend fun ponerConceptos(app: AppConjunta) {
        if (!app.preferencias.configurada) return
        runCatching { app.notificaciones.ponerConceptos() }
    }

    /**
     * Al abrir la app: si este móvil deja leer las notificaciones y el servicio no está enganchado, le pide a Android que
     * lo enganche. Tras actualizar la app, o si el sistema lo ha parado para ahorrar batería, el permiso sigue puesto pero
     * el servicio puede quedarse sin enganchar y no recibir nada; al volver, repasa las que siguen en la barra. Después,
     * pone los conceptos que ya se puedan poner.
     */
    fun alAbrir(app: AppConjunta) {
        if (!app.preferencias.configurada || !activadas(app)) return
        if (!EscuchaNotificaciones.enMarcha.value) reenganchar(app)
        programar(app)
    }

    /**
     * Si se le puede pedir a Android que vuelva a enganchar el servicio: desde Android 14. Antes solo hacía caso al propio
     * servicio, y lo que queda es quitar el permiso y volver a darlo.
     */
    fun sePuedeReenganchar(api: Int = Build.VERSION.SDK_INT): Boolean = api >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /**
     * Le pide a Android que vuelva a enganchar el servicio que lee las notificaciones. Android no hace caso a
     * `requestRebind` si antes nadie ha pedido soltarlo, así que se piden las dos cosas seguidas.
     */
    fun reenganchar(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val componente = ComponentName(context, EscuchaNotificaciones::class.java)
        runCatching {
            NotificationListenerService.requestUnbind(componente)
            NotificationListenerService.requestRebind(componente)
        }
    }

    /** Si este móvil deja a la app leer las notificaciones (el ajuste del sistema). */
    fun activadas(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            ?.isNotificationListenerAccessGranted(ComponentName(context, EscuchaNotificaciones::class.java)) == true

    /**
     * Abre el ajuste del móvil que deja leer las notificaciones: el de esta app si el móvil lo tiene, si no la lista.
     * Devuelve false si el móvil no tiene ninguno de los dos.
     */
    fun abrirAjusteDelSistema(context: Context): Boolean {
        val componente = ComponentName(context, EscuchaNotificaciones::class.java).flattenToString()
        val intentos = listOf(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, componente),
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )
        return intentos.any { abrir(context, it) }
    }

    /** Abre la información de la app, donde se permiten los ajustes restringidos de una app instalada fuera de la tienda. */
    fun abrirInformacionDeLaApp(context: Context): Boolean =
        abrir(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))

    private fun abrir(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}

/** Pasada en segundo plano que pone los conceptos y, si ha escrito alguno, recategoriza. No sale a internet. */
class TrabajoConceptos(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.preferencias.configurada) return Result.success()
        val escritos = runCatching { app.notificaciones.ponerConceptos() }.getOrDefault(0)
        if (escritos > 0) app.alCambiarMovimientos()
        return Result.success()
    }
}

/**
 * Lo que cada móvil recuerda de las notificaciones y no viaja: si ya se ha propuesto activarlas en la pantalla de la
 * cuenta de Trade Republic (se propone una vez).
 */
class PreferenciasNotificaciones(context: Context) {
    private val prefs = context.getSharedPreferences("notificaciones", Context.MODE_PRIVATE)
    private val propuesta = MutableStateFlow(prefs.getBoolean(CLAVE_PROPUESTA, false))

    /** true si ya se propuso activarlas y se dijo «Ahora no» (o se activaron). */
    val propuestaCerrada: StateFlow<Boolean> = propuesta.asStateFlow()

    fun cerrarPropuesta() {
        prefs.edit { putBoolean(CLAVE_PROPUESTA, true) }
        propuesta.value = true
    }

    private companion object {
        const val CLAVE_PROPUESTA = "propuesta_cerrada"
    }
}

val AppConjunta.preferenciasNotificaciones: PreferenciasNotificaciones
    get() = servicio("notificaciones.preferencias") { PreferenciasNotificaciones(this) }
