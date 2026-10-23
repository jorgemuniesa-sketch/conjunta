package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Participaciones
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.TreeMap

/** Dinero que entra en la cartera (en positivo) en una fecha. */
data class Aportacion(val fecha: LocalDate, val importe: Dinero)

/**
 * Rentabilidad de la cartera teniendo en cuenta cuándo entró cada euro (ponderada por dinero): no es lo mismo ganar
 * un 5 % sobre lo aportado hace tres años que sobre lo aportado el mes pasado.
 */
data class RentabilidadCartera(
    /** Fecha de la primera aportación. */
    val desde: LocalDate,
    /** Días desde [desde] hasta la fecha del cálculo. */
    val dias: Int,
    /** Rentabilidad acumulada en todo el periodo, en tanto por ciento con 2 decimales. */
    val periodo: BigDecimal,
    /** La misma, al año (TIR). null con menos de un año de datos: anualizar unas semanas da cifras disparatadas. */
    val anual: BigDecimal?,
)

/**
 * Tasa interna de rentabilidad de la cartera. Busca la rentabilidad diaria `r` con la que cada aportación, creciendo
 * desde su fecha, suma el valor de hoy: `Σ aportación × (1 + r)^días = valor`. Con días enteros, todo se calcula con
 * `BigDecimal` (nunca `Double`), por bisección.
 */
object Tir {

    /** Con menos días no se calcula nada: no hay base para hablar de rentabilidad. */
    const val MINIMO_DIAS = 7

    /** Días a partir de los cuales la rentabilidad se da también al año. */
    const val DIAS_PARA_ANUALIZAR = 365

    private const val MAXIMO_DIAS = 100L * 366
    private const val VUELTAS = 90
    private val PRECISION = MathContext(24, RoundingMode.HALF_EVEN)
    private val DOS = BigDecimal(2)
    private val CIEN = BigDecimal(100)

    /** Factor diario mínimo y máximo que se busca: de perder el 99 % al año a multiplicar por doce. Fuera, null. */
    private val FACTOR_MINIMO = BigDecimal("0.987")
    private val FACTOR_MAXIMO = BigDecimal("1.007")

    /**
     * Lo aportado a la cartera de [personas] hasta [hoy]. Las participaciones de partida cuentan por lo que valían en
     * su fecha (no por lo que costaron: lo ganado antes no es rentabilidad de después), así que hace falta su precio
     * de ese día o el último anterior: sin él devuelve null. Las compras cuentan por su importe.
     */
    fun aportaciones(
        personas: Set<Persona>,
        partida: Iterable<Participaciones>,
        compras: Iterable<Compra>,
        precios: HistoricoPrecios,
        hoy: LocalDate,
    ): List<Aportacion>? {
        val lista = ArrayList<Aportacion>()
        for (p in partida) {
            if (p.persona !in personas || p.aFecha.isAfter(hoy)) continue
            val precio = precios.cierreEnOAntes(p.isin, p.aFecha)?.precio?.takeIf { it.signum() > 0 } ?: return null
            lista += Aportacion(p.aFecha, Dinero.deEuros(p.participaciones * precio))
        }
        for (c in compras) {
            if (c.persona in personas && !c.fecha.isAfter(hoy)) lista += Aportacion(c.fecha, c.importe)
        }
        return lista
    }

    /**
     * Rentabilidad de unas [aportaciones] que hoy valen [valor]. null si no hay nada aportado, si la primera aportación
     * tiene menos de [MINIMO_DIAS] días o si el resultado se sale de lo razonable (una cartera que vale cero, por
     * ejemplo).
     */
    fun calcular(aportaciones: List<Aportacion>, valor: Dinero, hoy: LocalDate): RentabilidadCartera? {
        // Céntimos aportados por antigüedad en días: varias del mismo día se suman.
        val porDias = TreeMap<Int, Long>()
        for (a in aportaciones) {
            // Una venta (una compra en negativo) es dinero que vuelve de la cartera: cuenta, en negativo.
            if (a.importe.centimos == 0L || a.fecha.isAfter(hoy)) continue
            val dias = ChronoUnit.DAYS.between(a.fecha, hoy)
            if (dias > MAXIMO_DIAS) return null
            porDias[dias.toInt()] = Math.addExact(porDias[dias.toInt()] ?: 0L, a.importe.centimos)
        }
        if (porDias.isEmpty() || valor.centimos <= 0) return null
        val dias = porDias.lastKey()
        if (dias < MINIMO_DIAS) return null

        val objetivo = BigDecimal.valueOf(valor.centimos)

        /** Lo que valdrían hoy las aportaciones con el factor diario [x], comparado con lo que valen. */
        fun comparar(x: BigDecimal): Int {
            var suma = BigDecimal.ZERO
            for ((antiguedad, centimos) in porDias) {
                suma = suma.add(BigDecimal.valueOf(centimos).multiply(x.pow(antiguedad, PRECISION), PRECISION), PRECISION)
            }
            return suma.compareTo(objetivo)
        }
        if (comparar(FACTOR_MINIMO) > 0 || comparar(FACTOR_MAXIMO) < 0) return null

        var bajo = FACTOR_MINIMO
        var alto = FACTOR_MAXIMO
        repeat(VUELTAS) {
            val medio = bajo.add(alto).divide(DOS, PRECISION)
            if (comparar(medio) > 0) alto = medio else bajo = medio
        }
        val factor = bajo.add(alto).divide(DOS, PRECISION)

        fun porcentaje(enDias: Int): BigDecimal =
            factor.pow(enDias, PRECISION).subtract(BigDecimal.ONE).multiply(CIEN).setScale(2, RoundingMode.HALF_UP)

        return RentabilidadCartera(
            desde = hoy.minusDays(dias.toLong()),
            dias = dias,
            periodo = porcentaje(dias),
            anual = if (dias >= DIAS_PARA_ANUALIZAR) porcentaje(DIAS_PARA_ANUALIZAR) else null,
        )
    }
}
