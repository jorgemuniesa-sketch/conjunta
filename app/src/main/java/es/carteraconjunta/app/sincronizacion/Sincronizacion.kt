package es.carteraconjunta.app.sincronizacion

import androidx.compose.runtime.Composable
import androidx.room.Dao
import androidx.room.Insert
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.EjecucionE
import kotlinx.coroutines.launch

/*
 * Puntos de enganche del módulo de sincronización (fase 7: emparejar y sincronizar los dos móviles).
 * Este paquete es del agente "app-sincronizacion".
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

/** Programa la sincronización automática: el buzón cifrado y la directa en la wifi. Se llama al arrancar la app. */
object ProgramacionSincronizacion {
    fun programar(app: AppConjunta) {
        // En las pruebas con Robolectric WorkManager no está inicializado; en el móvil lo inicializa androidx.startup.
        if (!WorkManager.isInitialized()) return
        TrabajoWifi.programar(app)
        if (app.buzon.configurado) {
            TrabajoBuzon.programarPeriodica(app)
            TrabajoBuzon.vigilarCambios(app)
        }
    }

    /** Al abrir la app ya desbloqueada: una pasada por el buzón para ver lo último del otro móvil. */
    fun alAbrir(app: AppConjunta) {
        if (!WorkManager.isInitialized() || !app.buzon.configurado) return
        TrabajoBuzon.pedir(app)
    }
}

/** Sección de Ajustes: emparejar, sincronizar ahora, el buzón cifrado y estado de la última sincronización. */
@Composable
fun SeccionSincronizacion(app: AppConjunta) {
    PantallaSincronizacion(app)
}
