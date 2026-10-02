package es.carteraconjunta.app.sincronizacion

import androidx.compose.runtime.Composable
import androidx.room.Dao
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de sincronización (fase 7: emparejar y sincronizar los dos móviles).
 * Este paquete es del agente "app-sincronizacion".
 */

/** Lectura y escritura genérica de las tablas que viajan entre móviles. */
@Dao
interface SincronizacionDao

/** Programa la sincronización automática en la wifi. Se llama al arrancar la app. */
object ProgramacionSincronizacion {
    fun programar(app: AppConjunta) = Unit
}

/** Sección de Ajustes: emparejar, sincronizar ahora y estado de la última sincronización. */
@Composable
fun SeccionSincronizacion(app: AppConjunta) = Unit
