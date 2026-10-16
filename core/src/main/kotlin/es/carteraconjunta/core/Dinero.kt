package es.carteraconjunta.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Importe en euros guardado en céntimos. Nunca se usa Double para dinero
 * (ver *Modelo de datos y reglas* en docs/PLAN.md).
 */
@JvmInline
value class Dinero(val centimos: Long) : Comparable<Dinero> {

    operator fun plus(otro: Dinero) = Dinero(Math.addExact(centimos, otro.centimos))
    operator fun minus(otro: Dinero) = Dinero(Math.subtractExact(centimos, otro.centimos))
    operator fun unaryMinus() = Dinero(Math.negateExact(centimos))
    override fun compareTo(other: Dinero) = centimos.compareTo(other.centimos)

    val esNegativo: Boolean get() = centimos < 0

    fun aEuros(): BigDecimal = BigDecimal.valueOf(centimos, 2)

    /**
     * Formato español: `1.234,56 €`, `-0,05 €`. Entre la cifra y el euro va un espacio que no se parte
     * ([ESPACIO_FIJO]), para que el `€` nunca baje solo a la línea siguiente.
     */
    fun formatear(): String {
        val signo = if (centimos < 0) "-" else ""
        val abs = Math.absExact(centimos)
        val enteros = (abs / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val decimales = (abs % 100).toString().padStart(2, '0')
        return "$signo$enteros,$decimales$ESPACIO_FIJO€"
    }

    override fun toString() = formatear()

    companion object {
        val CERO = Dinero(0)

        /**
         * El espacio entre una cifra y su unidad (`12,50 €`, `5,2 %`, `1,2 mil €`): U+00A0, el espacio que no se parte.
         * Tiene el ancho de un espacio normal, lo dibujan todas las fuentes y es el que pone CLDR en español; el estrecho
         * (U+202F) cambiaría el ancho de cada cifra de la app.
         */
        const val ESPACIO_FIJO = '\u00A0'

        /** Redondea a céntimos, con las mitades alejándose de cero (12,345 → 12,35). */
        fun deEuros(euros: BigDecimal): Dinero =
            Dinero(euros.setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact())

        fun deEuros(euros: String): Dinero = deEuros(BigDecimal(euros))
    }
}

fun Iterable<Dinero>.suma(): Dinero = fold(Dinero.CERO) { acc, d -> acc + d }
