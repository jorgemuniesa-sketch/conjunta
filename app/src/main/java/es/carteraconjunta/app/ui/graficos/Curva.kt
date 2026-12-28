package es.carteraconjunta.app.ui.graficos

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/*
 * El trazo de las curvas de la app: gruesas, de punta redonda y suaves, sin inventarse subidas ni bajadas entre dos puntos.
 */

/**
 * La curva que pasa por [puntos] (de izquierda a derecha), suave pero fiel: entre dos puntos nunca sale de lo que hay entre
 * sus alturas (interpolación cúbica monótona). Un gasto acumulado no baja al dibujarlo.
 */
internal fun curvaSuave(puntos: List<Offset>): Path = Path().apply {
    if (puntos.isEmpty()) return@apply
    moveTo(puntos[0].x, puntos[0].y)
    if (puntos.size < 2) return@apply
    val pendientes = pendientes(puntos)
    for (i in 0 until puntos.lastIndex) {
        val a = puntos[i]
        val b = puntos[i + 1]
        val tercio = (b.x - a.x) / 3f
        cubicTo(a.x + tercio, a.y + pendientes[i] * tercio, b.x - tercio, b.y - pendientes[i + 1] * tercio, b.x, b.y)
    }
}

/** La inclinación de la curva en cada punto: la media armónica de las de sus lados, y plana donde la línea cambia de sentido. */
internal fun pendientes(puntos: List<Offset>): FloatArray {
    val lados = FloatArray(puntos.size - 1) { i ->
        val ancho = puntos[i + 1].x - puntos[i].x
        if (ancho <= 0f) 0f else (puntos[i + 1].y - puntos[i].y) / ancho
    }
    return FloatArray(puntos.size) { i ->
        when (i) {
            0 -> lados.first()
            puntos.lastIndex -> lados.last()
            else -> {
                val a = lados[i - 1]
                val b = lados[i]
                if (a * b <= 0f) 0f else 2f * a * b / (a + b)
            }
        }
    }
}

/** El punto en el que se está: un aro del [color] de la curva, separado de ella por el [fondo]. */
internal fun DrawScope.puntoDeHoy(centro: Offset, color: Color, fondo: Color) {
    drawCircle(fondo, 12.dp.toPx(), centro)
    drawCircle(color, 9.dp.toPx(), centro)
    drawCircle(fondo, 4.dp.toPx(), centro)
}
