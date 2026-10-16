package es.carteraconjunta.app.ui.graficos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.core.Dinero
import java.time.YearMonth

/** Una fila de [BarrasDivergentes]: [valor] en céntimos decide el lado y el largo; [texto] es lo que se lee. */
@Immutable
data class FilaDivergente(val etiqueta: String, val valor: Long, val texto: String)

/**
 * Barras horizontales que salen de un eje central: a la derecha y en verde lo que gana, a la izquierda y en coral lo
 * que pierde. Cada fila lleva su nombre y su cifra con signo, así que no depende solo del color.
 */
@Composable
fun BarrasDivergentes(filas: List<FilaDivergente>, modifier: Modifier = Modifier) {
    val fracciones = remember(filas) { Escalas.divergentes(filas.map { it.valor }) }
    val c = Conjunta.colores
    val eje = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        filas.forEachIndexed { i, fila ->
            val objetivo = fracciones[i]
            val animada by animateFloatAsState(objetivo, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada), label = "barra")
            val color = if (fila.valor >= 0) c.positivo else c.negativo
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(fila.etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(fila.texto, style = MaterialTheme.typography.labelLarge, color = color)
                }
                Row(Modifier.fillMaxWidth().height(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                        if (animada < 0f) Barra(-animada, color, haciaLaDerecha = false)
                    }
                    Box(Modifier.width(2.dp).fillMaxHeight().background(eje))
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (animada > 0f) Barra(animada, color, haciaLaDerecha = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun Barra(fraccion: Float, color: Color, haciaLaDerecha: Boolean) {
    val radio = 7.dp
    val forma = if (haciaLaDerecha) {
        androidx.compose.foundation.shape.RoundedCornerShape(topEnd = radio, bottomEnd = radio)
    } else {
        androidx.compose.foundation.shape.RoundedCornerShape(topStart = radio, bottomStart = radio)
    }
    Box(Modifier.fillMaxWidth(fraccion.coerceIn(0.02f, 1f)).fillMaxHeight().clip(forma).background(color))
}

/**
 * Barras agrupadas por mes: ingresos (verde) y gastos (coral) de cada mes, con rejilla y meses debajo. Tocar un mes lo
 * elige ([alSeleccionar]); el mes elegido se ve entero y el resto, más suave. Con [colores], las dos series se pintan
 * con ellos en vez de con el verde y el coral: para comparar dos cosas que no son ganar y perder.
 */
@Composable
fun BarrasMensuales(
    meses: List<YearMonth>,
    ingresos: List<Long>,
    gastos: List<Long>,
    seleccion: Int?,
    alSeleccionar: (Int) -> Unit,
    descripcion: String,
    modifier: Modifier = Modifier,
    altura: Dp = 180.dp,
    colores: Pair<Color, Color>? = null,
) {
    val c = Conjunta.colores
    val (colorIngresos, colorGastos) = colores ?: (c.positivo to c.negativo)
    val escala = remember(ingresos, gastos) { Escalas.de(ingresos + gastos, objetivo = 3, desdeCero = true) }
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val estiloElegido = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    // Los textos de los ejes se miden una vez, no en cada fotograma.
    val etiquetas = remember(escala, estilo) { escala.marcas.map { medidor.measure(Formato.compacto(Dinero(it)), estilo) } }
    val nombres = remember(meses, estilo) { meses.map { medidor.measure(Formato.mesCorto(it), estilo) } }
    val nombresElegidos = remember(meses, estiloElegido) { meses.map { medidor.measure(Formato.mesCorto(it), estiloElegido) } }
    val margenEje = remember(etiquetas) { (etiquetas.maxOfOrNull { it.size.width } ?: 0).toFloat() }
    val rejilla = Conjunta.colores.trazo
    val progreso = remember(ingresos, gastos) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val elegir by rememberUpdatedState(alSeleccionar)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(altura)
            .clearAndSetSemantics { contentDescription = descripcion }
            .pointerInput(meses, margenEje) {
                detectTapGestures { o ->
                    val margen = margenEje + 8.dp.toPx()
                    val ancho = (size.width - margen) / meses.size.coerceAtLeast(1)
                    val i = (o.x / ancho).toInt()
                    if (i in meses.indices) elegir(i)
                }
            },
    ) {
        if (meses.isEmpty()) return@Canvas
        val margen = margenEje + 8.dp.toPx()
        val altoMes = (nombres.maxOfOrNull { it.size.height } ?: 0) + 6.dp.toPx()
        val arriba = 6.dp.toPx()
        val abajo = size.height - altoMes
        val plano = size.width - margen
        val hueco = plano / meses.size
        fun y(v: Long) = arriba + (1f - escala.fraccion(v)) * (abajo - arriba)

        escala.marcas.forEachIndexed { i, marca ->
            drawLine(rejilla, Offset(0f, y(marca)), Offset(plano, y(marca)), strokeWidth = 1.dp.toPx())
            val m = etiquetas[i]
            drawText(m, topLeft = Offset(size.width - m.size.width, y(marca) - m.size.height / 2f))
        }

        val anchoBarra = (hueco * 0.32f).coerceAtMost(14.dp.toPx())
        val cero = y(0)
        // Si los nombres de los meses no caben todos, se escribe uno de cada dos (siempre el último).
        val anchoNombre = nombres.maxOf { it.size.width }
        val salto = if (anchoNombre > hueco * 0.95f) 2 else 1
        meses.indices.forEach { i ->
            val centro = hueco * i + hueco / 2f
            val suave = seleccion != null && seleccion != i
            // Cada mes crece un poco después del anterior: la animación se lee de izquierda a derecha.
            val suyo = ((progreso.value * 1.4f) - i * 0.4f / meses.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            barra(centro - anchoBarra - 1.5.dp.toPx(), anchoBarra, cero, y(ingresos[i]), suyo, colorIngresos.copy(alpha = if (suave) 0.3f else 1f))
            barra(centro + 1.5.dp.toPx(), anchoBarra, cero, y(gastos[i]), suyo, colorGastos.copy(alpha = if (suave) 0.3f else 1f))
            if (i == seleccion || (meses.lastIndex - i) % salto == 0 && !pegadoAlElegido(i, seleccion, salto)) {
                val m = if (i == seleccion) nombresElegidos[i] else nombres[i]
                drawText(m, topLeft = Offset(centro - m.size.width / 2f, size.height - m.size.height))
            }
        }
    }
}

/**
 * Si solo se escribe uno de cada [salto] meses y el elegido no es de esos, el elegido se escribe igual y sus dos vecinos
 * no: si no, «jun jul ago» salían pegados, sin hueco entre ellos.
 */
internal fun pegadoAlElegido(i: Int, seleccion: Int?, salto: Int): Boolean =
    salto > 1 && seleccion != null && kotlin.math.abs(i - seleccion) == 1

private fun androidx.compose.ui.graphics.drawscope.DrawScope.barra(x: Float, ancho: Float, cero: Float, tope: Float, progreso: Float, color: Color) {
    val alto = (cero - tope) * progreso
    if (alto <= 0.5f) return
    val radio = CornerRadius(ancho / 2f)
    val camino = Path().apply {
        addRoundRect(
            RoundRect(
                left = x, top = cero - alto, right = x + ancho, bottom = cero,
                topLeftCornerRadius = radio, topRightCornerRadius = radio,
                bottomLeftCornerRadius = CornerRadius.Zero, bottomRightCornerRadius = CornerRadius.Zero,
            ),
        )
    }
    drawPath(camino, color)
}

/** Leyenda de dos colores para [BarrasMensuales]; con [colores], los mismos que se le pasen a las barras. */
@Composable
fun LeyendaIngresosGastos(ingresos: String, gastos: String, colores: Pair<Color, Color>? = null) {
    val c = Conjunta.colores
    val (colorIngresos, colorGastos) = colores ?: (c.positivo to c.negativo)
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalAlignment = Alignment.CenterVertically) {
        listOf(ingresos to colorIngresos, gastos to colorGastos).forEach { (texto, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.width(10.dp).height(10.dp)) { drawRoundRect(color, size = Size(size.width, size.height), cornerRadius = CornerRadius(3.dp.toPx())) }
                Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
