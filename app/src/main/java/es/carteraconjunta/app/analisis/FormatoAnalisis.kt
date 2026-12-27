package es.carteraconjunta.app.analisis

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Formatos y colores del análisis. Lo que no pinta no depende de Compose y se prueba sin Android. */
object FormatoAnalisis {

    private val ESPANOL: Locale = Locale.forLanguageTag("es-ES")

    /** `septiembre 2026` → `Septiembre 2026`. */
    fun mes(mes: YearMonth): String =
        mes.month.getDisplayName(TextStyle.FULL_STANDALONE, ESPANOL).replaceFirstChar { it.titlecase(ESPANOL) } +
            " " + mes.year

    /** `Septiembre`, sin el año: para cuando el año ya está dicho. */
    fun soloMes(mes: YearMonth): String =
        mes.month.getDisplayName(TextStyle.FULL_STANDALONE, ESPANOL).replaceFirstChar { it.titlecase(ESPANOL) }

    /** Inicial del mes para el eje del gráfico anual: `E`, `F`, `M`… */
    fun inicialMes(mes: YearMonth): String =
        mes.month.getDisplayName(TextStyle.NARROW_STANDALONE, ESPANOL).uppercase(ESPANOL)

    /**
     * Euros sin céntimos, redondeados: `1.235 €`. Para cifras de un vistazo. Lo que no llega a medio euro va al céntimo
     * (`0,30 €`): «Lleváis gastados 0 €» no sería verdad.
     */
    fun eurosRedondos(d: Dinero): String = if (d.centimos != 0L && eurosRedondeados(d) == 0L) d.formatear() else sinCentimos(d)

    private fun sinCentimos(d: Dinero): String {
        val euros = eurosRedondeados(d)
        val signo = if (euros < 0) "-" else ""
        val abs = kotlin.math.abs(euros).toString().reversed().chunked(3).joinToString(".").reversed()
        return "$signo$abs\u00A0€"
    }

    /**
     * Lo que entra o sale en euros redondos, con su signo como en el resto de la app: `+1.053 €`, `-2.486 €`. Lo que
     * redondea a cero va sin signo (`0 €`): ni entra ni sale.
     */
    fun eurosRedondosConSigno(d: Dinero): String = (if (eurosRedondeados(d) > 0) "+" else "") + sinCentimos(d)

    /** Los euros enteros de [d], redondeados como en [eurosRedondos]. */
    fun eurosRedondeados(d: Dinero): Long = BigDecimal.valueOf(d.centimos, 2).setScale(0, RoundingMode.HALF_UP).toLong()

    /** `12.5` → `+12,5 %`, `-3.0` → `-3,0 %`, `0.0` → `0,0 %`. */
    fun porcentajeConSigno(p: BigDecimal): String {
        val signo = if (p.signum() > 0) "+" else ""
        return signo + porcentaje(p)
    }

    /** `41.7` → `42 %`: para decirlo en una frase. */
    fun entero(p: BigDecimal): String = p.setScale(0, RoundingMode.HALF_UP).toPlainString() + "\u00A0%"

    /** `41.7` → `41,7 %`. */
    fun porcentaje(p: BigDecimal): String = p.setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + "\u00A0%"

    /** Diferencia de dinero con signo: `+12,30 €`, `-5,00 €`. */
    fun conSigno(d: Dinero): String = (if (d.centimos > 0) "+" else "") + d.formatear()

    /** Cómo de buena es una diferencia: positiva si mejora. [masEsMejor] es falso para los gastos. */
    fun tono(diferencia: Dinero, masEsMejor: Boolean): Int = when {
        diferencia.centimos == 0L -> 0
        (diferencia.centimos > 0) == masEsMejor -> 1
        else -> -1
    }

    /** [valor] entre [maximo], de 0 a 1, para pintar barras y líneas. Aquí sí se usa coma flotante: solo pinta. */
    fun fraccion(valor: Dinero, maximo: Dinero): Float =
        if (maximo.centimos <= 0L) 0f else (valor.centimos.toFloat() / maximo.centimos.toFloat()).coerceIn(0f, 1f)
}
