package es.carteraconjunta.app.sincronizacion

import androidx.room.Dao
import androidx.room.Insert
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.avisos.avisarAtascoDeSincronizacion
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.app.datos.db.EjecucionE
import kotlinx.coroutines.launch

/*
 * Puntos de enganche del módulo de sincronización (fase 7: emparejar y sincronizar los dos móviles).
 * Este paquete es del agente "app-sincronizacion". Su pantalla ([PantallaSincronizacion]) se abre desde el menú de Ajustes.
 */

/**
 * Lectura y escritura genérica de las tablas que viajan entre móviles. La conversión fila ↔ registro va con SQL
 * crudo sobre la forma real de cada tabla (ver [DatosRoom]); aquí solo queda el registro en `sync_runs`.
 */
@Dao
interface SincronizacionDao {
    @Insert
    fun registrar(ejecucion: EjecucionE)
}

/** Lo que el módulo comparte con el resto de la app durante la vida del proceso. */
val AppConjunta.sincronizador: Sincronizador
    get() = servicio("sincronizacion.sincronizador") {
        val emparejados = Emparejados(secretos)
        val datos = DatosRoom(db, secretos, emparejados, { preferencias.origen }, ::alRecibirCambios, ::ahora) {
            // Lo recibido puede traer movimientos, reglas o planes: se recalcula fuera del hilo de la sincronización. Se
            // apunta ya, antes de soltar este hilo: si Android cierra la app antes de recalcular, lo hace el arranque.
            Reparaciones.pedirRecalculo(this)
            ambito.launch { alCambiarMovimientos() }
        }
        // El nombre de la versión de la app, para decírselo al otro móvil si sus bases de datos no coinciden.
        val version = runCatching { es.carteraconjunta.app.BuildInfo.versionName(this) }.getOrDefault("")
        Sincronizador(
            datos, emparejados, { preferencias.origen }, ::ahora, EstadoSincronizacion(this), db.sincronizacion()::registrar, version,
            // Otra versión de la app o la hora de un móvil: el aviso sale ya, en los dos móviles, sin esperar a las 9:30.
            alAtascarse = { ambito.launch { avisarAtascoDeSincronizacion() } },
            alIrBien = { MovilNuevo.acoger(this) },
            alEmpezar = { MovilNuevo.seguirCediendo(this) },
        )
    }

/**
 * Si este móvil está emparejado con el otro. Lee el almacén cifrado: mejor fuera del hilo principal. Si el almacén no
 * se puede leer, como si no lo estuviera.
 */
internal fun AppConjunta.emparejado(): Boolean = try {
    sincronizador.emparejados.emparejado
} catch (e: Exception) {
    false
}

/**
 * Programa la sincronización automática: la directa en la wifi de casa. Solo hay tareas programadas mientras el móvil
 * está emparejado: sin emparejar no habría con quién hablar. Nada pasa por internet: fuera de casa, los dos móviles se
 * sincronizan estando juntos (Nearby).
 */
object ProgramacionSincronizacion {

    /** Cuánto se espera, al desemparejar, a que termine una sincronización que esté en marcha. */
    const val ESPERA_DESEMPAREJAR_MS = 30_000L

    /** Se llama al arrancar la app. */
    fun programar(app: AppConjunta) {
        // En las pruebas con Robolectric WorkManager no está inicializado; en el móvil lo inicializa androidx.startup.
        if (!WorkManager.isInitialized()) return
        // Para saber cuándo se abre y se cierra la app: el intento por la wifi al abrirla no sigue en segundo plano.
        app.registerActivityLifecycleCallbacks(app.wifiAlAbrir)
        app.ambito.launch { reprogramar(app) }
    }

    /**
     * Con el móvil emparejado, deja programadas las tareas automáticas que no lo estuvieran; sin emparejar no hace nada
     * (al desemparejar se cancelan, y una que quedara de antes se retira sola al ejecutarse). Se llama al arrancar y al
     * emparejar. Bloquea un momento (lee el almacén cifrado): desde un hilo de fondo.
     */
    fun reprogramar(app: AppConjunta) {
        if (!WorkManager.isInitialized() || !app.emparejado()) return
        TrabajoWifi.programar(app)
    }

    /**
     * Al abrir la app ya desbloqueada: si están en la misma wifi, un intento de sincronizar directamente (el único
     * camino automático, también de las claves y las sesiones).
     */
    fun alAbrir(app: AppConjunta) {
        if (!WorkManager.isInitialized()) return
        app.ambito.launch {
            if (!app.emparejado()) return@launch
            app.wifiAlAbrir.intentar()
        }
    }

    /**
     * Desempareja este móvil (ver [Sincronizador.desemparejar]) y cancela las tareas de sincronización programadas. No
     * borra datos ni sesiones de banco. Bloquea: se llama desde un hilo de fondo. Si hay una sincronización en marcha
     * que no termina en [esperaMs], lanza [SincronizacionOcupada] y no cambia nada.
     */
    fun desemparejar(app: AppConjunta, esperaMs: Long = ESPERA_DESEMPAREJAR_MS) {
        app.sincronizador.desemparejar(esperaMs)
        app.wifiAlAbrir.dejarDeBuscar()
        if (WorkManager.isInitialized()) {
            val trabajos = WorkManager.getInstance(app)
            for (nombre in TAREAS) trabajos.cancelUniqueWork(nombre)
        }
    }

    /** Nombres de todas las tareas de WorkManager de este módulo. */
    internal val TAREAS = listOf(TrabajoWifi.NOMBRE)
}
