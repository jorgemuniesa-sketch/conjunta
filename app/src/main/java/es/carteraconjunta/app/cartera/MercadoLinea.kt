package es.carteraconjunta.app.cartera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.inversiones.PuntoMercado

/**
 * La línea de un periodo de «Cómo va la bolsa»: cómo ha ido la cartera día a día, en tanto por ciento sobre el
 * principio. No es un gráfico de dinero: el eje dice tantos por ciento (lo más alto, el punto de partida y lo más
 * bajo) y la línea discontinua marca de dónde se partía. Va en verde si acaba por encima y en rojo si acaba por debajo,
 * y debajo lleva las dos fechas. Con menos de tres puntos no pinta nada.
 */
@Composable
internal fun LineaDeMercado(serie: List<PuntoMercado>, modifier: Modifier = Modifier) {
    val trazo = remember(serie) { TrazoMercado.de(serie) } ?: return
    val colores = Conjunta.colores
    val tenue = MaterialTheme.colorScheme.onSurfaceVariant
    val color = when (trazo.final.signum()) {
        1 -> colores.positivo
        -1 -> colores.negativo
        else -> tenue
    }
    val oscuro = esOscuro()
    // El fondo de la tarjeta en la que va (ver `Tarjeta`), para el hueco del punto del último día.
    val fondo = if (oscuro) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest
    val rejilla = MaterialTheme.colorScheme.outlineVariant
    val relleno = if (oscuro) 0.20f else 0.12f
    val estiloEje = MaterialTheme.typography.labelSmall.copy(color = tenue)
    val medidor = rememberTextMeasurer()
    // Las marcas del eje se miden una vez, no en cada fotograma: lo más alto, el punto de partida y lo más bajo.
    val marcas = remember(trazo, estiloEje) {
        listOfNotNull(
            Marca(1f, medidor.measure(Panel.porcentaje(trazo.maximo), estiloEje), deLaBase = false).takeIf { trazo.maximo.signum() > 0 },
            Marca(trazo.base, medidor.measure(PARTIDA, estiloEje), deLaBase = true),
            Marca(0f, medidor.measure(Panel.porcentaje(trazo.minimo), estiloEje), deLaBase = false).takeIf { trazo.minimo.signum() < 0 },
        )
    }
    val progreso = remember(trazo) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(DURACION_MS, easing = FastOutSlowInEasing)) }

    val descripcion = stringResource(
        R.string.mercado_voz_linea,
        Panel.porcentaje(trazo.maximo), TextosMercado.dia(trazo.diaMaximo),
        Panel.porcentaje(trazo.minimo), TextosMercado.dia(trazo.diaMinimo),
        Panel.porcentaje(trazo.final),
    )
    val margen = with(LocalDensity.current) { (marcas.maxOf { it.texto.size.width } + Espacio.s.roundToPx()).toDp() }
    Column(modifier.clearAndSetSemantics { contentDescription = descripcion }) {
        Canvas(Modifier.fillMaxWidth().height(ALTURA)) {
            val arriba = 12.dp.toPx()
            val abajo = size.height - 12.dp.toPx()
            val ancho = size.width - margen.toPx()
            fun x(fraccion: Float) = fraccion * ancho
            fun y(fraccion: Float) = abajo - fraccion * (abajo - arriba)

            // El eje: una raya por marca, más marcada la del punto de partida. Si dos marcas se pisan, se queda la de
            // la partida, que es la que da la escala.
            val trazos = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            val yBase = y(trazo.base)
            marcas.forEach { marca ->
                val yy = y(marca.altura)
                val pisa = !marca.deLaBase && Math.abs(yy - yBase) < marca.texto.size.height
                if (pisa) return@forEach
                drawLine(
                    if (marca.deLaBase) tenue.copy(alpha = 0.7f) else rejilla,
                    Offset(0f, yy),
                    Offset(ancho, yy),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = trazos,
                )
                drawText(marca.texto, topLeft = Offset(size.width - marca.texto.size.width, yy - marca.texto.size.height / 2f))
            }

            val camino = Path()
            trazo.puntos.forEachIndexed { i, (px, py) -> if (i == 0) camino.moveTo(x(px), y(py)) else camino.lineTo(x(px), y(py)) }
            // El relleno va de la línea al punto de partida, no al suelo: lo que se ve es lo ganado o perdido desde él.
            val area = Path().apply {
                addPath(camino)
                lineTo(x(trazo.puntos.last().first), yBase)
                lineTo(x(trazo.puntos.first().first), yBase)
                close()
            }
            clipRect(right = ancho * progreso.value + 2.dp.toPx()) {
                drawPath(area, color.copy(alpha = relleno))
                drawPath(camino, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (progreso.value >= 1f) {
                val (px, py) = trazo.puntos.last()
                punto(Offset(x(px), y(py)), color, fondo)
            }
        }
        Row(Modifier.fillMaxWidth().padding(end = margen)) {
            Text(Formato.fechaCorta(serie.first().fecha), Modifier.weight(1f), style = estiloEje)
            Text(Formato.fechaCorta(serie.last().fecha), style = estiloEje)
        }
    }
}

/** Una marca del eje: su altura de 0 a 1 y su texto ya medido. */
private class Marca(val altura: Float, val texto: TextLayoutResult, val deLaBase: Boolean)

private fun DrawScope.punto(centro: Offset, color: Color, fondo: Color) {
    drawCircle(color.copy(alpha = 0.22f), radius = 9.dp.toPx(), center = centro)
    drawCircle(fondo, radius = 5.dp.toPx(), center = centro)
    drawCircle(color, radius = 3.5.dp.toPx(), center = centro)
}

/** La marca del punto de partida: de ahí salen los tantos por ciento de las otras dos. */
private const val PARTIDA = "0 %"
private const val DURACION_MS = 700
private val ALTURA = 132.dp
