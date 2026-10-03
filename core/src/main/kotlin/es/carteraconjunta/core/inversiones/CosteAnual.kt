package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.RoundingMode

/** Lo que cuesta al año un ETF: su TER por lo que vale la posición. Sin TER no hay coste que dar. */
data class CosteEtf(
    val isin: String,
    /** Lo que vale la posición. */
    val valor: Dinero,
    /** Gastos corrientes en tanto por ciento (0.20 es un 0,20 %); null si el ETF no lo tiene puesto. */
    val ter: BigDecimal?,
    /** Euros al año; null si no hay TER. */
    val alAno: Dinero?,
)

/** Lo que cuesta al año una cartera. */
data class CosteCartera(
    /** Los ETF con valor, en el orden en que llegaron. */
    val etfs: List<CosteEtf>,
    /** Suma de lo que cuesta cada ETF con TER, ya redondeado: cuadra con las filas. */
    val alAno: Dinero,
    /**
     * TER medio de los ETF con TER, ponderado por lo que vale cada uno, en tanto por ciento con 2 decimales.
     * null si ninguno tiene TER.
     */
    val terMedio: BigDecimal?,
    /** ISIN de los ETF con valor y sin TER: no entran ni en el coste ni en la media. */
    val sinTer: List<String>,
)

/**
 * Lo que cuesta tener la cartera (ver *Coste anual de la cartera* en docs/PLAN.md). El TER no es un cargo aparte: la
 * gestora lo descuenta cada día del precio del ETF, así que esto es una cuenta de lo que ya va dentro del precio.
 *
 * - Un ETF: valor de la posición × TER / 100, redondeado a céntimos una sola vez (HALF_UP, como [Dinero.deEuros]).
 * - La cartera: la suma de los ETF ya redondeados. Un ETF sin TER, o sin valor, no cuenta.
 * - TER medio: Σ (valor × TER) / Σ valor de los ETF con TER, con 2 decimales (HALF_UP).
 */
object CosteAnual {

    private val CIEN = BigDecimal(100)

    /** Euros al año de una posición que vale [valor] en un ETF con ese [ter]. null sin TER. */
    fun deEtf(valor: Dinero, ter: BigDecimal?): Dinero? {
        if (ter == null) return null
        return Dinero.deEuros(valor.aEuros().multiply(ter).divide(CIEN))
    }

    /**
     * [valores] es lo que vale cada ETF (ISIN e importe) y [ter] da el de cada uno. Las posiciones que no valen
     * nada no salen.
     */
    fun deCartera(valores: List<Pair<String, Dinero>>, ter: (String) -> BigDecimal?): CosteCartera {
        val etfs = valores.filter { it.second.centimos > 0 }.map { (isin, valor) ->
            val suTer = ter(isin)
            CosteEtf(isin, valor, suTer, deEtf(valor, suTer))
        }
        // Céntimos y TER de los ETF que lo tienen.
        val conTer = etfs.mapNotNull { e -> e.ter?.let { e.valor.centimos to it } }
        val valorConTer = conTer.sumOf { it.first }
        val terMedio = if (valorConTer == 0L) null else {
            conTer.fold(BigDecimal.ZERO) { acc, (centimos, suTer) -> acc + BigDecimal.valueOf(centimos).multiply(suTer) }
                .divide(BigDecimal.valueOf(valorConTer), 2, RoundingMode.HALF_UP)
        }
        return CosteCartera(
            etfs = etfs,
            alAno = etfs.mapNotNull { it.alAno }.suma(),
            terMedio = terMedio,
            sinTer = etfs.filter { it.ter == null }.map { it.isin },
        )
    }
}
