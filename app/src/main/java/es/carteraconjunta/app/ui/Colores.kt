package es.carteraconjunta.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Paleta «Pino y salvia» (ver docs/DISENO.md): un lienzo de salvia muy clara (o un verde casi negro de noche), tarjetas
 * blancas (o de pizarra verdosa), tinta verde muy oscura para el texto y el verde pino del icono como único color de
 * marca. Los colores con significado (ganancia, pérdida, atención) cumplen un contraste de al menos 4,5:1 sobre el
 * lienzo y sobre las tarjetas de su modo, y nunca son la única pista: van con signo, flecha o texto.
 *
 * Tabla de contrastes (WCAG 2.1), sobre lienzo / sobre tarjeta:
 *   claro  — tinta 15,0 / 16,8 · tinta secundaria 5,7 / 6,4 · pino 7,2 / 8,1 · positivo 5,0 / 5,6 · negativo 5,4 / 6,0
 *            · atención 5,2 / 5,8
 *   oscuro — tinta 15,9 / 14,5 · tinta secundaria 8,4 / 7,6 · pino 11,2 / 10,1 · positivo 10,5 / 9,5
 *            · negativo 8,7 / 7,9 · atención 10,3 / 9,3
 */

/** El verde del icono de la app. */
internal val VerdeMarca = Color(0xFF1E5A47)

/** El lienzo de cada modo: el fondo de la ventana y de todas las pantallas. */
internal val LienzoClaro = Color(0xFFF1F3F0)
internal val LienzoOscuro = Color(0xFF0B110F)

internal val EsquemaClaro = lightColorScheme(
    primary = VerdeMarca,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3EBDF),
    onPrimaryContainer = Color(0xFF07291E),
    inversePrimary = Color(0xFF8FD4BA),
    secondary = Color(0xFF4D6158),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE8E2),
    onSecondaryContainer = Color(0xFF0A1F17),
    tertiary = Color(0xFF8F5A06),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFBE7C6),
    onTertiaryContainer = Color(0xFF2C1A00),
    error = Color(0xFFB3363B),
    onError = Color.White,
    errorContainer = Color(0xFFFBE1DF),
    onErrorContainer = Color(0xFF410006),
    background = LienzoClaro,
    onBackground = Color(0xFF14201A),
    surface = LienzoClaro,
    onSurface = Color(0xFF14201A),
    surfaceVariant = Color(0xFFE3E8E4),
    onSurfaceVariant = Color(0xFF55625B),
    surfaceTint = VerdeMarca,
    inverseSurface = Color(0xFF1F2A25),
    inverseOnSurface = Color(0xFFEDF2EE),
    outline = Color(0xFF7B8781),
    outlineVariant = Color(0xFFD6DDD8),
    scrim = Color(0xFF07100C),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD9DED9),
    // En claro, lo que flota (tarjetas, hojas inferiores, diálogos) es blanco; surfaceContainer es el de las baldosas.
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF4F6F3),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFDEE3DF),
)

internal val EsquemaOscuro = darkColorScheme(
    primary = Color(0xFF8FD4BA),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF1C4A3B),
    onPrimaryContainer = Color(0xFFC6EEDD),
    inversePrimary = VerdeMarca,
    secondary = Color(0xFFB3CAC0),
    onSecondary = Color(0xFF1D342B),
    secondaryContainer = Color(0xFF25332D),
    onSecondaryContainer = Color(0xFFD3E8DE),
    tertiary = Color(0xFFEDB45E),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF3A2A0E),
    onTertiaryContainer = Color(0xFFFBE0B4),
    error = Color(0xFFFF8F87),
    onError = Color(0xFF5E0B10),
    errorContainer = Color(0xFF4A1A1B),
    onErrorContainer = Color(0xFFFFDAD7),
    background = LienzoOscuro,
    onBackground = Color(0xFFE6ECE8),
    surface = LienzoOscuro,
    onSurface = Color(0xFFE6ECE8),
    surfaceVariant = Color(0xFF26302B),
    onSurfaceVariant = Color(0xFFA3AFA8),
    surfaceTint = Color(0xFF8FD4BA),
    inverseSurface = Color(0xFFE6ECE8),
    inverseOnSurface = Color(0xFF1C2622),
    outline = Color(0xFF77847D),
    outlineVariant = Color(0xFF29332E),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF33403A),
    surfaceDim = LienzoOscuro,
    surfaceContainerLowest = Color(0xFF070C0A),
    surfaceContainerLow = Color(0xFF151C19),
    surfaceContainer = Color(0xFF151C19),
    surfaceContainerHigh = Color(0xFF1C2521),
    surfaceContainerHighest = Color(0xFF242E29),
)

/**
 * Colores con significado y los de los gráficos. Se leen con `Conjunta.colores`. Ninguno se usa solo: cada color va con
 * un signo, una flecha, un icono o una palabra que dice lo mismo.
 */
@Immutable
data class ColoresConjunta(
    /** Ingresos y ganancias. */
    val positivo: Color,
    val positivoSuave: Color,
    /** Gastos y pérdidas. */
    val negativo: Color,
    val negativoSuave: Color,
    /** Lo que pide atención (un permiso que caduca, algo pendiente). Se llama así por historia: antes eran las estimaciones. */
    val estimado: Color,
    val estimadoSuave: Color,
    /** Series de los gráficos de reparto, en orden; se repiten si hay más porciones. */
    val series: List<Color>,
    /** Principio y fin del panel de tinta ([es.carteraconjunta.app.ui.componentes.TarjetaDestacada]). */
    val destacadoInicio: Color,
    val destacadoFin: Color,
    /** El borde finísimo de las tarjetas y las líneas que separan filas. */
    val trazo: Color,
    /**
     * Lo que hay en las cuentas («Cuentas»), en todas partes: la barra y el punto de la portada de Inicio, los de la
     * pantalla del patrimonio y su línea en los gráficos. Salvia apagada, con al menos 3:1 sobre la tarjeta para la línea.
     */
    val cuentas: Color,
    /** La cartera de ETF («Cartera»), en todas partes: el pino de la marca. Lo aportado va siempre en [serie] (2), ámbar. */
    val cartera: Color,
    /** El patrimonio entero (cuentas más cartera) en los gráficos: la tinta, porque no es ni lo uno ni lo otro. */
    val patrimonio: Color,
    /** Lo que no es ni ganancia ni pérdida: traspasos, inversión, lo neutro. */
    val neutro: Color,
) {
    fun serie(indice: Int): Color = series[indice % series.size]

    /** Lo aportado (o invertido) en los gráficos, frente al valor: siempre el mismo ámbar. */
    val aportado: Color get() = serie(2)

    /** Lo mismo que [estimado], con el nombre de lo que es hoy. */
    val atencion: Color get() = estimado
    val atencionSuave: Color get() = estimadoSuave

    companion object {
        val CLAROS = ColoresConjunta(
            positivo = Color(0xFF16774A),
            positivoSuave = Color(0xFFDDF1E5),
            negativo = Color(0xFFB3363B),
            negativoSuave = Color(0xFFFBE4E2),
            estimado = Color(0xFF8F5A06),
            estimadoSuave = Color(0xFFFBEBD0),
            series = listOf(
                Color(0xFF1E5A47), Color(0xFF3566B5), Color(0xFFC08A2E), Color(0xFF8A4F9E),
                Color(0xFF1F8C88), Color(0xFFC0517A), Color(0xFF6F8A2E), Color(0xFF5B6B79),
            ),
            destacadoInicio = Color(0xFF235F4C),
            destacadoFin = Color(0xFF143A2F),
            trazo = Color(0xFFDDE3DE),
            cuentas = Color(0xFF74917F),
            cartera = Color(0xFF1E5A47),
            patrimonio = Color(0xFF14201A),
            neutro = Color(0xFF55625B),
        )
        val OSCUROS = ColoresConjunta(
            positivo = Color(0xFF6CD49C),
            positivoSuave = Color(0xFF15301F),
            negativo = Color(0xFFFF8F87),
            negativoSuave = Color(0xFF3A1A1A),
            estimado = Color(0xFFEDB45E),
            estimadoSuave = Color(0xFF35270F),
            series = listOf(
                Color(0xFF8FD4BA), Color(0xFF8DB5F2), Color(0xFFEDC06E), Color(0xFFC6A2E8),
                Color(0xFF62D2C8), Color(0xFFF08DB4), Color(0xFFB9CF72), Color(0xFFA2B0BD),
            ),
            destacadoInicio = Color(0xFF1D4A3C),
            destacadoFin = Color(0xFF0F2A22),
            trazo = Color(0xFF232C28),
            cuentas = Color(0xFF6A8478),
            cartera = Color(0xFF8FD4BA),
            patrimonio = Color(0xFFE6ECE8),
            neutro = Color(0xFFA3AFA8),
        )
    }
}

internal val LocalColores = staticCompositionLocalOf { ColoresConjunta.CLAROS }

/** Acceso corto a los colores con significado: `Conjunta.colores.positivo`. */
object Conjunta {
    val colores: ColoresConjunta
        @Composable @ReadOnlyComposable get() = LocalColores.current
}
