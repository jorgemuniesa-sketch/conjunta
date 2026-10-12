package es.carteraconjunta.app.ui.graficos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import es.carteraconjunta.core.Dinero
import java.time.LocalDate

/** Una línea del gráfico: un valor en céntimos por cada fecha. Con [conArea], relleno degradado debajo. */
@Immutable
data class Linea(
    val nombre: String,
    val valores: List<Long>,
    val color: Color,
    val conArea: Boolean = true,
    val discontinua: Boolean = false,
)

/**
 * Gráfico de evolución: líneas con área degradada, rejilla con importes cortos a la derecha y una guía vertical en el
 * día elegido ([seleccion]). Tocar o arrastrar elige el día más cercano. Aparece dibujándose de izquierda a derecha.
 * Con los importes ocultos ([LocalImportesOcultos]) la rejilla va sin cifras: se ve la forma, no cuánto.
 *
 * [referencias] son importes que se marcan con una línea de lado a lado, más firme que la rejilla y sin punto (el cero
 * de un saldo previsto, por ejemplo): siempre entran en la escala, aunque ninguna línea llegue a ellos.
 */
@Composable
fun GraficoLineas(
    fechas: List<LocalDate>,
    lineas: List<Linea>,
    seleccion: Int?,
    alSeleccionar: (Int) -> Unit,
    descripcion: String,
    modifier: Modifier = Modifier,
    altura: Dp = 200.dp,
    referencias: List<Long> = emptyList(),
) {
    val posiciones = remember(fechas) { Escalas.posiciones(fechas) }
    val escala = remember(lineas, referencias) { Escalas.de(lineas.flatMap { it.valores } + referencias, objetivo = 3) }
    val medidor = rememberTextMeasurer()
    val estiloEje = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val rejilla = Conjunta.colores.trazo
    val guia = MaterialTheme.colorScheme.onSurfaceVariant
    val referencia = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    val fondo = MaterialTheme.colorScheme.surface
    val progreso = remember(fechas, lineas) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }

    // Cada día nuevo que se elige al arrastrar da un toque muy leve, como las muescas de una rueda.
    val haptico = LocalHapticFeedback.current
    val ultimo = remember { intArrayOf(-1) }
    val elegirActual by rememberUpdatedState<(Int) -> Unit>({ i ->
        if (i != ultimo[0]) {
            ultimo[0] = i
            haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        }
        alSeleccionar(i)
    })
    // Los importes del eje se miden una vez, no en cada fotograma.
    val ocultos = LocalImportesOcultos.current
    val medidas = remember(escala, estiloEje, ocultos) {
        if (ocultos) emptyList() else escala.marcas.map { medidor.measure(Formato.compacto(Dinero(it)), estiloEje) }
    }
    // Sin cifras queda un margen pequeño, para que el punto del último día no toque el borde.
    val margen = remember(medidas) { (medidas.maxOfOrNull { it.size.width } ?: 0) + 24f }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(altura)
            .semantics { contentDescription = descripcion }
            .pointerInput(posiciones, margen) {
                detectTapGestures { o -> elegir(o.x, size.width.toFloat(), margen, posiciones, elegirActual) }
            }
            .pointerInput(posiciones, margen) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> elegir(o.x, size.width.toFloat(), margen, posiciones, elegirActual) },
                ) { cambio, _ ->
                    cambio.consume()
                    elegir(cambio.position.x, size.width.toFloat(), margen, posiciones, elegirActual)
                }
            },
    ) {
        if (posiciones.isEmpty()) return@Canvas
        val margenDerecho = margen
        val arriba = 8.dp.toPx()
        val abajo = size.height - 4.dp.toPx()
        val anchoPlano = size.width - margenDerecho
        fun x(i: Int) = posiciones[i] * anchoPlano
        fun y(v: Long) = arriba + (1f - escala.fraccion(v)) * (abajo - arriba)

        // Rejilla de líneas finísimas con sus importes: está para leer, no para mirarla.
        escala.marcas.forEachIndexed { i, marca ->
            val yy = y(marca)
            drawLine(rejilla, Offset(0f, yy), Offset(anchoPlano, yy), strokeWidth = 1.dp.toPx())
            val medida = medidas.getOrNull(i) ?: return@forEachIndexed
            drawText(medida, topLeft = Offset(size.width - medida.size.width, yy - medida.size.height / 2f))
        }

        // Las referencias, encima de la rejilla y debajo de las líneas: se leen sin tapar nada.
        referencias.forEach { valor ->
            val yy = y(valor)
            drawLine(referencia, Offset(0f, yy), Offset(anchoPlano, yy), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        }

        clipRect(right = anchoPlano * progreso.value + 2.dp.toPx()) {
            lineas.forEach { linea -> dibujarLinea(linea, ::x, ::y, abajo) }
        }

        val elegido = seleccion?.takeIf { it in posiciones.indices }
        if (elegido != null) {
            val xx = x(elegido)
            drawLine(guia.copy(alpha = 0.6f), Offset(xx, arriba), Offset(xx, abajo), strokeWidth = 1.dp.toPx())
            lineas.forEach { l -> l.valores.getOrNull(elegido)?.let { punto(Offset(xx, y(it)), l.color, fondo) } }
        } else if (progreso.value >= 1f) {
            val ultimo = posiciones.lastIndex
            lineas.firstOrNull()?.valores?.getOrNull(ultimo)?.let { punto(Offset(x(ultimo), y(it)), lineas.first().color, fondo) }
        }
    }
}

private fun DrawScope.dibujarLinea(linea: Linea, x: (Int) -> Float, y: (Long) -> Float, abajo: Float) {
    if (linea.valores.isEmpty()) return
    val camino = curva(linea.valores.indices.map { Offset(x(it), y(linea.valores[it])) })
    if (linea.conArea && linea.valores.size > 1) {
        val area = Path().apply {
            addPath(camino)
            lineTo(x(linea.valores.lastIndex), abajo)
            lineTo(x(0), abajo)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(linea.color.copy(alpha = 0.22f), linea.color.copy(alpha = 0f)), endY = abajo))
    }
    drawPath(
        camino,
        linea.color,
        style = Stroke(
            width = 2.25.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (linea.discontinua) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null,
        ),
    )
}

/**
 * Un camino suave por [puntos]: cada tramo es una curva que pasa por el punto medio entre dos días y se apoya en el día,
 * así que la línea no se sale nunca por encima ni por debajo de lo que de verdad hubo.
 */
internal fun curva(puntos: List<Offset>): Path {
    val camino = Path()
    if (puntos.isEmpty()) return camino
    camino.moveTo(puntos[0].x, puntos[0].y)
    if (puntos.size < 3) {
        puntos.drop(1).forEach { camino.lineTo(it.x, it.y) }
        return camino
    }
    for (i in 1 until puntos.lastIndex) {
        val medio = Offset((puntos[i].x + puntos[i + 1].x) / 2f, (puntos[i].y + puntos[i + 1].y) / 2f)
        camino.quadraticTo(puntos[i].x, puntos[i].y, medio.x, medio.y)
    }
    camino.lineTo(puntos.last().x, puntos.last().y)
    return camino
}

private fun DrawScope.punto(centro: Offset, color: Color, fondo: Color) {
    drawCircle(color.copy(alpha = 0.22f), radius = 10.dp.toPx(), center = centro)
    drawCircle(fondo, radius = 5.5.dp.toPx(), center = centro)
    drawCircle(color, radius = 4.dp.toPx(), center = centro)
}

private fun elegir(x: Float, anchoTotal: Float, margen: Float, posiciones: List<Float>, alSeleccionar: (Int) -> Unit) {
    if (posiciones.isEmpty()) return
    val plano = (anchoTotal - margen).coerceAtLeast(1f)
    alSeleccionar(Escalas.masCercano(posiciones, (x / plano).coerceIn(0f, 1f)))
}
