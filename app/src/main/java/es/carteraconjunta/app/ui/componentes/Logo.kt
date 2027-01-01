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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import es.carteraconjunta.app.ui.Movimiento

/*
 * El logo: dos anillos enlazados, uno por persona y cada uno de su color. Los trazados y los números son los que dice
 * `herramientas/diseno/icono_app.py`, que genera el icono de la app, en su rejilla de 108.
 */

/** Un anillo: su [trazado], dónde está su centro y [corte], el ángulo por el que pasa por debajo del otro. */
private class Anillo(val trazado: String, val x: Float, val corte: Float, val claro: Color, val fuerte: Color)

private val ANILLOS = listOf(
    Anillo(
        "M52.51,72.87A21.6,21.6 0 1,1 60.72,64.78" +
            "A12,12 0 0,1 54.85,58.44A13.6,13.6 0 1,0 46.64,66.78A23.2,23.2 0 0,0 52.51,72.87z",
        42f, 48f, Color(0xFFBFE3FF), Color(0xFF4AA6FF),
    ),
    Anillo(
        "M55.49,35.13A21.6,21.6 0 1,1 47.28,43.22" +
            "A12,12 0 0,1 53.15,49.56A13.6,13.6 0 1,0 61.36,41.22A23.2,23.2 0 0,0 55.49,35.13z",
        66f, 228f, Color(0xFFFFD0B5), Color(0xFFFF7A45),
    ),
)
private const val GIRO = -38f
private const val MEDIO = 54f

/** Hasta dónde va la luz de cada anillo desde su centro. */
private const val LUZ = 15.12f
private val VIOLETA_CLARO = Color(0xFF9A68FF)
private val VIOLETA = Color(0xFF4A18D0)

/** De la rejilla de 108 se ve el centro, como en el icono del móvil. */
private const val VISIBLE = 72f
private const val MARGEN = 18f

/**
 * El icono de la app en grande, de [lado] por [lado]. Con [animado], se dibuja un anillo y después el otro, que se enlaza con
 * él: es el único momento de la app que se mueve sin que nadie toque nada. Con las animaciones del móvil quitadas ya están.
 */
@Composable
fun LogoConjunta(lado: Dp, modifier: Modifier = Modifier, animado: Boolean = false) {
    val quieto = !animado || animacionesReducidas()
    val vueltas = remember { ANILLOS.map { Animatable(if (quieto) 1f else 0f) } }
    vueltas.forEachIndexed { i, vuelta ->
        LaunchedEffect(Unit) { vuelta.animateTo(1f, tween(2 * Movimiento.LARGO, delayMillis = 140 + i * 260, easing = Movimiento.Llegada)) }
    }
    val trazados = remember { ANILLOS.map { PathParser().parsePathString(it.trazado).toPath() } }
    Canvas(modifier.size(lado).clip(RoundedCornerShape(percent = 26)).background(Brush.linearGradient(listOf(VIOLETA_CLARO, VIOLETA)))) {
        scale(size.width / VISIBLE, pivot = Offset.Zero) {
            translate(-MARGEN, -MARGEN) {
                rotate(GIRO, Offset(MEDIO, MEDIO)) {
                    ANILLOS.forEachIndexed { i, a ->
                        val luz = Brush.linearGradient(listOf(a.claro, a.fuerte), Offset(a.x - LUZ, MEDIO - LUZ), Offset(a.x + LUZ, MEDIO + LUZ))
                        val vuelta = vueltas[i].value
                        if (vuelta >= 1f) {
                            drawPath(trazados[i], luz)
                        } else if (vuelta > 0f) {
                            // Lo ya dibujado es lo que cae dentro de una porción que se va abriendo desde el corte.
                            val porcion = Path().apply {
                                moveTo(a.x, MEDIO)
                                arcTo(Rect(Offset(a.x, MEDIO), MEDIO), a.corte, 360f * vuelta.coerceAtMost(0.999f), forceMoveTo = false)
                                close()
                            }
                            clipPath(porcion) { drawPath(trazados[i], luz) }
                        }
                    }
                }
            }
        }
    }
}
