package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/*
 * El signo de la app: dos círculos de tinta que se pisan. El azul es la persona 1, el naranja la persona 2 y lo que
 * pisan los dos, lo que es de ambos. Dice de quién es algo rellenando la parte que toca; lo demás queda en hueco.
 */

/** Qué partes de los dos círculos van con tinta. */
private class Partes(val uno: Boolean, val dos: Boolean, val ambos: Boolean)

private fun partes(vista: Vista) = when (vista) {
    Vista.P1 -> Partes(uno = true, dos = false, ambos = false)
    Vista.P2 -> Partes(uno = false, dos = true, ambos = false)
    Vista.CONJUNTA -> Partes(uno = false, dos = false, ambos = true)
    Vista.TOTAL -> Partes(uno = true, dos = true, ambos = true)
}

/** La vista en la que están las cosas de [titular]: el mismo signo para una cuenta y para el botón que la enseña. */
fun vistaDe(titular: Titular): Vista = when (titular) {
    Titular.P1 -> Vista.P1
    Titular.P2 -> Vista.P2
    Titular.CONJUNTA -> Vista.CONJUNTA
}

/** Los dos círculos con la parte de [vista] rellena. Decorativo: el nombre de quién es va siempre escrito al lado. */
@Composable
fun Circulos(vista: Vista, modifier: Modifier = Modifier, alto: Dp = 14.dp) {
    val c = Conjunta.colores
    val p = partes(vista)
    Canvas(modifier.size(alto * PROPORCION, alto)) {
        val uno = if (p.uno) c.uno else c.hueco
        val dos = if (p.dos) c.dos else c.hueco
        // En la vista de una persona su círculo va entero: lo que comparte también es suyo.
        val medio = if (p.ambos) c.ambos else if (p.uno) c.uno else if (p.dos) c.dos else c.hueco
        dosCirculos(uno, dos, medio, juntos = 1f)
    }
}

/** El hueco de los círculos en una fila, centrados en el sitio de su icono. */
@Composable
fun CirculosDeFila(vista: Vista, modifier: Modifier = Modifier) {
    Box(modifier.size(ANCHO_ICONO, 24.dp), contentAlignment = Alignment.CenterStart) { Circulos(vista) }
}

/**
 * Los dos círculos enteros, en grande: el logo. Con [animado], al aparecer llegan cada uno desde su lado y se pisan: es el
 * único momento de la app que se mueve sin que nadie toque nada. Con las animaciones del móvil quitadas ya están juntos.
 */
@Composable
fun LogoConjunta(alto: Dp, modifier: Modifier = Modifier, animado: Boolean = false) {
    val c = Conjunta.colores
    val quieto = !animado || animacionesReducidas()
    val juntos = remember { Animatable(if (quieto) 1f else 0f) }
    LaunchedEffect(Unit) { juntos.animateTo(1f, tween(Movimiento.LARGO * 2, delayMillis = 120, easing = Movimiento.Llegada)) }
    // El lienzo deja sitio a los lados para cuando aún están separados.
    Canvas(modifier.size(alto * PROPORCION, alto)) { dosCirculos(c.uno, c.dos, c.ambos, juntos.value) }
}

/** El ancho del signo por cada unidad de alto: los dos círculos se pisan algo menos de la mitad. */
internal const val PROPORCION = 1.56f

/**
 * Dibuja los dos círculos con [medio] en lo que se pisan, centrados en [centro] y de [alto]; sin decirlo, ocupan todo el
 * lienzo. Con [juntos] a 0 aún no se tocan; a 1 están en su sitio.
 */
internal fun DrawScope.dosCirculos(
    uno: Color,
    dos: Color,
    medio: Color,
    juntos: Float = 1f,
    centro: Offset = Offset(size.width / 2f, size.height / 2f),
    alto: Float = size.height,
) {
    val radio = alto / 2f
    val separacion = radio * (PROPORCION - 1f) + (1f - juntos) * radio * 0.6f
    val a = Path().apply { addOval(Rect(centro - Offset(separacion, 0f), radio)) }
    val b = Path().apply { addOval(Rect(centro + Offset(separacion, 0f), radio)) }
    // Si lo que se pisan es de uno solo, basta con pintarlo el último: recortar la intersección dejaba su filo a la vista.
    if (medio == uno) {
        drawPath(b, dos)
        drawPath(a, uno)
        return
    }
    drawPath(a, uno)
    drawPath(b, dos)
    if (medio != dos) drawPath(Path.combine(PathOperation.Intersect, a, b), medio)
}
