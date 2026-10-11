package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import java.math.BigDecimal

/**
 * El ETF más probable de lo que aún no tiene ETF, para proponerlo en Cartera y que se acepte con un toque (ver *Compras
 * automáticas de ETF*, punto 3 bis, en docs/PLAN.md). Es solo una propuesta: no se asigna nada hasta que alguien la acepta.
 */
object PropuestaEtf {

    enum class Por {
        /** La persona solo tiene ese ETF. */
        UNICO_ETF,

        /** Es el único ETF de la persona que no compra ningún plan. */
        SIN_PLAN,

        /** El cuadre siguiente de ese ETF tiene de más justo lo que compraría esta salida. */
        CUADRE,
    }

    data class Propuesta(val isin: String, val por: Por)

    /**
     * Para una compra sin ETF: el único ETF de la persona ([EtfDeLosPlanes.etfsDe]) o, si tiene varios, el único cuyo
     * cuadre siguiente tiene más participaciones de las que explica la app y la diferencia es la que compraría esta
     * salida (o todas las sin ETF de esos días juntas) al cierre de Xetra de su día, con el margen de los cuadres.
     */
    fun paraCompra(
        compra: Compra,
        partida: List<Participaciones>,
        cuadres: List<Cuadre>,
        compras: List<Compra>,
        planes: List<Plan>,
        precios: HistoricoPrecios,
    ): Propuesta? {
        if (compra.isin != null) return null
        val persona = compra.persona
        val etfs = EtfDeLosPlanes.etfsDe(persona, partida, cuadres, compras, planes)
        etfs.singleOrNull()?.let { return Propuesta(it, Por.UNICO_ETF) }
        val suyas = compras.filter { it.persona == persona }
        val encajan = etfs.filter { isin ->
            val ventana = Ventana.de(persona, isin, partida, cuadres).firstOrNull { it.incluye(compra.fecha) } ?: return@filter false
            val dentro = suyas.filter { ventana.incluye(it.fecha) }
            val conocidas = dentro.filter { it.isin == isin }
            if (conocidas.any { it.participaciones == null }) return@filter false
            val propia = compradas(compra, isin, precios) ?: return@filter false
            val sinEtf = dentro.filter { it.isin == null }.map { compradas(it, isin, precios) }
            val todas = if (sinEtf.any { it == null }) null else sinEtf.fold(BigDecimal.ZERO) { s, p -> s + p!! }
            val conocido = conocidas.fold(BigDecimal.ZERO) { s, c -> s + c.participaciones!! }
            val hueco = ventana.crecimiento - conocido
            val margen = EtfDeLosPlanes.margen(conocido.abs() + propia)
            hueco > margen && ((hueco - propia).abs() <= margen || (todas != null && (hueco - todas).abs() <= margen))
        }
        return encajan.singleOrNull()?.let { Propuesta(it, Por.CUADRE) }
    }

    /**
     * Para un plan detectado sin ETF: el único ETF de la persona o, si tiene varios, el único que no compra ya otro plan
     * suyo.
     */
    fun paraPlan(plan: Plan, partida: List<Participaciones>, cuadres: List<Cuadre>, compras: List<Compra>, planes: List<Plan>): Propuesta? {
        val etfs = EtfDeLosPlanes.etfsDe(plan.persona, partida, cuadres, compras, planes)
        etfs.singleOrNull()?.let { return Propuesta(it, Por.UNICO_ETF) }
        val conPlan = planes.filter { it.persona == plan.persona }.mapNotNullTo(HashSet()) { it.isin }
        return (etfs - conPlan).singleOrNull()?.let { Propuesta(it, Por.SIN_PLAN) }
    }

    /** Las participaciones que habría comprado [compra] en [isin] al cierre de su día, sin la comisión si es suelta. */
    private fun compradas(compra: Compra, isin: String, precios: HistoricoPrecios): BigDecimal? {
        val cierre = precios.cierreEnOAntes(isin, compra.fecha)?.precio?.takeIf { it.signum() > 0 } ?: return null
        val comision = if (compra.planId == null) ComprasAutomaticas.COMISION_COMPRA_SUELTA else Dinero.CERO
        val comprado = if (compra.importe > comision) compra.importe - comision else compra.importe
        return ComprasAutomaticas.participaciones(comprado.aEuros(), cierre)
    }
}
