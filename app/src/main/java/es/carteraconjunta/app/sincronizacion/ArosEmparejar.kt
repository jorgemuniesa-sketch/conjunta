package es.carteraconjunta.app.sincronizacion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.animacionesReducidas
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import kotlin.math.max

/*
 * El emparejamiento dicho con el símbolo de la app: dos aros, uno por móvil, que se acercan a medida que los móviles se
 * encuentran, se conectan y comprueban el código, y que acaban cruzados como en el icono cuando ya están emparejados.
 * No se mueven solos: cada paso lo da Nearby o la persona (ver *Movimiento* en docs/DISENO.md).
 */

/** Lo cerca que están los aros (0, separados; 1, cruzados como en el icono) en cada momento de [estado]. */
internal fun cercania(estado: EstadoNearby, emparejado: Boolean): Float = when (estado) {
    EstadoNearby.Inactivo -> if (emparejado) 1f else 0f
    is EstadoNearby.Buscando -> 0.12f
    EstadoNearby.Conectando -> 0.42f
    is EstadoNearby.Codigo -> 0.64f
    EstadoNearby.EsperandoAlOtro -> 0.8f
    EstadoNearby.Sincronizando -> 0.9f
    is EstadoNearby.Hecho -> 1f
    is EstadoNearby.Fallo -> if (emparejado) 1f else 0f
}

/**
 * Los dos aros del emparejamiento con el nombre de cada móvil debajo: a la izquierda, este móvil ([este]), en el verde
 * de la marca; a la derecha, el del otro ([otro]), más claro y por detrás. [cercania] los acerca (con la curva de
 * llegada, en dos tiempos largos) y, al llegar a 1, se cruzan y en el cruce aparece una marca de hecho; los nombres se
 * apagan, porque ya son uno. Decorativo: lo que pasa lo dice el texto de la tarjeta.
 */
@Composable
internal fun ArosEmparejar(cercania: Float, este: String, otro: String, modifier: Modifier = Modifier, alto: Dp = 104.dp) {
    val quieto = animacionesReducidas()
    val juntos by animateFloatAsState(
        cercania.coerceIn(0f, 1f),
        if (quieto) snap() else tween(Movimiento.LARGO * 2, easing = Movimiento.Llegada),
        label = "aros",
    )
    // La marca de hecho llega al final, cuando los aros ya casi se han cruzado.
    val hecho = ((juntos - 0.94f) / 0.06f).coerceIn(0f, 1f)
    val primario = MaterialTheme.colorScheme.primary
    val suave = primario.copy(alpha = 0.5f)
    val fondo = colorTarjeta()
    val positivo = Conjunta.colores.positivo
    Column(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        Canvas(Modifier.fillMaxWidth().height(alto)) {
            val radio = size.height * 0.34f
            val grosor = radio * 0.2f
            val (izquierda, derecha) = centros(radio, juntos)
            // Entre los dos, mientras están separados, unos puntos que dicen que se buscan.
            puntosEntre(izquierda, derecha, radio, suave.copy(alpha = suave.alpha * (1f - juntos)))
            drawCircle(suave, radius = radio, center = derecha, style = Stroke(grosor))
            drawCircle(primario, radius = radio, center = izquierda, style = Stroke(grosor))
            if (hecho > 0f) marcaHecho(Offset(size.width / 2f, size.height / 2f), radio * 0.42f * hecho, positivo, fondo)
        }
        // Los nombres, cada uno debajo de su aro mientras están separados.
        Layout(
            content = {
                Nombre(este, primario.copy(alpha = 1f - juntos))
                Nombre(otro, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 1f - juntos))
            },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) { piezas, limites ->
            val ancho = limites.maxWidth
            val radio = alto.toPx() * 0.34f
            val (izquierda, derecha) = with(Medidas(ancho.toFloat(), alto.toPx())) { centros(radio, juntos) }
            val maximo = (ancho / 2.6f).toInt()
            val medidas = piezas.map { it.measure(limites.copy(minWidth = 0, maxWidth = maximo)) }
            val altura = medidas.maxOf { it.height }
            layout(ancho, altura) {
                medidas[0].place((izquierda.x - medidas[0].width / 2f).toInt().coerceAtLeast(0), 0)
                medidas[1].place((derecha.x - medidas[1].width / 2f).toInt().coerceAtMost(ancho - medidas[1].width), 0)
            }
        }
    }
}

@Composable
private fun Nombre(texto: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        texto,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/** El tamaño del lienzo, para calcular los centros fuera de un [DrawScope] (al colocar los nombres). */
private class Medidas(val ancho: Float, val alto: Float)

/**
 * Dónde van los centros de los dos aros: juntos (1) a un radio de distancia, como en el icono; separados (0), a algo
 * más de tres radios, sin salirse del ancho.
 */
private fun Medidas.centros(radio: Float, juntos: Float): Pair<Offset, Offset> {
    val lejos = minOf(radio * 3.4f, ancho - radio * 2.6f)
    val distancia = max(radio, lejos + (radio - lejos) * juntos)
    val medio = ancho / 2f
    return Offset(medio - distancia / 2f, alto / 2f) to Offset(medio + distancia / 2f, alto / 2f)
}

private fun DrawScope.centros(radio: Float, juntos: Float) = Medidas(size.width, size.height).centros(radio, juntos)

/** Tres puntos en el hueco entre los dos aros. */
private fun DrawScope.puntosEntre(izquierda: Offset, derecha: Offset, radio: Float, color: androidx.compose.ui.graphics.Color) {
    if (color.alpha <= 0.01f) return
    val desde = izquierda.x + radio * 1.35f
    val hasta = derecha.x - radio * 1.35f
    if (hasta - desde < radio * 0.6f) return
    for (i in 0..2) {
        drawCircle(color, radius = radio * 0.07f, center = Offset(desde + (hasta - desde) * i / 2f, izquierda.y))
    }
}

/** La marca de hecho en el cruce: un círculo verde con la marca en el color de la tarjeta. */
private fun DrawScope.marcaHecho(centro: Offset, radio: Float, color: androidx.compose.ui.graphics.Color, fondo: androidx.compose.ui.graphics.Color) {
    drawCircle(fondo, radius = radio * 1.22f, center = centro)
    drawCircle(color, radius = radio, center = centro)
    val marca = Path().apply {
        moveTo(centro.x - radio * 0.45f, centro.y + radio * 0.02f)
        lineTo(centro.x - radio * 0.12f, centro.y + radio * 0.34f)
        lineTo(centro.x + radio * 0.48f, centro.y - radio * 0.3f)
    }
    drawPath(marca, fondo, style = Stroke(radio * 0.24f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * Los aros cruzados en pequeño, sobre la misma baldosa que [es.carteraconjunta.app.ui.componentes.IconoCirculo]: el
 * emparejamiento ya hecho, junto a «Emparejado con…». Decorativo.
 */
@Composable
internal fun ArosEmparejados(modifier: Modifier = Modifier, tamano: Dp = 44.dp) {
    val primario = MaterialTheme.colorScheme.primary
    val baldosa = primario.copy(alpha = if (esOscuro()) 0.18f else 0.11f)
    Canvas(modifier.size(tamano).clip(RoundedCornerShape(percent = 32)).background(baldosa)) {
        val radio = size.width * 0.17f
        val grosor = radio * 0.3f
        val medio = size.width / 2f
        drawCircle(primario.copy(alpha = 0.55f), radius = radio, center = Offset(medio + radio / 2f, size.height / 2f), style = Stroke(grosor))
        drawCircle(primario, radius = radio, center = Offset(medio - radio / 2f, size.height / 2f), style = Stroke(grosor))
    }
}
