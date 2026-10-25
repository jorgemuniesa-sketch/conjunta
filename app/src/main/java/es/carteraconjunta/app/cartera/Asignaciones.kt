package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.ConceptoInversion
import es.carteraconjunta.core.inversiones.EtfDeLosPlanes
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.inversiones.PropuestaEtf
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.suma

/*
 * Por qué cada compra va a su ETF y qué se propone para lo que aún no tiene (ver *Compras automáticas de ETF*, puntos 3 y
 * 3 bis, en docs/PLAN.md). Sin Android: se calcula con el resto del estado de Cartera, fuera del hilo de la pantalla.
 */

/** Una compra se identifica por su persona y el id de su movimiento, como en `purchases`. */
internal typealias ClaveCompra = Pair<Persona, String>

internal val Compra.clave: ClaveCompra get() = persona to movimientoId

/** Un ETF que dicen los conceptos de Trade Republic y aún no está en Cartera: sus compras ya van a él. */
internal data class EtfNuevo(
    val isin: String,
    /** El nombre que dice el concepto, si lo dice: se propone al darlo de alta, sin inventar nada. */
    val nombre: String?,
    val compras: Int,
    val importe: Dinero,
    val personas: Set<Persona>,
    /** Planes detectados que irán solos a él en cuanto se dé de alta. */
    val planes: Int,
)

internal data class Asignaciones(
    val motivos: Map<ClaveCompra, MotivoEtf> = emptyMap(),
    /** El ETF más probable de cada compra sin ETF, si lo hay. */
    val propuestasCompra: Map<ClaveCompra, PropuestaEtf.Propuesta> = emptyMap(),
    /** El ETF más probable de cada plan detectado sin ETF, por su id. */
    val propuestasPlan: Map<String, PropuestaEtf.Propuesta> = emptyMap(),
    /** Planes detectados cuyo concepto dice un ISIN que aún no está en Cartera, por su id. */
    val esperanAlta: Map<String, String> = emptyMap(),
    val nuevos: List<EtfNuevo> = emptyList(),
) {
    companion object {

        /**
         * [movimientos] son las salidas de inversión (con su concepto); [planes], todos, también los detectados sin ETF.
         */
        fun de(datos: DatosPanel, fondos: List<Fondo>, planes: List<Plan>, movimientos: List<Movimiento>): Asignaciones {
            val historico = HistoricoPrecios(datos.precios)
            val movimientoDe = movimientoDeCadaCompra(datos, movimientos)
            val compras = datos.compras
            // Los ETF de cada persona, como en las compras: el nombre de Trade Republic se busca entre los suyos.
            val suyos = Persona.entries.associateWith { p ->
                val isins = EtfDeLosPlanes.etfsDe(p, datos.partida, emptyList(), compras, planes)
                fondos.filter { it.isin in isins }
            }
            val motivos = compras.mapNotNull { c ->
                MotivoEtf.de(c, movimientoDe[c.clave], fondos, planes, suyos[c.persona])?.let { c.clave to it }
            }.toMap()
            val propuestasCompra = compras.filter { it.isin == null }.mapNotNull { c ->
                PropuestaEtf.paraCompra(c, datos.partida, datos.cuadres, compras, planes, historico)?.let { c.clave to it }
            }.toMap()
            val pendientes = planes.filter { EtfDeLosPlanes.esPendiente(it) }
            val esperan = if (pendientes.isEmpty()) {
                emptyMap()
            } else {
                EtfDeLosPlanes.decidir(datos.cuentas, movimientos, planes, fondos, datos.partida, datos.cuadres, compras, historico).esperanAlta
            }
            val propuestasPlan = pendientes.filter { it.id !in esperan }.mapNotNull { p ->
                PropuestaEtf.paraPlan(p, datos.partida, datos.cuadres, compras, planes)?.let { p.id to it }
            }.toMap()
            return Asignaciones(motivos, propuestasCompra, propuestasPlan, esperan, nuevos(compras, fondos, movimientoDe, esperan))
        }

        /** La salida de la que sale cada compra: la del mismo id en una cuenta de Trade Republic de su persona. */
        private fun movimientoDeCadaCompra(datos: DatosPanel, movimientos: List<Movimiento>): Map<ClaveCompra, Movimiento> =
            Persona.entries.flatMap { persona ->
                val cuentas = ComprasAutomaticas.cuentasTradeRepublic(persona, datos.cuentas).mapTo(HashSet()) { it.id }
                movimientos.filter { it.cuentaId in cuentas }.map { (persona to it.id) to it }
            }.toMap()

        private fun nuevos(
            compras: List<Compra>,
            fondos: List<Fondo>,
            movimientoDe: Map<ClaveCompra, Movimiento>,
            esperan: Map<String, String>,
        ): List<EtfNuevo> {
            val dados = fondos.mapTo(HashSet()) { it.isin }
            val porIsin = compras.filter { it.isin != null && it.isin !in dados }.groupBy { it.isin!! }
            val isins = (porIsin.keys + esperan.values).sorted()
            return isins.map { isin ->
                val suyas = porIsin[isin].orEmpty()
                EtfNuevo(
                    isin = isin,
                    nombre = suyas.firstNotNullOfOrNull { c -> movimientoDe[c.clave]?.let { ConceptoInversion.leer(it).nombre } },
                    compras = suyas.size,
                    importe = suyas.map { it.importe }.suma(),
                    personas = suyas.mapTo(sortedSetOf()) { it.persona },
                    planes = esperan.count { it.value == isin },
                )
            }
        }
    }
}
