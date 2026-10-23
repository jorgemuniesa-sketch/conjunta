package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.modelo.Precio
import java.math.BigDecimal
import java.math.RoundingMode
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

    private val saltosPorIsin = java.util.concurrent.ConcurrentHashMap<String, List<Salto>>()

    /**
     * Los posibles splits del ETF: cada cierre que se aparta del anterior más de [SALTO] (un 30 %, arriba o abajo). Un
     * ETF no se mueve tanto en un día; si su cierre lo hace, lo normal es que la gestora haya dividido (o agrupado) sus
     * participaciones y Trade Republic las haya multiplicado: las de la app se quedan como estaban hasta que se cuadren.
     */
    fun saltos(isin: String): List<Salto> = saltosPorIsin.getOrPut(isin) {
        val cierres = porIsin[isin]?.values?.filter { it.precio.signum() > 0 }.orEmpty()
        cierres.zipWithNext().mapNotNull { (antes, despues) ->
            val cambio = (despues.precio - antes.precio).abs()
            if (cambio > antes.precio * SALTO) Salto(isin, despues.fecha, antes, despues) else null
        }
    }

    /** Si el cierre del ETF de ese día es un posible split ([saltos]). */
    fun esSalto(isin: String, fecha: LocalDate): Boolean = saltos(isin).any { it.fecha == fecha }

    /** Un cierre que se aparta mucho del anterior del mismo ETF: un posible split. */
    data class Salto(val isin: String, val fecha: LocalDate, val antes: Precio, val despues: Precio) {
        /** Lo que ha cambiado el precio, en tanto por ciento con 1 decimal. */
        val porcentaje: BigDecimal get() =
            (despues.precio - antes.precio).multiply(BigDecimal(100)).divide(antes.precio, 1, RoundingMode.HALF_UP)
    }

    companion object {
        val VACIO = HistoricoPrecios(emptyList())

        /** Lo que tiene que cambiar un cierre respecto al anterior para tomarlo por un split: un 30 %. */
        val SALTO: BigDecimal = BigDecimal("0.30")
    }
}
