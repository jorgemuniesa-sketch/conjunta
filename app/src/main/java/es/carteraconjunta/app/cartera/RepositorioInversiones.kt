package es.carteraconjunta.app.cartera

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.PlanDescartadoE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.DeteccionPlanes
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Lo que cambió al recalcular: compras escritas o borradas y planes propuestos nuevos. */
data class CambiosInversiones(val comprasEscritas: Int, val comprasBorradas: Int, val planesPropuestos: Int)

/**
 * Compras de ETF deducidas y planes detectados (fase 9). Todo sale de [ComprasAutomaticas] y [DeteccionPlanes],
 * que son funciones puras: repetir [recalcular] con los mismos datos no escribe nada.
 */
class RepositorioInversiones(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.cartera()
    private val enCurso = Mutex()

    /**
     * Vuelve a deducir las compras de las dos personas y guarda solo lo que cambia: compras nuevas o distintas se
     * escriben, y las que ya no salen (el movimiento dejó de ser inversión o quedó antes del punto de partida de un
     * CSV) se marcan como borradas. Las asignadas a mano se conservan. Después propone los planes detectados que
     * no se habían propuesto ni descartado.
     */
    suspend fun recalcular(): CambiosInversiones = enCurso.withLock {
        db.withTransaction {
            val cuentas = dao.leerCuentas().mapNotNull { it.aModelo() }
            val movimientos = dao.movimientos().mapNotNull { it.aModelo() }
            val partida = dao.participaciones().mapNotNull { it.aModelo() }
            val planesFilas = dao.planesConBorrados()
            val planes = planesFilas.filterNot { it.borrado }.mapNotNull { it.aModelo() }
            val historico = HistoricoPrecios(precios())
            var escritas = 0
            var borradas = 0
            val comprasActuales = mutableListOf<Compra>()

            for (persona in Persona.entries) {
                val guardadas = dao.comprasConBorradas(persona.id)
                val existentes = guardadas.mapNotNull { it.aModelo() }
                val deducidas = ComprasAutomaticas.deducir(persona, cuentas, movimientos, partida, planes, historico, existentes)
                comprasActuales += deducidas
                val t = ahora()
                val o = origen()
                val porMovimiento = guardadas.associateBy { it.movementId }
                val cambiadas = deducidas.map { it.aFila(t, o) }.filter { nueva ->
                    val previa = porMovimiento[nueva.movementId]
                    previa == null || previa.borrado || !previa.mismoContenido(nueva)
                }
                val ids = deducidas.map { it.movimientoId }.toSet()
                val sobran = guardadas.filter { !it.borrado && it.movementId !in ids }
                    .map { it.copy(borrado = true, actualizadoEn = t, origen = o) }
                if (cambiadas.isNotEmpty() || sobran.isNotEmpty()) dao.guardarCompras(cambiadas + sobran)
                escritas += cambiadas.size
                borradas += sobran.size
            }

            val propuestos = proponerPlanes(planesFilas.map { it.id }.toSet(), planes, cuentas, movimientos, comprasActuales)
            CambiosInversiones(escritas, borradas, propuestos)
        }
    }

    private suspend fun proponerPlanes(
        idsExistentes: Set<String>,
        planes: List<Plan>,
        cuentas: List<es.carteraconjunta.core.modelo.Cuenta>,
        movimientos: List<es.carteraconjunta.core.modelo.Movimiento>,
        compras: List<Compra>,
    ): Int {
        val descartados = dao.descartes().map { it.id }.toSet()
        val nuevos = Persona.entries.flatMap { persona ->
            DeteccionPlanes.proponer(persona, cuentas, movimientos, compras, planes)
        }.filter { it.id !in idsExistentes && it.id !in descartados }
        if (nuevos.isEmpty()) return 0
        val t = ahora()
        val o = origen()
        dao.guardarPlanes(nuevos.map { it.copy(isin = null, origen = OrigenPlan.DETECTADO).aFila(t, o) })
        return nuevos.size
    }

    /** Elegir el ETF de un plan detectado lo convierte en un plan activo. */
    suspend fun aceptarPlan(id: String, isin: String) {
        val fila = db.planes().buscar(id) ?: return
        db.planes().guardar(fila.copy(isin = isin, borrado = false, actualizadoEn = ahora(), origen = origen()))
    }

    /** Descartar un plan detectado: queda en `plan_rejections` para no volver a proponerlo y se borra. */
    suspend fun descartarPlan(id: String) = db.withTransaction {
        val fila = db.planes().buscar(id) ?: return@withTransaction
        val t = ahora()
        val o = origen()
        dao.guardarDescarte(PlanDescartadoE(id, fila.person, t, o))
        db.planes().guardar(fila.copy(borrado = true, actualizadoEn = t, origen = o))
    }

    /**
     * Asigna a mano el ETF de una compra (asignada por `MANUAL`). El precio y las participaciones los pone el
     * siguiente [recalcular], que conserva la asignación.
     */
    suspend fun asignarCompra(persona: Persona, movimientoId: String, isin: String) {
        val fila = dao.compra(persona.id, movimientoId) ?: return
        dao.guardarCompras(
            listOf(
                fila.copy(
                    isin = isin, planId = null, price = null, priceDate = null, shares = null,
                    assignedBy = AsignacionCompra.MANUAL.id, actualizadoEn = ahora(), origen = origen(),
                ),
            ),
        )
    }

    private suspend fun precios(): List<Precio> = dao.leerPrecios().mapNotNull { it.aModelo() }
}
