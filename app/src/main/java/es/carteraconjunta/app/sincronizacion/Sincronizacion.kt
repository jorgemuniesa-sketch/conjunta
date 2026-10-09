package es.carteraconjunta.app.sincronizacion

import androidx.room.Dao
import androidx.room.Insert
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.EjecucionE
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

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
        val datos = DatosRoom(db, secretos, emparejados, { preferencias.origen }, ::alRecibirCambios) {
            // Lo recibido puede traer movimientos, reglas o planes: se recalcula fuera del hilo de la sincronización.
            ambito.launch { alCambiarMovimientos() }
        }
        Sincronizador(datos, emparejados, { preferencias.origen }, ::ahora, EstadoSincronizacion(this), db.sincronizacion()::registrar)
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
 * Programa la sincronización automática: el buzón cifrado y la directa en la wifi. Solo hay tareas programadas
 * mientras el móvil está emparejado: sin emparejar no habría con quién hablar.
 */
object ProgramacionSincronizacion {

    /** Cuánto se espera, al desemparejar, a que termine una sincronización que esté en marcha. */
    const val ESPERA_DESEMPAREJAR_MS = 30_000L

    private val vigilando = AtomicBoolean(false)

    /** Se llama al arrancar la app. */
    fun programar(app: AppConjunta) {
        // En las pruebas con Robolectric WorkManager no está inicializado; en el móvil lo inicializa androidx.startup.
        if (!WorkManager.isInitialized()) return
        // Para saber cuándo se abre y se cierra la app: el intento por la wifi al abrirla no sigue en segundo plano, y
        // el buzón se mira más a menudo mientras la app está a la vista.
        app.registerActivityLifecycleCallbacks(app.wifiAlAbrir)
        app.registerActivityLifecycleCallbacks(app.buzonALaVista)
        app.ambito.launch {
            // La dirección del buzón puede cambiar en cualquier momento, aquí o llegada del otro móvil: las pasadas se
            // programan en cuanto la hay y se retiran si se quita. Al cambiar, una pasada en seguida: el servicio nuevo
            // empieza vacío y el bloque de este móvil tiene que estar en él para que el otro lo encuentre.
            app.buzon.leida.first { it }
            app.buzon.direccion.collectIndexed { i, direccion ->
                reprogramar(app)
                if (i > 0 && direccion != null && app.emparejado()) TrabajoBuzon.pedir(app)
            }
        }
    }

    /**
     * Con el móvil emparejado, deja programadas las tareas automáticas que no lo estuvieran (las del buzón, solo si
     * tiene dirección; si no, las retira); sin emparejar no hace nada (al desemparejar se cancelan, y una que quedara
     * de antes se retira sola al ejecutarse). Se llama al arrancar, al emparejar y al cambiar la dirección del buzón.
     * Bloquea un momento (lee el almacén cifrado): desde un hilo de fondo.
     */
    fun reprogramar(app: AppConjunta) {
        if (!WorkManager.isInitialized() || !app.emparejado()) return
        TrabajoWifi.programar(app)
        if (app.buzon.configurado) {
            // La de cada 6 horas de las versiones anteriores deja sitio a la de cada 15 minutos.
            TrabajoBuzon.ANTIGUAS.forEach(WorkManager.getInstance(app)::cancelUniqueWork)
            TrabajoBuzon.programarPeriodica(app)
            // Vive con el proceso: una sola vez, aunque se empareje varias veces.
            if (vigilando.compareAndSet(false, true)) TrabajoBuzon.vigilarCambios(app)
        } else {
            TrabajoBuzon.retirar(app)
        }
    }

    /**
     * Al abrir la app ya desbloqueada: si la última pasada por el buzón no es de hace un momento, se pide otra para ver
     * lo último del otro móvil (espera a que haya conexión) y, si están en la misma wifi, un intento de sincronizar
     * directamente (el único camino automático de las claves y las sesiones).
     */
    fun alAbrir(app: AppConjunta) {
        if (!WorkManager.isInitialized()) return
        app.ambito.launch {
            if (!app.emparejado()) return@launch
            if (BuzonALaVista.tocaPasada(app)) TrabajoBuzon.pedir(app)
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
            for (nombre in TAREAS + TrabajoBuzon.ANTIGUAS) trabajos.cancelUniqueWork(nombre)
        }
    }

    /** Nombres de todas las tareas de WorkManager de este módulo. */
    internal val TAREAS = listOf(TrabajoWifi.NOMBRE, TrabajoBuzon.UNA, TrabajoBuzon.PERIODICA)
}
