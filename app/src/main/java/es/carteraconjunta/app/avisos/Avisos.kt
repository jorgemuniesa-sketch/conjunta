package es.carteraconjunta.app.avisos

import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de avisos y copias (fase 11). Este paquete es del agente "app-avisos". Sus pantallas
 * ([PantallaAvisos] y [PantallaCopias]) se abren desde el menú de Ajustes.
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
