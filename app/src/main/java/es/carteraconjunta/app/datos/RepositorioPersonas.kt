package es.carteraconjunta.app.datos

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.PersonaE
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Nombres de las dos personas en Room, para que viajen al otro móvil. */
class RepositorioPersonas(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    val personas: Flow<Map<Persona, String>> = db.personas().todas().map { filas ->
        filas.associate { Persona.deId(it.id) to it.name }
    }

    suspend fun guardarNombre(persona: Persona, nombre: String) =
        db.personas().guardar(PersonaE(persona.id, nombre.trim(), ahora(), origen()))

    /** Primera vez tras la fase 2: los nombres estaban en las preferencias. */
    suspend fun sembrarNombres(nombres: Map<Persona, String>) {
        if (db.personas().leer().isNotEmpty()) return
        nombres.forEach { (p, n) -> guardarNombre(p, n) }
    }
}
