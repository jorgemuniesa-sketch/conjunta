package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan

/**
 * Por qué una compra va a su ETF, para decirlo en su ficha: «Por el ISIN del concepto», «Por el plan de los lunes de
 * 25 €», «Elegido a mano», «Saveback», «Redondeo». Sale de las mismas reglas que [ComprasAutomaticas.deducir], en el mismo orden.
 */
sealed interface MotivoEtf {

    /** Alguien eligió el ETF a mano. */
    data object AMano : MotivoEtf

    /**
     * Lo dice el concepto de la salida, por su ISIN, su ticker o su nombre ([via]). [conSusCifras]: las participaciones o
     * el precio también salen del concepto, no del cierre de Xetra.
     */
    data class PorConcepto(val via: ConceptoInversion.Via, val conSusCifras: Boolean) : MotivoEtf

    /** Es la ejecución de [plan], que compra ese ETF. */
    data class PorPlan(val plan: Plan) : MotivoEtf

    /** Aún no tiene ETF. */
    data object SinAsignar : MotivoEtf

    /** Es un Saveback: va al ETF que la persona eligió para él ([SavebackYRedondeos]). */
    data object Saveback : MotivoEtf

    /** Es un redondeo: va al ETF que la persona eligió para el Saveback y los redondeos. */
    data object Redondeo : MotivoEtf

    companion object {

        /**
         * El motivo de [compra]. [movimiento] es la salida de la que sale (su concepto); [fondos] y [planes], los de Cartera;
         * [suyos], los ETF de la persona de la compra, como en [ComprasAutomaticas.deducir] (null: todos).
         * null si ya no se puede saber (el plan que le dio el ETF se ha borrado).
         */
        fun de(
            compra: Compra,
            movimiento: Movimiento?,
            fondos: Collection<Fondo>,
            planes: Collection<Plan>,
            suyos: Collection<Fondo>? = null,
        ): MotivoEtf? {
            if (compra.asignadaPor == AsignacionCompra.MANUAL) return AMano
            val isin = compra.isin ?: return SinAsignar
            if (SavebackYRedondeos.esSaveback(compra)) return Saveback
            if (movimiento != null) {
                val leido = ConceptoInversion.leer(movimiento)
                val etf = ConceptoInversion.etf(leido, movimiento, fondos, suyos)
                if (etf != null && etf.isin == isin) {
                    val partes = leido.participaciones?.setScale(
                        ComprasAutomaticas.DECIMALES_PARTICIPACIONES, ComprasAutomaticas.REDONDEO_PARTICIPACIONES,
                    )
                    val cifras = compra.fechaPrecio == compra.fecha &&
                        ((partes != null && partes == compra.participaciones) || (leido.precio != null && leido.precio == compra.precio))
                    return PorConcepto(etf.via, cifras)
                }
            }
            if (compra.planId == null && movimiento != null && SavebackYRedondeos.vaAlEtfElegido(movimiento)) return Redondeo
            return planes.firstOrNull { it.id == compra.planId && it.isin == isin }?.let { PorPlan(it) }
        }
    }
}
