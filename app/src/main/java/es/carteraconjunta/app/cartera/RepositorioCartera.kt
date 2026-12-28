package es.carteraconjunta.app.cartera

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import es.carteraconjunta.core.cartera.PlanesDelArchivo
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Traduce entre las tablas de Room y el modelo de core. Cada escritura sella `actualizado_en` y `origen`
 * para la unión entre móviles, y los borrados son marcas.
 */
class RepositorioCartera(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    // Las filas se convierten con `Conversiones.kt`: una que no se entiende (un valor raro que llegó del otro móvil o de
    // una copia) se salta en vez de cerrar la app.
    val fondos: Flow<List<Fondo>> = db.fondos().todos().map { filas -> filas.map { it.aModelo() } }

    suspend fun guardarFondo(f: Fondo) = db.fondos().guardar(
        FondoE(f.isin, f.ticker, f.nombre, f.indice.id, f.ter?.toPlainString(), ahora(), origen()),
    )

    /** No se borra un ETF que usa un plan o unas participaciones: devuelve false. */
    suspend fun borrarFondo(isin: String): Boolean {
        val fila = db.fondos().buscar(isin) ?: return true
        if (db.fondos().planesQueLoUsan(isin) > 0 || db.fondos().participacionesQueLoUsan(isin) > 0) return false
        db.fondos().guardar(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen()))
        return true
    }

    /** Las salidas de inversión de todas las cuentas, con su concepto. */
    val inversiones: Flow<List<Movimiento>> = db.cartera().salidasDeInversion().map { filas -> filas.mapNotNull { it.aModelo() } }

    val planes: Flow<List<Plan>> = db.planes().todos().map { filas -> filas.mapNotNull { it.aModelo() } }

    suspend fun guardarPlan(p: Plan) = db.planes().guardar(
        PlanE(
            p.id, p.persona.id, p.isin, p.importe.centimos, p.diaSemana, p.inicio.toString(), p.fin?.toString(),
            p.origen.id, ahora(), origen(),
        ),
    )

    suspend fun borrarPlan(id: String) {
        val fila = db.planes().buscar(id) ?: return
        db.planes().guardar(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen()))
    }

    val participaciones: Flow<List<Participaciones>> = db.participaciones().todas().map { filas -> filas.mapNotNull { it.aModelo() } }

    suspend fun guardarParticipaciones(p: Participaciones) = db.participaciones().guardar(
        ParticipacionesE(
            p.persona.id, p.isin, p.participaciones.toPlainString(), p.precioMedio.toPlainString(),
            p.aFecha.toString(), p.origen.id, ahora(), origen(),
        ),
    )

    suspend fun borrarParticipaciones(persona: Persona, isin: String) {
        val fila = db.participaciones().buscar(persona.id, isin) ?: return
        db.participaciones().guardar(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen()))
    }

    /**
     * Guarda de una vez los datos de un archivo ([DatosDePartida]): los ETF, las participaciones y los planes, que
     * sustituyen a los que tenía esa persona desde su primer día ([PlanesDelArchivo]). O entra todo o nada, y volver a
     * importar lo mismo no cambia los planes.
     */
    suspend fun importar(datos: DatosDePartida.Leidos) = db.withTransaction {
        datos.fondos.forEach { guardarFondo(it) }
        datos.participaciones.forEach { guardarParticipaciones(it) }
        val filas = db.cartera().planesConBorrados().filterNot { it.borrado }
        val cambios = PlanesDelArchivo.cambios(filas.mapNotNull { it.aModelo() }, datos.planes)
        cambios.terminados.forEach { guardarPlan(it) }
        cambios.borrados.forEach { borrarPlan(it.id) }
        cambios.nuevos.forEach { guardarPlan(it) }
    }

    /** Los cuadres con Trade Republic, del más antiguo al más reciente. */
    val cuadres: Flow<List<Cuadre>> = db.cartera().cuadres().map { filas -> filas.mapNotNull { it.aModelo() } }

    /** Guarda los cuadres de un día de una vez. El del mismo día, persona y ETF se sustituye. */
    suspend fun guardarCuadres(cuadres: List<Cuadre>) {
        if (cuadres.isEmpty()) return
        val t = ahora()
        val o = origen()
        db.cartera().guardarCuadres(cuadres.map { it.aFila(t, o) })
    }

    /** Borrar es marcar: el cuadre deja de contar en los dos móviles. */
    suspend fun borrarCuadre(cuadre: Cuadre) {
        val fila = db.cartera().cuadre(cuadre.persona.id, cuadre.isin, cuadre.fecha.toString()) ?: return
        db.cartera().guardarCuadres(listOf(fila.copy(borrado = true, actualizadoEn = ahora(), origen = origen())))
    }
}
