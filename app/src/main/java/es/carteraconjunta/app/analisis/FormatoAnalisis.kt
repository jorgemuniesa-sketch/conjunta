package es.carteraconjunta.app.analisis

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

    /** Euros sin céntimos, redondeados: `1.235 €`. Para cifras de un vistazo y ejes. */
    fun eurosRedondos(d: Dinero): String {
        val euros = BigDecimal.valueOf(d.centimos, 2).setScale(0, RoundingMode.HALF_UP).toLong()
        val signo = if (euros < 0) "-" else ""
        val abs = kotlin.math.abs(euros).toString().reversed().chunked(3).joinToString(".").reversed()
        return "$signo$abs €"
    }

    /** `12.5` → `+12,5 %`, `-3.0` → `-3,0 %`, `0.0` → `0,0 %`. */
    fun porcentajeConSigno(p: BigDecimal): String {
        val signo = if (p.signum() > 0) "+" else ""
        return signo + porcentaje(p)
    }

    /** `41.7` → `41,7 %`. */
    fun porcentaje(p: BigDecimal): String = p.setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + " %"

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

/** Colores para mejor (verde) y peor (rojo), legibles en tema claro y oscuro. */
object ColoresAnalisis {
    private val VERDE_CLARO = Color(0xFF2E7D32)
    private val ROJO_CLARO = Color(0xFFC62828)
    private val VERDE_OSCURO = Color(0xFF81C995)
    private val ROJO_OSCURO = Color(0xFFF28B82)

    @Composable
    fun oscuro(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    @Composable
    fun mejor(): Color = if (oscuro()) VERDE_OSCURO else VERDE_CLARO

    @Composable
    fun peor(): Color = if (oscuro()) ROJO_OSCURO else ROJO_CLARO

    /** Color de [FormatoAnalisis.tono]: verde si mejora, rojo si empeora, neutro si no cambia. */
    @Composable
    fun deTono(tono: Int): Color = when {
        tono > 0 -> mejor()
        tono < 0 -> peor()
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
