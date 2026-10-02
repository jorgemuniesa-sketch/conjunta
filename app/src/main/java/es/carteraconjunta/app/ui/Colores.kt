package es.carteraconjunta.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Paleta de la app a partir del verde del icono (#1F5B4A), en claro y en oscuro. Los colores de ganancia y pérdida
 * cumplen un contraste de al menos 4,5:1 sobre el fondo de su modo, y nunca son la única pista: van con signo o flecha.
 */

internal val VerdeMarca = Color(0xFF1F5B4A)

internal val EsquemaClaro = lightColorScheme(
    primary = VerdeMarca,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7EBD6),
    onPrimaryContainer = Color(0xFF002117),
    inversePrimary = Color(0xFF8FD3BC),
    secondary = Color(0xFF4B635A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE9DC),
    onSecondaryContainer = Color(0xFF072018),
    tertiary = Color(0xFF835400),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB3),
    onTertiaryContainer = Color(0xFF291800),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FAF7),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF5FAF7),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DF),
    onSurfaceVariant = Color(0xFF3F4945),
    surfaceTint = VerdeMarca,
    inverseSurface = Color(0xFF2C322F),
    inverseOnSurface = Color(0xFFECF2EE),
    outline = Color(0xFF6F7975),
    outlineVariant = Color(0xFFBFC9C3),
    surfaceBright = Color(0xFFF5FAF7),
    surfaceDim = Color(0xFFD5DBD8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF5F1),
    surfaceContainer = Color(0xFFE9EFEB),
    surfaceContainerHigh = Color(0xFFE3EAE5),
    surfaceContainerHighest = Color(0xFFDEE4E0),
)

internal val EsquemaOscuro = darkColorScheme(
    primary = Color(0xFF8FD3BC),
    onPrimary = Color(0xFF00382A),
    primaryContainer = VerdeMarca,
    onPrimaryContainer = Color(0xFFB7EBD6),
    inversePrimary = VerdeMarca,
    secondary = Color(0xFFB2CCC0),
    onSecondary = Color(0xFF1D352D),
    secondaryContainer = Color(0xFF344B43),
    onSecondaryContainer = Color(0xFFCDE9DC),
    tertiary = Color(0xFFF7BC6B),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF633F00),
    onTertiaryContainer = Color(0xFFFFDDB3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1412),
    onBackground = Color(0xFFDEE4E0),
    surface = Color(0xFF0E1412),
    onSurface = Color(0xFFDEE4E0),
    surfaceVariant = Color(0xFF3F4945),
    onSurfaceVariant = Color(0xFFBFC9C3),
    surfaceTint = Color(0xFF8FD3BC),
    inverseSurface = Color(0xFFDEE4E0),
    inverseOnSurface = Color(0xFF2C322F),
    outline = Color(0xFF89938E),
    outlineVariant = Color(0xFF3F4945),
    surfaceBright = Color(0xFF343A37),
    surfaceDim = Color(0xFF0E1412),
    surfaceContainerLowest = Color(0xFF090F0D),
    surfaceContainerLow = Color(0xFF171D1A),
    surfaceContainer = Color(0xFF1B211E),
    surfaceContainerHigh = Color(0xFF252B28),
    surfaceContainerHighest = Color(0xFF303633),
)

/** Colores con significado (ganancia, pérdida, estimado) y la paleta de las series de los gráficos. */
@Immutable
data class ColoresConjunta(
    /** Ingresos y ganancias. */
    val positivo: Color,
    val positivoSuave: Color,
    /** Gastos y pérdidas. */
    val negativo: Color,
    val negativoSuave: Color,
    /** Cifras con participaciones estimadas. */
    val estimado: Color,
    val estimadoSuave: Color,
    /** Series de los gráficos de reparto, en orden; se repiten si hay más porciones. */
    val series: List<Color>,
    /** Degradado de la tarjeta principal. */
    val destacadoInicio: Color,
    val destacadoFin: Color,
) {
    fun serie(indice: Int): Color = series[indice % series.size]

    companion object {
        val CLAROS = ColoresConjunta(
            positivo = Color(0xFF17784A),
            positivoSuave = Color(0xFFD3F2E0),
            negativo = Color(0xFFB93A28),
            negativoSuave = Color(0xFFFCE0DA),
            estimado = Color(0xFF835400),
            estimadoSuave = Color(0xFFFFE8C7),
            series = listOf(
                Color(0xFF1F5B4A), Color(0xFF3A7BD5), Color(0xFFD99A2B), Color(0xFF8A63D2),
                Color(0xFF2BA39A), Color(0xFFC2558F), Color(0xFF6F8A2E), Color(0xFF5B6B79),
            ),
            destacadoInicio = Color(0xFF1F5B4A),
            destacadoFin = Color(0xFF2F7F67),
        )
        val OSCUROS = ColoresConjunta(
            positivo = Color(0xFF6FD8A0),
            positivoSuave = Color(0xFF16382A),
            negativo = Color(0xFFFF8E7A),
            negativoSuave = Color(0xFF452019),
            estimado = Color(0xFFF7BC6B),
            estimadoSuave = Color(0xFF3D2A0B),
            series = listOf(
                Color(0xFF6CCBA9), Color(0xFF82B4F2), Color(0xFFF2C066), Color(0xFFB79CF2),
                Color(0xFF5FD3C8), Color(0xFFEB8CC2), Color(0xFFB7CB6E), Color(0xFF9DAAB6),
            ),
            destacadoInicio = Color(0xFF1F5B4A),
            destacadoFin = Color(0xFF123A30),
        )
    }
}

internal val LocalColores = staticCompositionLocalOf { ColoresConjunta.CLAROS }

/** Acceso corto a los colores con significado: `Conjunta.colores.positivo`. */
object Conjunta {
    val colores: ColoresConjunta
        @Composable @ReadOnlyComposable get() = LocalColores.current
}
