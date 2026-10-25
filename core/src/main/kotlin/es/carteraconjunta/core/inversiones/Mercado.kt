package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.suma
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate

/** Los periodos en los que se mira cómo va la bolsa. */
enum class PeriodoMercado {
    /** Del cierre anterior al último cierre. */
    DIA,
    SEMANA,
    MES,
    TRES_MESES,

    /** Desde el último cierre del año pasado. */
    ANO_EN_CURSO,
    DOCE_MESES,

    /** Desde el primer día del que hay posición y precio. */
    TODO,
}

/** Lo que ha hecho un ETF en un periodo. */
data class EtfEnMercado(
    val isin: String,
    /**
     * Lo que ha subido o bajado su precio en el periodo, en tanto por ciento con 2 decimales. Es el mercado, se tenga
     * mucho o poco. null si no hay precios tan atrás.
     */
    val variacion: BigDecimal?,
    /** Lo que eso ha supuesto en euros para las participaciones que se tenían cada día. */
    val ganancia: Dinero,
)

/** Un punto de la línea del periodo: lo que valdrían 100 € que hubieran estado en la cartera desde el primer día. */
data class PuntoMercado(val fecha: LocalDate, val indice: BigDecimal)

/** Cómo le ha ido la bolsa a una cartera en un periodo, sin contar lo que se ha aportado. */
data class MercadoDePeriodo(
    val periodo: PeriodoMercado,
    /** El cierre del que parte la cuenta: el del principio del periodo o, si la posición es más reciente, el suyo. */
    val desde: LocalDate,
    /** El último cierre. */
    val hasta: LocalDate,
    /** Lo que han ganado o perdido las participaciones por el movimiento de los precios: la suma de [etfs]. */
    val ganancia: Dinero,
    /**
     * Lo que ha rendido la cartera en el periodo, en tanto por ciento con 2 decimales, día a día y sin que aportar
     * más o menos lo cambie (rentabilidad ponderada por tiempo).
     */
    val rentabilidad: BigDecimal,
    /** Lo que valían las participaciones en [desde]. */
    val valorInicial: Dinero,
    /**
     * Lo aportado después de [desde] y hasta [hasta]: no es ganancia y no cuenta en ella. Es lo que ha entrado en la cartera
     * menos lo que ha salido con las ventas (puede ser negativo), con el Saveback ([regalado]) dentro.
     */
    val aportado: Dinero,
    /** La posición empieza después del principio del periodo: la cuenta es más corta que el periodo. */
    val recortado: Boolean,
    /** Los ETF con participaciones algún día del periodo, del que más ha movido en euros al que menos. */
    val etfs: List<EtfEnMercado>,
    /** La línea del periodo, de [desde] (100) a [hasta]. */
    val serie: List<PuntoMercado>,
    /**
     * Lo que ha regalado Trade Republic con el Saveback en ese tiempo, que va en [aportado]: no es dinero vuestro, pero
     * tampoco lo ha hecho el mercado ([SavebackYRedondeos]).
     */
    val regalado: Dinero = Dinero.CERO,
) {
    /** Lo aportado de vuestro bolsillo: [aportado] sin el Saveback. Negativo si se ha vendido más de lo comprado. */
    val aportadoVuestro: Dinero get() = aportado - regalado
}

/**
 * Cómo va la bolsa para una cartera concreta (ver *Cómo va la bolsa* en docs/PLAN.md). Sin efectos secundarios.
 *
 * La cuenta va de cierre en cierre: entre dos días seguidos con precio, cada ETF gana o pierde las participaciones que
 * se tenían al cierre del primero ([Tenencia]), más las compradas los días sin Xetra de en medio (que van a ese cierre),
 * por lo que cambia su precio. Así lo aportado no cuenta como ganancia (una compra entra al precio de su día y empieza
 * a moverse al siguiente) y un cuadre con Trade Republic, que cambia las participaciones sin que el mercado haya hecho
 * nada, tampoco.
 */
object Mercado {

    /** Si no hay precio en el principio del periodo, vale el primero que haya hasta estos días después. */
    const val MARGEN_DIAS = 7L

    private val PRECISION = MathContext(24, RoundingMode.HALF_EVEN)
    private val CIEN = BigDecimal(100)

    /** Todos los periodos con algo que contar, por su orden. */
    fun calcular(
        personas: Set<Persona>,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        cuadres: Iterable<Cuadre>,
        precios: HistoricoPrecios,
        hasta: LocalDate,
    ): Map<PeriodoMercado, MercadoDePeriodo> {
        val tenencias = Tenencia.todas(partida, compras, cuadres).filter { it.persona in personas }
        val aportaciones = compras.filter { it.persona in personas }
        val resultado = LinkedHashMap<PeriodoMercado, MercadoDePeriodo>()
        for (periodo in PeriodoMercado.entries) {
            calcular(periodo, tenencias, aportaciones, precios, hasta)?.let { resultado[periodo] = it }
        }
        return resultado
    }

    /** Un periodo; null si en él no hay ningún día con participaciones y precio. */
    fun calcular(
        periodo: PeriodoMercado,
        personas: Set<Persona>,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        cuadres: Iterable<Cuadre>,
        precios: HistoricoPrecios,
        hasta: LocalDate,
    ): MercadoDePeriodo? = calcular(
        periodo,
        Tenencia.todas(partida, compras, cuadres).filter { it.persona in personas },
        compras.filter { it.persona in personas },
        precios,
        hasta,
    )

    /** El día del que parte un periodo que acaba en [hasta]; null para [PeriodoMercado.TODO], que no tiene. */
    fun principio(periodo: PeriodoMercado, hasta: LocalDate): LocalDate? = when (periodo) {
        PeriodoMercado.DIA -> hasta.minusDays(1)
        PeriodoMercado.SEMANA -> hasta.minusDays(7)
        PeriodoMercado.MES -> hasta.minusMonths(1)
        PeriodoMercado.TRES_MESES -> hasta.minusMonths(3)
        PeriodoMercado.ANO_EN_CURSO -> LocalDate.of(hasta.year - 1, 12, 31)
        PeriodoMercado.DOCE_MESES -> hasta.minusYears(1)
        PeriodoMercado.TODO -> null
    }

    private fun calcular(
        periodo: PeriodoMercado,
        tenencias: List<Tenencia>,
        aportaciones: List<Compra>,
        precios: HistoricoPrecios,
        hasta: LocalDate,
    ): MercadoDePeriodo? {
        val isins = tenencias.mapTo(sortedSetOf()) { it.isin }
        if (isins.isEmpty()) return null
        val objetivo = principio(periodo, hasta)
        // El cierre del que se parte: el último hasta el principio del periodo o, si los precios empiezan después, el
        // primero que haya. Solo «todo» admite empezar cuando sea.
        val inicio = when (objetivo) {
            null -> precios.primerDia(isins)
            else -> precios.ultimoDiaHasta(isins, objetivo)
                ?: precios.primerDia(isins)?.takeIf { !it.isAfter(objetivo.plusDays(MARGEN_DIAS)) }
        } ?: return null
        val dias = precios.dias(isins, inicio, hasta)
        if (dias.size < 2) return null

        val porEtf = HashMap<String, BigDecimal>()
        val serie = ArrayList<PuntoMercado>()
        var indice = BigDecimal.ONE
        var desde: LocalDate? = null
        var valorInicial = BigDecimal.ZERO
        for (i in 1 until dias.size) {
            val ayer = dias[i - 1]
            val dia = dias[i]
            var base = BigDecimal.ZERO
            var movido = BigDecimal.ZERO
            var alCierre = BigDecimal.ZERO
            for (t in tenencias) {
                val antes = precios.cierreEnOAntes(t.isin, ayer)?.precio?.takeIf { it.signum() > 0 } ?: continue
                val ahora = precios.cierreEnOAntes(t.isin, dia)?.precio?.takeIf { it.signum() > 0 } ?: continue
                // Lo que se tenía al cierre de [ayer] y lo comprado los días sin Xetra de en medio (un festivo, un fin de
                // semana), que va a ese mismo cierre: todo eso se mueve con lo que cambia el precio hasta [dia].
                alCierre += (t.participacionesEn(ayer)?.takeIf { it.signum() > 0 } ?: BigDecimal.ZERO) * antes
                val participaciones = t.participacionesEn(dia.minusDays(1))?.takeIf { it.signum() > 0 } ?: continue
                // Un posible split no es el mercado: ese día el ETF no se mueve, como un día sin su cierre.
                val cambio = if (precios.esSalto(t.isin, dia)) BigDecimal.ZERO else participaciones * (ahora - antes)
                base += participaciones * antes
                movido += cambio
                porEtf.merge(t.isin, cambio, BigDecimal::add)
            }
            if (base.signum() <= 0) continue
            if (desde == null) {
                desde = ayer
                // Lo que valía al cierre del primer día: lo comprado después es lo aportado.
                valorInicial = alCierre
                serie += PuntoMercado(ayer, CIEN.setScale(2))
            }
            indice = indice.multiply(BigDecimal.ONE.add(movido.divide(base, PRECISION), PRECISION), PRECISION)
            serie += PuntoMercado(dia, indice.multiply(CIEN).setScale(2, RoundingMode.HALF_UP))
        }
        val primero = desde ?: return null
        val delPeriodo = aportaciones.filter { it.fecha.isAfter(primero) && !it.fecha.isAfter(hasta) }

        val etfs = porEtf.map { (isin, movido) -> EtfEnMercado(isin, variacion(isin, objetivo, inicio, hasta, precios), Dinero.deEuros(movido)) }
            .sortedWith(compareByDescending<EtfEnMercado> { kotlin.math.abs(it.ganancia.centimos) }.thenBy { it.isin })
        return MercadoDePeriodo(
            periodo = periodo,
            desde = primero,
            hasta = hasta,
            ganancia = etfs.map { it.ganancia }.suma(),
            rentabilidad = indice.subtract(BigDecimal.ONE).multiply(CIEN).setScale(2, RoundingMode.HALF_UP),
            valorInicial = Dinero.deEuros(valorInicial),
            // El Saveback no es dinero vuestro, pero tampoco lo ha hecho el mercado: va con lo aportado, por lo que regaló.
            aportado = delPeriodo.map { SavebackYRedondeos.entrado(it) }.suma(),
            recortado = primero.isAfter(inicio),
            etfs = etfs,
            serie = serie,
            regalado = delPeriodo.mapNotNull { SavebackYRedondeos.importeDe(it) }.suma(),
        )
    }

    /**
     * Lo que ha cambiado el precio de un ETF en el periodo: de su último cierre hasta el principio del periodo (o, si
     * sus precios empiezan poco después, del primero) a su último cierre.
     */
    private fun variacion(isin: String, objetivo: LocalDate?, inicio: LocalDate, hasta: LocalDate, precios: HistoricoPrecios): BigDecimal? {
        val uno = listOf(isin)
        val primero = when (objetivo) {
            null -> precios.primerDia(uno)
            else -> precios.ultimoDiaHasta(uno, inicio) ?: precios.primerDia(uno)?.takeIf { !it.isAfter(objetivo.plusDays(MARGEN_DIAS)) }
        } ?: return null
        val antes = precios.cierreEn(isin, primero)?.precio?.takeIf { it.signum() > 0 } ?: return null
        val ultimo = precios.cierreEnOAntes(isin, hasta)?.takeIf { it.fecha.isAfter(primero) } ?: return null
        // Sin los posibles splits de en medio: se deshace cada salto con lo que valía la víspera.
        val ahora = precios.saltos(isin).filter { it.fecha.isAfter(primero) && !it.fecha.isAfter(ultimo.fecha) }
            .fold(ultimo.precio) { p, s -> p.multiply(s.antes.precio).divide(s.despues.precio, PRECISION) }
        return ahora.subtract(antes).multiply(CIEN).divide(antes, 2, RoundingMode.HALF_UP)
    }
}
