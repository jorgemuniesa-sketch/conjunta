package es.carteraconjunta.tester.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Los colores de «Pino y salvia» (docs/DISENO.md de Cartera conjunta), para que el tester se parezca a la app.
private val Claro = lightColorScheme(
    primary = Color(0xFF1E5A47),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3EBDF),
    onPrimaryContainer = Color(0xFF14201A),
    background = Color(0xFFF1F3F0),
    onBackground = Color(0xFF14201A),
    surface = Color(0xFFF1F3F0),
    onSurface = Color(0xFF14201A),
    onSurfaceVariant = Color(0xFF55625B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF4F6F3),
    surfaceVariant = Color(0xFFE3E8E4),
    outlineVariant = Color(0xFFD6DDD8),
    error = Color(0xFFB3363B),
    errorContainer = Color(0xFFFBE4E2),
    onErrorContainer = Color(0xFF5C1517),
    tertiary = Color(0xFF8F5A06),
    tertiaryContainer = Color(0xFFFBEBD0),
    onTertiaryContainer = Color(0xFF3D2700),
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFF8FD4BA),
    onPrimary = Color(0xFF0B110F),
    primaryContainer = Color(0xFF1C4A3B),
    onPrimaryContainer = Color(0xFFE6ECE8),
    background = Color(0xFF0B110F),
    onBackground = Color(0xFFE6ECE8),
    surface = Color(0xFF0B110F),
    onSurface = Color(0xFFE6ECE8),
    onSurfaceVariant = Color(0xFFA3AFA8),
    surfaceContainerLowest = Color(0xFF151C19),
    surfaceContainerLow = Color(0xFF151C19),
    surfaceContainer = Color(0xFF151C19),
    surfaceVariant = Color(0xFF26302B),
    outlineVariant = Color(0xFF29332E),
    error = Color(0xFFFF8F87),
    errorContainer = Color(0xFF3A1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    tertiary = Color(0xFFEDB45E),
    tertiaryContainer = Color(0xFF35270F),
    onTertiaryContainer = Color(0xFFFBEBD0),
)

@Composable
fun TemaTester(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro, content = contenido)
}
