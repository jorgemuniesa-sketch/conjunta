package es.carteraconjunta.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Verde = Color(0xFF1F5B4A)
private val VerdeClaro = Color(0xFF8FD3BC)

/** Colores del sistema (Material You) si el móvil los ofrece; si no, el verde de la app. */
@Composable
fun TemaConjunta(content: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    val context = LocalContext.current
    val colores = when {
        android.os.Build.VERSION.SDK_INT >= 31 ->
            if (oscuro) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        oscuro -> darkColorScheme(primary = VerdeClaro)
        else -> lightColorScheme(primary = Verde)
    }
    MaterialTheme(colorScheme = colores, content = content)
}
