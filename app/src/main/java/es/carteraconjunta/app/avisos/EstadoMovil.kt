package es.carteraconjunta.app.avisos

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.content.edit
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.BuildInfo
import es.carteraconjunta.app.bancos.TrabajoBancos
import es.carteraconjunta.app.notificaciones.EscuchaNotificaciones
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.notificaciones.notificaciones
import es.carteraconjunta.app.sincronizacion.EstadoSincronizacion
import es.carteraconjunta.app.sincronizacion.MotivoFallo
import es.carteraconjunta.app.sincronizacion.Via
import es.carteraconjunta.app.sincronizacion.emparejado
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.LectorCallado
import es.carteraconjunta.core.avisos.NivelUso
import es.carteraconjunta.core.avisos.ReglasEstado
import es.carteraconjunta.core.avisos.VersionApp
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime

/** Un turno de la sincronización por la wifi de casa: cuándo corrió de verdad y si llegó a tiempo de buscar al otro. */
data class TurnoWifi(val cuando: Long, val aTiempo: Boolean)

/**
 * Cuándo corrieron de verdad las tareas de fondo de este móvil: la lectura diaria de los bancos y el último turno de la
 * wifi. Android las retrasa a su gusto (más cuanto menos se abre la app) y esto es lo único que dice si lo está
 * haciendo. Preferencias propias del módulo: no viajan ni van en las copias. Las anotan las propias tareas (enganches en
 * `TrabajoLecturaBancos` y `TrabajoWifi`).
 */
class MarcasDeFondo(context: Context) {
    private val prefs = context.getSharedPreferences("avisos_fondo", Context.MODE_PRIVATE)

    fun anotarLectura(cuando: Long = System.currentTimeMillis()) = prefs.edit { putLong(LECTURA, cuando) }

    /** La última lectura diaria de los bancos en segundo plano; null si aún no ha corrido ninguna. */
    fun ultimaLectura(): Long? = prefs.getLong(LECTURA, 0L).takeIf { it > 0 }

    fun anotarTurnoWifi(aTiempo: Boolean, cuando: Long = System.currentTimeMillis()) = prefs.edit {
        putLong(TURNO, cuando)
        putBoolean(TURNO_A_TIEMPO, aTiempo)
    }

    fun ultimoTurno(): TurnoWifi? =
        prefs.getLong(TURNO, 0L).takeIf { it > 0 }?.let { TurnoWifi(it, prefs.getBoolean(TURNO_A_TIEMPO, true)) }

    private companion object {
        const val LECTURA = "lectura"
        const val TURNO = "turno_wifi"
        const val TURNO_A_TIEMPO = "turno_wifi_a_tiempo"
    }
}

/**
 * La versión de la app de cada móvil, en `shared_settings` (`avisos.version:<persona>`): cada móvil apunta la suya al
 * arrancar, solo si ha cambiado, y le llega al otro al sincronizar. Con versiones distintas de la base de datos ya no se
 * pasan cambios: entonces la del otro la dice el intento fallido (`UltimaSincronizacion.appOtro`).
 */
object VersionesDeLaApp {
    const val PREFIJO = "avisos.version:"

    suspend fun anotar(app: AppConjunta) {
        val yo = app.preferencias.yo ?: return
        val version = runCatching { BuildInfo.versionName(app) }.getOrNull()?.takeIf { it.isNotBlank() && it != "?" } ?: return
        app.ajustesCompartidos.esperar()
        app.ajustesCompartidos.guardar(PREFIJO + yo.id, version)
    }

    fun de(valores: Map<String, String>, persona: Persona): String? = valores[PREFIJO + persona.id]
}

/** Lo que, de [EstadoMovil], pide atención, de lo más grave a lo menos. */
enum class Problema {
    VERSION, VPN, RESTRINGIDA, LECTOR_PARADO, LECTOR_CALLADO, LECTURA_PARADA, LECTURA_TARDE, TURNO_TARDE, BATERIA;

    /** Lo que ya dice su propia fila de Ajustes (Notificaciones de Trade Republic): la del estado del móvil no lo repite. */
    val deOtraFila: Boolean get() = this == LECTOR_PARADO || this == LECTOR_CALLADO
}

/**
 * Cómo está este móvil para que la app trabaje sola: solo lo que se sabe de verdad (lo que dice Android y lo que han
 * anotado las propias tareas). Sin Android: [leerEstadoMovil] lo rellena y aquí se decide qué pide atención.
 */
data class EstadoMovil(
    val ahora: Long,
    /** Fuera de la optimización de batería («Sin restricciones»). */
    val sinOptimizar: Boolean,
    /** El uso en segundo plano, prohibido («Restringida»). */
    val fondoRestringido: Boolean,
    /** Cómo trata Android a la app cuando no se usa; null si no lo ha dicho. Solo cuenta con la batería optimizada. */
    val nivel: NivelUso?,
    val conCuentas: Boolean,
    /** La última lectura diaria de los bancos en segundo plano, y a qué hora tocaba en este móvil. */
    val lectura: Long?,
    val horaLectura: LocalTime?,
    val emparejado: Boolean,
    val turno: TurnoWifi?,
    /** La última vez que se sincronizaron bien por la wifi; 0 si nunca. */
    val enCasa: Long,
    val vpn: Boolean,
    /** Si quien usa el móvil tiene su Trade Republic conectada. */
    val conTradeRepublic: Boolean,
    val permisoLector: Boolean,
    val lectorEnMarcha: Boolean,
    val ultimaNotificacion: Long?,
    val lectorCallado: LectorCallado?,
    val versionEste: String,
    /** La versión del otro móvil, si se sabe; [versionDistinta], si se sabe que no es la misma (aunque no cuál es). */
    val versionOtro: String?,
    val versionDistinta: Boolean,
    /** El nombre de la otra persona. */
    val otro: String?,
    /** Lo que lleva en marcha el proceso de la app ([ArranqueDelProceso]). */
    val enMarchaDesdeMs: Long = Long.MAX_VALUE,
) {
    /**
     * El servicio de las notificaciones no está enganchado, pero la app acaba de arrancar: Android lo engancha unos
     * segundos después ([MARGEN_LECTOR_MS]), y hasta entonces no se da por parado.
     */
    val lectorArrancando: Boolean get() = permisoLector && !lectorEnMarcha && enMarchaDesdeMs < MARGEN_LECTOR_MS

    /** Lo tarde que corrió la última lectura de fondo; null si no se sabe. */
    val retrasoLectura get() = if (lectura != null && horaLectura != null) ReglasEstado.retraso(lectura, horaLectura, AppConjunta.MADRID) else null

    val lecturaParada: Boolean get() = conCuentas && lectura != null && ReglasEstado.diariaParada(lectura, ahora)
    val lecturaTarde: Boolean get() = conCuentas && !lecturaParada && (retrasoLectura?.let { it > ReglasEstado.RETRASO_NORMAL } == true)
    val turnoTarde: Boolean get() = emparejado && turno != null && !turno.aTiempo

    /**
     * La VPN puede ser lo que impide encontrarse en casa: está puesta y no os habéis encontrado en la wifi en
     * [ReglasEstado.DIARIA_PARADA]. Muchas VPN dejan pasar la red de casa: si os habéis encontrado hace poco, no se culpa.
     */
    val vpnEstorba: Boolean get() = emparejado && vpn && (enCasa <= 0 || ReglasEstado.diariaParada(enCasa, ahora))

    /** La batería optimizada hace daño: Android ya retrasa las tareas o tiene la app como poco usada. */
    val bateriaRetrasa: Boolean get() = !sinOptimizar && (nivel?.retrasa == true || lecturaParada || lecturaTarde || turnoTarde)

    val problemas: List<Problema>
        get() = buildList {
            if (versionDistinta) add(Problema.VERSION)
            if (vpnEstorba) add(Problema.VPN)
            if (fondoRestringido) add(Problema.RESTRINGIDA)
            if (permisoLector && !lectorEnMarcha && !lectorArrancando) add(Problema.LECTOR_PARADO)
            if (permisoLector && lectorEnMarcha && lectorCallado != null) add(Problema.LECTOR_CALLADO)
            if (lecturaParada) add(Problema.LECTURA_PARADA)
            if (lecturaTarde) add(Problema.LECTURA_TARDE)
            if (turnoTarde) add(Problema.TURNO_TARDE)
            if (!fondoRestringido && bateriaRetrasa) add(Problema.BATERIA)
        }

    companion object {
        /** Lo que se le da a Android, tras arrancar la app, para enganchar el servicio de las notificaciones. */
        const val MARGEN_LECTOR_MS = 15_000L
    }
}

/** Cuánto lleva en marcha el proceso de la app, con el reloj que no se para al dormir el móvil. */
internal object ArranqueDelProceso {
    /** Solo para las pruebas y las capturas: lo que se dice que lleva, fijo. */
    var fijo: Long? = null

    fun msEnMarcha(): Long = fijo
        ?: runCatching { SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime() }.getOrNull()?.takeIf { it >= 0 }
        ?: Long.MAX_VALUE
}

/** Lee el estado de este móvil. Lee Room, el almacén cifrado y el sistema: fuera del hilo de la pantalla. */
internal suspend fun leerEstadoMovil(app: AppConjunta, ahora: Long = System.currentTimeMillis()): EstadoMovil {
    val yo = app.preferencias.yo
    val cuentas = app.db.bancos().leerCuentas().filter { !it.borrado }
    val conTradeRepublic = yo != null && cuentas.any { Cuenta.esTradeRepublic(it.bank) && it.owner == Titular.de(yo).id }
    val marcas = MarcasDeFondo(app)
    val sincronizacion = EstadoSincronizacion(app)
    val ultimoIntento = sincronizacion.ultima()
    val emparejado = app.emparejado()
    val permiso = Notificaciones.activadas(app)
    val activo = MemoriaAvisos(app).lectorDesde(permiso, ahora).takeIf { it > 0 }
    val ultimaNotificacion = app.notificaciones.capturas.value.ultima
    val callado = yo?.let { ReglasEstado.lectorCallado(permiso, ultimaNotificacion, activo, sinConceptoDeTradeRepublic(app.db, it), ahora, AppConjunta.MADRID) }
    val este = runCatching { BuildInfo.versionName(app) }.getOrDefault("")
    // Con otra versión de la base de datos no se pasan cambios: la que se apuntó en shared_settings puede ser vieja.
    val atascada = emparejado && ultimoIntento?.ok == false && ultimoIntento.motivo == MotivoFallo.VERSION
    val otro = if (atascada) ultimoIntento?.appOtro else yo?.otra?.let { versionDelOtro({ app.ajustesCompartidos.esperar() }, it) }
    return EstadoMovil(
        ahora = ahora,
        sinOptimizar = sinOptimizar(app),
        fondoRestringido = fondoRestringido(app),
        nivel = nivelSinUsar(app, ahora),
        conCuentas = cuentas.isNotEmpty(),
        lectura = marcas.ultimaLectura(),
        horaLectura = yo?.let { if (it == Persona.P1) TrabajoBancos.HORA_P1 else TrabajoBancos.HORA_P2 },
        emparejado = emparejado,
        turno = marcas.ultimoTurno(),
        enCasa = sincronizacion.bienPor(Via.WIFI),
        vpn = conVpn(app),
        conTradeRepublic = conTradeRepublic,
        permisoLector = permiso,
        lectorEnMarcha = EscuchaNotificaciones.enMarcha.value,
        ultimaNotificacion = ultimaNotificacion,
        lectorCallado = callado,
        versionEste = este,
        versionOtro = otro,
        versionDistinta = atascada || (VersionApp.comparar(este, otro)?.let { it != 0 } == true),
        otro = yo?.otra?.let(app.preferencias::nombre),
        enMarchaDesdeMs = ArranqueDelProceso.msEnMarcha(),
    )
}

/**
 * La versión que apuntó el móvil de [otra] en `shared_settings`, esperando a tenerlos leídos como mucho [esperaMs]: si
 * no llegan (la base de datos falla), la pantalla sale igual, sin saber la versión del otro, en vez de quedarse en blanco.
 */
internal suspend fun versionDelOtro(leer: suspend () -> Map<String, String>, otra: Persona, esperaMs: Long = ESPERA_AJUSTES_MS): String? =
    withTimeoutOrNull(esperaMs) { leer() }?.let { VersionesDeLaApp.de(it, otra) }

private const val ESPERA_AJUSTES_MS = 5_000L

private fun sinOptimizar(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: true

private fun fondoRestringido(context: Context): Boolean =
    context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true

/** Lo que ha dicho Android en las dos últimas semanas de cómo trata a la app ([NivelUso.sinUsar]). */
private fun nivelSinUsar(context: Context, ahora: Long): NivelUso? = runCatching {
    val uso = context.getSystemService(UsageStatsManager::class.java) ?: return null
    val eventos = uso.queryEventsForSelf(ahora - DOS_SEMANAS_MS, ahora)
    val cambios = ArrayList<Pair<Long, Int>>()
    val e = UsageEvents.Event()
    while (eventos.hasNextEvent()) {
        eventos.getNextEvent(e)
        if (e.eventType == UsageEvents.Event.STANDBY_BUCKET_CHANGED) cambios += e.timeStamp to e.appStandbyBucket
    }
    NivelUso.sinUsar(cambios)
}.getOrNull()

private const val DOS_SEMANAS_MS = 14L * 24 * 60 * 60 * 1000

/** Si hay una VPN activa: con ella, la red activa no es la wifi y los móviles no se encuentran en casa. */
private fun conVpn(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val red = cm.activeNetwork ?: return false
    return cm.getNetworkCapabilities(red)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
}
