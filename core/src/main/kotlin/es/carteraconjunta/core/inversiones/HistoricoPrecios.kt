package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.modelo.Precio
import java.time.LocalDate
import java.util.TreeMap

/**
 * Cierres de cada ETF por fecha, para buscar el de un día o el último anterior.
 * Si hay dos precios del mismo ISIN y día (EODHD y a mano), gana el último de la lista.
 */
class HistoricoPrecios(precios: Iterable<Precio>) {

    private val porIsin: Map<String, TreeMap<LocalDate, Precio>> =
        precios.groupBy { it.isin }.mapValues { (_, lista) -> TreeMap(lista.associateBy { it.fecha }) }

    /** Cierre de ese día o, si no hay, el último anterior. null si no hay ninguno hasta esa fecha. */
    fun cierreEnOAntes(isin: String, fecha: LocalDate): Precio? = porIsin[isin]?.floorEntry(fecha)?.value

    /** Cierre de ese mismo día, o null si ese día no hay. */
    fun cierreEn(isin: String, fecha: LocalDate): Precio? = porIsin[isin]?.get(fecha)

    companion object {
        val VACIO = HistoricoPrecios(emptyList())
    }
}
