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

    /** Los días con cierre de alguno de [isins] entre [desde] y [hasta], los dos incluidos, por orden. */
    fun dias(isins: Collection<String>, desde: LocalDate, hasta: LocalDate): List<LocalDate> {
        if (desde.isAfter(hasta)) return emptyList()
        val dias = java.util.TreeSet<LocalDate>()
        for (isin in isins) porIsin[isin]?.subMap(desde, true, hasta, true)?.let { dias.addAll(it.keys) }
        return dias.toList()
    }

    /** El primer día con cierre de alguno de [isins], o null si ninguno tiene precio. */
    fun primerDia(isins: Collection<String>): LocalDate? = isins.mapNotNull { porIsin[it]?.firstKey() }.minOrNull()

    /** El último día con cierre de alguno de [isins] hasta [fecha], o null si no hay ninguno. */
    fun ultimoDiaHasta(isins: Collection<String>, fecha: LocalDate): LocalDate? =
        isins.mapNotNull { porIsin[it]?.floorKey(fecha) }.maxOrNull()

    companion object {
        val VACIO = HistoricoPrecios(emptyList())
    }
}
