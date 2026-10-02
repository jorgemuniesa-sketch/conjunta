package es.carteraconjunta.app.avisos

import androidx.compose.runtime.Composable
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de avisos y copias (fase 11). Este paquete es del agente "app-avisos".
 */

/** Programa la revisión diaria de avisos. Se llama al arrancar la app. */
object ProgramacionAvisos {
    fun programar(app: AppConjunta) {
        Notificador(app).crearCanal()
        // En las pruebas con Robolectric WorkManager no está inicializado; en el móvil lo inicializa androidx.startup.
        if (!WorkManager.isInitialized()) return
        TrabajoAvisos.programar(app)
    }
}

/** Sección de Ajustes: activar avisos y probar uno. */
@Composable
fun SeccionAvisos(app: AppConjunta) = PantallaAvisos(app)

/** Sección de Ajustes: exportar todos los datos y restaurar desde una exportación. */
@Composable
fun SeccionCopias(app: AppConjunta) = PantallaCopias(app)
