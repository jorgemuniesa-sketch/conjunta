package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import es.carteraconjunta.app.ui.Movimiento

/*
 * El logo: una cartera de la que salen tres tarjetas, que son también las barras de un gráfico que sube. La de cada persona
 * en su color y, la más alta, en el de lo que es de los dos. Los números son los de `herramientas/diseno/icono_app.py`, que
 * genera el icono de la app, en su rejilla de 108.
 */

private class Tarjeta(val x: Float, val arriba: Float, val claro: Color, val fuerte: Color)

private val TARJETAS = listOf(
    Tarjeta(31.2f, 46.5f, Color(0xFFD3ECFF), Color(0xFF5FB2FF)),
    Tarjeta(47f, 36.5f, Color(0xFFFFD2BA), Color(0xFFFF8453)),
    Tarjeta(62.8f, 26f, Color(0xFFFFF3AE), Color(0xFFF9C22E)),
)
private const val ANCHO = 14f
private const val RADIO = 5.2f

/** Hasta donde bajan por detrás de la cartera; escondidas del todo, su borde de arriba está aquí. */
private const val PIE = 74f
private const val ESCONDIDA = 66f
private const val CARTERA =
    "M26.5,65.4C26.5,62.8 28.3,60.9 30.9,60.7C46.5,59.6 60,57.2 75.4,51.6C78.6,50.4 81.5,52.4 81.5,55.8V71" +
        "C81.5,77.6 77.6,81.5 71,81.5H37C30.4,81.5 26.5,77.6 26.5,71z"
private const val CIERRE = "M81.5,61.3H71.6a6,6 0,0 0,0 12h9.9z"
private val VIOLETA_CLARO = Color(0xFFA070FF)
private val VIOLETA = Color(0xFF4E1CD6)

/** De la rejilla de 108 se ve el centro, como en el icono del móvil. */
private const val VISIBLE = 72f
private const val MARGEN = 18f

/**
 * El icono de la app en grande, de [lado] por [lado]. Con [animado], las tarjetas salen de la cartera una detrás de otra: es
 * el único momento de la app que se mueve sin que nadie toque nada. Con las animaciones del móvil quitadas ya están fuera.
 */
@Composable
fun LogoConjunta(lado: Dp, modifier: Modifier = Modifier, animado: Boolean = false) {
    val quieto = !animado || animacionesReducidas()
    val fuera = remember { TARJETAS.map { Animatable(if (quieto) 1f else 0f) } }
    fuera.forEachIndexed { i, tarjeta ->
        LaunchedEffect(Unit) { tarjeta.animateTo(1f, tween(Movimiento.LARGO, delayMillis = 160 + i * 110, easing = Movimiento.Llegada)) }
    }
    val cartera = remember { PathParser().parsePathString(CARTERA).toPath() }
    val cierre = remember { PathParser().parsePathString(CIERRE).toPath() }
    Canvas(modifier.size(lado).clip(RoundedCornerShape(percent = 26)).background(Brush.linearGradient(listOf(VIOLETA_CLARO, VIOLETA)))) {
        scale(size.width / VISIBLE, pivot = Offset.Zero) {
            translate(-MARGEN, -MARGEN) {
                TARJETAS.forEachIndexed { i, t ->
                    val arriba = ESCONDIDA + (t.arriba - ESCONDIDA) * fuera[i].value
                    drawRoundRect(
                        Brush.verticalGradient(listOf(t.claro, t.fuerte), startY = arriba, endY = PIE),
                        Offset(t.x, arriba),
                        Size(ANCHO, PIE - arriba),
                        CornerRadius(RADIO),
                    )
                }
                drawPath(cartera, Brush.verticalGradient(listOf(Color.White, Color(0xFFDCCEFF)), startY = 51f, endY = 81.5f))
                drawPath(cierre, VIOLETA)
                drawCircle(Color.White, 2.4f, Offset(72f, 67.3f))
            }
        }
    }
}
