package es.carteraconjunta.app.datos

import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PersonaE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Traduce entre las tablas de Room y el modelo de core. Cada escritura sella `actualizado_en` y `origen`
 * para la unión entre móviles, y los borrados son marcas.
 */
class RepositorioCartera(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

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

    val fondos: Flow<List<Fondo>> = db.fondos().todos().map { filas -> filas.map(::aFondo) }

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

    val planes: Flow<List<Plan>> = db.planes().todos().map { filas -> filas.map(::aPlan) }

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

    val participaciones: Flow<List<Participaciones>> = db.participaciones().todas().map { filas -> filas.map(::aParticipaciones) }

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

    private fun aFondo(e: FondoE) = Fondo(e.isin, e.ticker, e.name, Indice.deId(e.indexKey), e.ter?.let(::BigDecimal))

    private fun aPlan(e: PlanE) = Plan(
        e.id, Persona.deId(e.person), e.isin, Dinero(e.amountCents), e.weekday, LocalDate.parse(e.start),
        e.end?.let(LocalDate::parse), OrigenPlan.entries.first { it.id == e.source },
    )

    private fun aParticipaciones(e: ParticipacionesE) = Participaciones(
        Persona.deId(e.person), e.isin, BigDecimal(e.shares), BigDecimal(e.avgPrice), LocalDate.parse(e.asOf),
        OrigenParticipaciones.entries.first { it.id == e.source },
    )
}
