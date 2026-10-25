package es.carteraconjunta.app.cartera

import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.PlanDescartadoE
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.DeteccionPlanes
import es.carteraconjunta.core.inversiones.EtfDeLosPlanes
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.PlanesParados
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lo que cambió al recalcular: compras escritas o borradas, planes propuestos nuevos y planes detectados a los que la app
 * ha dado su ETF sola.
 */
data class CambiosInversiones(
    val comprasEscritas: Int,
    val comprasBorradas: Int,
    val planesPropuestos: Int,
    val planesConEtf: Int = 0,
    /** Planes detectados que han dejado de ejecutarse y se han dado por terminados ([PlanesParados]). */
    val planesTerminados: Int = 0,
)

/**
 * Compras de ETF deducidas y planes detectados (fase 9). Todo sale de [ComprasAutomaticas], [DeteccionPlanes] y
 * [EtfDeLosPlanes], que son funciones puras: repetir [recalcular] con los mismos datos no escribe nada.
 */
class RepositorioInversiones(private val db: BaseDatos, private val origen: () -> String, private val ahora: () -> Long) {

    private val dao get() = db.cartera()
    private val enCurso = Mutex()

    /**
     * Vuelve a deducir las compras de las dos personas y guarda solo lo que cambia: compras nuevas o distintas se
     * escriben, y las que ya no salen (el movimiento dejó de ser inversión o quedó antes del punto de partida de un
     * CSV) se marcan como borradas. Las asignadas a mano se conservan. Después propone los planes detectados que
     * no se habían propuesto ni descartado y da su ETF a los que no dejan duda ([EtfDeLosPlanes]); si da alguno, vuelve
     * a deducir las compras, que ya van a ese ETF.
     */
    suspend fun recalcular(): CambiosInversiones = enCurso.withLock {
        db.withTransaction {
            val cuentas = dao.leerCuentas().mapNotNull { it.aModelo() }
            val movimientos = dao.movimientos().mapNotNull { it.aModelo() }
            val partida = dao.participaciones().mapNotNull { it.aModelo() }
            val fondos = dao.fondos().map { it.aModelo() }
            val historico = HistoricoPrecios(precios())
            // El Saveback y los redondeos de cada persona, si ha elegido su ETF ([SavebackYRedondeos]).
            val ajustes = db.ajustesCompartidos().leer().associate { it.id to it.value }
            val saveback = Saveback(SavebackYRedondeos.etfs(ajustes), SavebackYRedondeos.savebacks(ajustes))
            suspend fun deducir(planes: List<Plan>) = deducirYGuardar(cuentas, movimientos, partida, planes, historico, fondos, saveback)

            var primera = deducir(planesVigentes())
            // Un plan detectado que ha dejado de ejecutarse termina: sus salidas ya no las espera, ni las cuenta la proyección.
            val terminados = terminarPlanesParados(cuentas, movimientos, primera.compras)
            if (terminados > 0) {
                val otra = deducir(planesVigentes())
                primera = Deducidas(otra.compras, primera.escritas + otra.escritas, primera.borradas + otra.borradas)
            }
            val propuestos = proponerPlanes(dao.planesConBorrados().map { it.id }.toSet(), planesVigentes(), cuentas, movimientos, primera.compras)
            val conEtf = darEtfALosPlanes(cuentas, movimientos, partida, fondos, primera.compras, historico)
            val segunda = if (conEtf > 0) deducir(planesVigentes()) else null
            CambiosInversiones(
                comprasEscritas = primera.escritas + (segunda?.escritas ?: 0),
                comprasBorradas = primera.borradas + (segunda?.borradas ?: 0),
                planesPropuestos = propuestos,
                planesConEtf = conEtf,
                planesTerminados = terminados,
            )
        }
    }

    private class Deducidas(val compras: List<Compra>, val escritas: Int, val borradas: Int)

    /** El ETF del Saveback y los redondeos de cada persona y los Saveback apuntados, de `shared_settings`. */
    private class Saveback(val etfs: Map<Persona, String>, val apuntados: List<SavebackYRedondeos.Saveback>)

    private suspend fun planesVigentes(): List<Plan> = dao.planesConBorrados().filterNot { it.borrado }.mapNotNull { it.aModelo() }

    private suspend fun deducirYGuardar(
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        partida: List<Participaciones>,
        planes: List<Plan>,
        historico: HistoricoPrecios,
        fondos: List<Fondo>,
        saveback: Saveback,
    ): Deducidas {
        var escritas = 0
        var borradas = 0
        val todas = mutableListOf<Compra>()
        // Una venta no resta más participaciones de las que se conocen, y los cuadres son lo que se sabe de verdad.
        val cuadres = dao.leerCuadres().mapNotNull { it.aModelo() }
        for (persona in Persona.entries) {
            val guardadas = dao.comprasConBorradas(persona.id)
            val existentes = guardadas.mapNotNull { it.aModelo() }
            val deducidas = ComprasAutomaticas.deducir(
                persona, cuentas, movimientos, partida, planes, historico, existentes, fondos, cuadres,
                etfSaveback = saveback.etfs[persona], savebacks = saveback.apuntados,
            )
            todas += deducidas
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
        return Deducidas(todas, escritas, borradas)
    }

    /**
     * Da su ETF a los planes detectados que no dejan duda ([EtfDeLosPlanes.decidir]): por el concepto de sus ejecuciones,
     * porque la persona solo tiene un ETF y ningún otro plan, o porque los cuadres solo encajan de una forma. Queda como
     * si alguien se lo hubiera elegido: vale para todas sus ejecuciones. Devuelve cuántos.
     */
    private suspend fun darEtfALosPlanes(
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
        partida: List<Participaciones>,
        fondos: List<Fondo>,
        compras: List<Compra>,
        historico: HistoricoPrecios,
    ): Int {
        val filas = dao.planesConBorrados().filterNot { it.borrado }
        val planes = filas.mapNotNull { it.aModelo() }
        if (planes.none { EtfDeLosPlanes.esPendiente(it) }) return 0
        val cuadres = dao.leerCuadres().mapNotNull { it.aModelo() }
        val decisiones = EtfDeLosPlanes.decidir(cuentas, movimientos, planes, fondos, partida, cuadres, compras, historico).decisiones
        if (decisiones.isEmpty()) return 0
        val porId = filas.associateBy { it.id }
        val t = ahora()
        val o = origen()
        val cambiadas = decisiones.mapNotNull { d -> porId[d.planId]?.copy(isin = d.isin, actualizadoEn = t, origen = o) }
        dao.guardarPlanes(cambiadas)
        return cambiadas.size
    }

    /**
     * Pone su fin a los planes detectados que han dejado de ejecutarse ([PlanesParados]): la última ejecución con salida.
     * Los dados de alta a mano no se tocan: Cartera propone terminarlos. Devuelve cuántos.
     */
    private suspend fun terminarPlanesParados(cuentas: List<Cuenta>, movimientos: List<Movimiento>, compras: List<Compra>): Int {
        val filas = dao.planesConBorrados().filterNot { it.borrado }
        val parados = PlanesParados.buscar(cuentas, movimientos, filas.mapNotNull { it.aModelo() }, compras)
            .filter { it.plan.origen == OrigenPlan.DETECTADO }
        if (parados.isEmpty()) return 0
        val porId = filas.associateBy { it.id }
        val t = ahora()
        val o = origen()
        val cambiadas = parados.mapNotNull { p -> porId[p.plan.id]?.copy(end = p.fin.toString(), actualizadoEn = t, origen = o) }
        dao.guardarPlanes(cambiadas)
        return cambiadas.size
    }

    /**
     * Termina un plan (el fin que le propone [PlanesParados]) o, con [reabrir], le quita el fin: lo que hace «Darlo por
     * terminado» en un plan dado de alta a mano, y «Paré el otro» con dos planes iguales (termina el que seguía y reabre
     * el que se había dado por parado).
     */
    suspend fun terminarPlan(id: String, fin: java.time.LocalDate, reabrir: String? = null) = db.withTransaction {
        val t = ahora()
        val o = origen()
        val cambios = listOfNotNull(
            db.planes().buscar(id)?.copy(end = fin.toString(), actualizadoEn = t, origen = o),
            reabrir?.let { db.planes().buscar(it) }?.copy(end = null, actualizadoEn = t, origen = o),
        )
        dao.guardarPlanes(cambios)
    }

    private suspend fun proponerPlanes(
        idsExistentes: Set<String>,
        planes: List<Plan>,
        cuentas: List<Cuenta>,
        movimientos: List<Movimiento>,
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
