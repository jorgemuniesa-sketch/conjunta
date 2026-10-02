package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import es.carteraconjunta.app.ui.Conjunta

/** El logo de la app (dos círculos que se cruzan: lo de cada uno y lo de los dos) sobre el degradado verde. Decorativo. */
@Composable
fun LogoConjunta(tamano: Dp, modifier: Modifier = Modifier) {
    val c = Conjunta.colores
    Canvas(modifier.size(tamano)) {
        drawRoundRect(
            Brush.linearGradient(listOf(c.destacadoFin, c.destacadoInicio), start = Offset.Zero, end = Offset(size.width, size.height)),
            cornerRadius = CornerRadius(size.width * 0.28f),
        )
        val radio = size.width * 0.2f
        val grosor = size.width * 0.075f
        drawCircle(Color.White, radius = radio, center = Offset(size.width * 0.40f, size.height / 2), style = Stroke(grosor))
        drawCircle(Color.White.copy(alpha = 0.85f), radius = radio, center = Offset(size.width * 0.60f, size.height / 2), style = Stroke(grosor))
    }
}
