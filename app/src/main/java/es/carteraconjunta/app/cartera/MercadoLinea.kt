package es.carteraconjunta.app.cartera

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.graficos.curva
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.graficos.Escalas
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.inversiones.PuntoMercado
import java.math.BigDecimal
import java.time.LocalDate

/**
 * La línea de un periodo de «Cómo va la bolsa»: cómo ha ido la cartera día a día, en tanto por ciento sobre el
 * principio. No es un gráfico de dinero: el eje dice tantos por ciento (lo más alto, el punto de partida y lo más
 * bajo) y una raya algo más marcada dice de dónde se partía. La línea es suave, como las de `ui/graficos`, con un
 * degradado hasta el punto de partida; va en verde si acaba por encima y en rojo si acaba por debajo, y debajo lleva las
 * dos fechas. Tocarla o arrastrar elige un día y dice cómo iba, con un toque muy leve en cada día nuevo; tocar otra vez el
 * mismo lo suelta. Con menos de tres puntos no pinta nada.
 */
@Composable
internal fun LineaDeMercado(serie: List<PuntoMercado>, modifier: Modifier = Modifier) {
    val trazo = remember(serie) { TrazoMercado.de(serie) } ?: return
    var seleccion by remember(serie) { mutableStateOf<Int?>(null) }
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
    val rejilla = colores.trazo
    val relleno = if (oscuro) 0.26f else 0.22f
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
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    // Cada día nuevo que se elige al arrastrar da un toque muy leve, como en los demás gráficos.
    val haptico = LocalHapticFeedback.current
    fun elegir(dia: Int) {
        if (dia != seleccion) haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        seleccion = dia
    }

    val descripcion = stringResource(
        R.string.mercado_voz_linea,
        Panel.porcentaje(trazo.maximo), TextosMercado.diaDicho(trazo.diaMaximo),
        Panel.porcentaje(trazo.minimo), TextosMercado.diaDicho(trazo.diaMinimo),
        Panel.porcentaje(trazo.final),
    )
    // A la derecha, el sitio de las marcas y un hueco para que el punto del último día no las toque.
    val margen = with(LocalDensity.current) { marcas.maxOf { it.texto.size.width }.toDp() } + HUECO_DEL_EJE
    val margenPx = with(LocalDensity.current) { margen.toPx() }
    val posiciones = remember(trazo) { trazo.puntos.map { it.first } }
    fun masCercano(x: Float, anchoTotal: Float): Int =
        Escalas.masCercano(posiciones, (x / (anchoTotal - margenPx).coerceAtLeast(1f)).coerceIn(0f, 1f))
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ALTURA)
                .semantics { contentDescription = descripcion }
                .pointerInput(posiciones, margenPx) {
                    detectTapGestures { toque ->
                        val dia = masCercano(toque.x, size.width.toFloat())
                        seleccion = if (seleccion == dia) null else dia
                    }
                }
                .pointerInput(posiciones, margenPx) {
                    detectHorizontalDragGestures(onDragStart = { toque -> elegir(masCercano(toque.x, size.width.toFloat())) }) { cambio, _ ->
                        cambio.consume()
                        elegir(masCercano(cambio.position.x, size.width.toFloat()))
                    }
                },
        ) {
            val arriba = 12.dp.toPx()
            val abajo = size.height - 12.dp.toPx()
            val ancho = size.width - margen.toPx()
            fun x(fraccion: Float) = fraccion * ancho
            fun y(fraccion: Float) = abajo - fraccion * (abajo - arriba)

            // El eje: una raya finísima por marca, más marcada la del punto de partida. Si dos marcas se pisan, se queda
            // la de la partida, que es la que da la escala.
            val yBase = y(trazo.base)
            marcas.forEach { marca ->
                val yy = y(marca.altura)
                val pisa = !marca.deLaBase && Math.abs(yy - yBase) < marca.texto.size.height
                if (pisa) return@forEach
                drawLine(
                    if (marca.deLaBase) tenue.copy(alpha = 0.45f) else rejilla,
                    Offset(0f, yy),
                    Offset(ancho, yy),
                    strokeWidth = 1.dp.toPx(),
                )
                drawText(marca.texto, topLeft = Offset(size.width - marca.texto.size.width, yy - marca.texto.size.height / 2f))
            }

            val camino = curva(trazo.puntos.map { (px, py) -> Offset(x(px), y(py)) })
            // El relleno va de la línea al punto de partida, no al suelo: lo que se ve es lo ganado o perdido desde él. Se
            // apaga hacia la partida, como el de los demás gráficos.
            val area = Path().apply {
                addPath(camino)
                lineTo(x(trazo.puntos.last().first), yBase)
                lineTo(x(trazo.puntos.first().first), yBase)
                close()
            }
            val degradado = if (trazo.final.signum() >= 0) {
                Brush.verticalGradient(listOf(color.copy(alpha = relleno), color.copy(alpha = 0f)), startY = arriba, endY = yBase)
            } else {
                Brush.verticalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = relleno)), startY = yBase, endY = abajo)
            }
            clipRect(right = ancho * progreso.value + 2.dp.toPx()) {
                drawPath(area, degradado)
                drawPath(camino, color, style = Stroke(width = 2.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            val elegido = seleccion?.takeIf { it in trazo.puntos.indices }
            if (elegido != null) {
                val (px, py) = trazo.puntos[elegido]
                drawLine(tenue.copy(alpha = 0.6f), Offset(x(px), arriba), Offset(x(px), abajo), strokeWidth = 1.dp.toPx())
                punto(Offset(x(px), y(py)), color, fondo)
            } else if (progreso.value >= 1f) {
                val (px, py) = trazo.puntos.last()
                punto(Offset(x(px), y(py)), color, fondo)
            }
        }
        // Las fechas de los extremos, que ya dice la línea de encima del gráfico; con un día elegido, en su lugar, ese día y
        // cómo iba, a todo lo ancho. Entre las dos fechas no cabía con año («15 oct 2026: +12,34 %») y se cortaba.
        val conAno = serie.first().fecha.year != serie.last().fecha.year
        fun fecha(dia: LocalDate) = if (conAno) Formato.fecha(dia) else Formato.fechaCorta(dia)
        val elegido = seleccion?.let { serie.getOrNull(it) }
        Row(Modifier.fillMaxWidth().padding(end = margen), verticalAlignment = Alignment.CenterVertically) {
            if (elegido != null) {
                Text(
                    stringResource(R.string.mercado_linea_dia, fecha(elegido.fecha), Panel.porcentaje(elegido.indice.subtract(CIEN))),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(fecha(serie.first().fecha), Modifier.weight(1f).clearAndSetSemantics {}, style = estiloEje)
                Text(fecha(serie.last().fecha), Modifier.clearAndSetSemantics {}, style = estiloEje)
            }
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
private const val PARTIDA = "0\u00A0%"
private val ALTURA = 148.dp
private val HUECO_DEL_EJE = 14.dp
private val CIEN = BigDecimal(100)
