package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Movimiento

/**
 * El logo de la app (dos aros que se cruzan: lo de cada uno y lo de los dos) sobre su baldosa verde, como el icono del
 * móvil. Decorativo.
 */
@Composable
fun LogoConjunta(tamano: Dp, modifier: Modifier = Modifier) {
    val c = Conjunta.colores
    Canvas(modifier.size(tamano)) {
        drawRoundRect(
            Brush.linearGradient(listOf(c.destacadoInicio, c.destacadoFin), start = Offset.Zero, end = Offset(size.width, size.height)),
            cornerRadius = CornerRadius(size.width * 0.3f),
        )
        aros(Color.White, juntos = 1f, escala = 1f)
    }
}

/**
 * Los dos aros solos, en [color], sin baldosa. Con [animado], al aparecer llegan cada uno desde su lado hasta cruzarse:
 * es el único momento de la app que se mueve sin que nadie toque nada (al abrirla). Con las animaciones del móvil
 * quitadas aparecen ya cruzados.
 */
@Composable
fun ArosConjunta(tamano: Dp, color: Color, modifier: Modifier = Modifier, animado: Boolean = true) {
    val quieto = !animado || animacionesReducidas()
    val juntos = remember { Animatable(if (quieto) 1f else 0f) }
    LaunchedEffect(Unit) { juntos.animateTo(1f, tween(Movimiento.LARGO * 2, delayMillis = 120, easing = Movimiento.Llegada)) }
    Canvas(modifier.size(tamano)) { aros(color, juntos.value, escala = 1.3f) }
}

/**
 * Dibuja los dos aros, con el radio a la [escala] del de la baldosa (1 = como en el icono, sobre su baldosa; 1,3 = los
 * aros solos, ocupando su sitio). Con [juntos] a 0 están separados; a 1, cruzados como en el icono. El de la derecha va
 * un poco apagado y por detrás: son dos, y se ve cuál es cuál.
 */
private fun DrawScope.aros(color: Color, juntos: Float, escala: Float) {
    val radio = size.width * 0.2f * escala
    val grosor = radio * 0.37f
    val separacion = radio * 0.5f + (1f - juntos) * radio * 0.9f
    val centro = size.width / 2f
    drawCircle(color.copy(alpha = color.alpha * 0.78f), radius = radio, center = Offset(centro + separacion, size.height / 2), style = Stroke(grosor))
    drawCircle(color, radius = radio, center = Offset(centro - separacion, size.height / 2), style = Stroke(grosor))
}
