package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/*
 * El signo de los dos: dos círculos que se pisan, el de cada persona. En las filas, de quién es algo lo dice el color de su
 * ficha: el de esa persona, el de la conjunta o el del total.
 */

/** La vista en la que están las cosas de [titular]: el mismo signo para una cuenta y para el botón que la enseña. */
fun vistaDe(titular: Titular): Vista = when (titular) {
    Titular.P1 -> Vista.P1
    Titular.P2 -> Vista.P2
    Titular.CONJUNTA -> Vista.CONJUNTA
}

/** De quién es una fila: un punto grande del color de [vista]. Decorativo: el nombre va siempre escrito al lado. */
@Composable
fun PuntoDeVista(vista: Vista, modifier: Modifier = Modifier, lado: Dp = 12.dp) {
    Box(modifier.size(lado).clip(CircleShape).background(Conjunta.colores.de(vista)))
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
