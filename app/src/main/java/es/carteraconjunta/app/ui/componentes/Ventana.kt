package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Lo más ancha que es una hoja: con más, el nombre de una fila y su importe quedan demasiado lejos para leerlos juntos. */
internal val ANCHO_DE_HOJA = 640.dp

/**
 * La ventana entera: el fondo hasta los bordes y, en medio, la app como una hoja que no pasa de [ANCHO_DE_HOJA]. En un móvil
 * de pie la ocupa toda; tumbado o en una tableta va centrada. Lo que el sistema ponga a los lados (la cámara, la barra de tres
 * botones con el móvil tumbado) se aparta aquí para todas las pantallas a la vez, así que la cabecera, las filas y la barra de
 * abajo empiezan siempre en la misma vertical.
 */
@Composable
fun Ventana(modifier: Modifier = Modifier, contenido: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = ANCHO_DE_HOJA).fillMaxSize()) { contenido() }
    }
}
