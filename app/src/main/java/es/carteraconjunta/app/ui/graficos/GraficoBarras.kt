package es.carteraconjunta.app.ui.graficos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.core.Dinero
import java.time.YearMonth

/**
 * Lo que entra y lo que sale cada mes: dos barras redondas por mes, en menta lo que entra y en el color de la vista lo que
 * sale. Tocar un mes lo elige ([alSeleccionar]); el
 * elegido se ve entero y el resto, más suave. [colores] son los de las dos series cuando comparan otra cosa.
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
    val (colorIngresos, colorGastos) = colores ?: (c.cartera to c.acento)
    val escala = remember(ingresos, gastos) { Escalas.de(ingresos + gastos, objetivo = 3, desdeCero = true) }
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val estiloElegido = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    // Los textos de los ejes se miden una vez, no en cada fotograma.
    val etiquetas = remember(escala, estilo) { escala.marcas.map { medidor.measure(Formato.compacto(Dinero(it)), estilo) } }
    val nombres = remember(meses, estilo) { meses.map { medidor.measure(Formato.mesCorto(it), estilo) } }
    val nombresElegidos = remember(meses, estiloElegido) { meses.map { medidor.measure(Formato.mesCorto(it), estiloElegido) } }
    val borde = with(LocalDensity.current) { Espacio.margen.toPx() }
    val margenEje = remember(etiquetas, borde) { (etiquetas.maxOfOrNull { it.size.width } ?: 0) + borde }
    val rejilla = Conjunta.colores.trazo
    val papel = colorTarjeta()
    val progreso = remember(ingresos, gastos) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val elegir by rememberUpdatedState(alSeleccionar)

    Canvas(
        modifier
            .fillMaxWidth()
            .aSangre()
            .height(altura)
            .clearAndSetSemantics { contentDescription = descripcion }
            .pointerInput(meses, margenEje) {
                detectTapGestures { o ->
                    val izquierda = borde - 6.dp.toPx()
                    val ancho = (size.width - izquierda - margenEje - 8.dp.toPx()) / meses.size.coerceAtLeast(1)
                    val i = ((o.x - izquierda) / ancho).toInt()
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
        val izquierda = borde - 6.dp.toPx()
        val hueco = (plano - izquierda) / meses.size
        fun y(v: Long) = arriba + (1f - escala.fraccion(v)) * (abajo - arriba)

        escala.marcas.forEachIndexed { i, marca ->
            drawLine(rejilla, Offset(0f, y(marca)), Offset(plano, y(marca)), strokeWidth = 1.dp.toPx())
            val m = etiquetas[i]
            // La del cero va encima del eje, para que la raya no la tache.
            drawText(m, topLeft = Offset(size.width - borde - m.size.width, if (marca == 0L) y(marca) - m.size.height - 1.dp.toPx() else y(marca) - m.size.height / 2f))
        }

        val ancha = (hueco * 0.36f).coerceAtMost(14.dp.toPx())
        val aire = (hueco * 0.08f).coerceAtMost(4.dp.toPx())
        val cero = y(0)
        // Si los nombres de los meses no caben todos, se escribe uno de cada dos (siempre el último).
        val anchoNombre = nombres.maxOf { it.size.width }
        val salto = if (anchoNombre > hueco * 0.95f) 2 else 1
        meses.indices.forEach { i ->
            val centro = izquierda + hueco * i + hueco / 2f
            val suave = seleccion != null && seleccion != i
            // Cada mes crece un poco después del anterior: la animación se lee de izquierda a derecha.
            val suyo = ((progreso.value * 1.4f) - i * 0.4f / meses.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            fun Color.suavizado() = if (suave) lerp(papel, this, 0.4f) else this
            barra(centro - ancha - aire / 2, ancha, cero, y(ingresos[i]), suyo, colorIngresos.suavizado())
            barra(centro + aire / 2, ancha, cero, y(gastos[i]), suyo, colorGastos.suavizado())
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

/** Una barra de puntas redondas que crece desde el cero. */
private fun DrawScope.barra(x: Float, ancho: Float, cero: Float, tope: Float, progreso: Float, color: Color) {
    val alto = (cero - tope) * progreso
    if (alto <= 0.5f) return
    // Por poco que sea, se ve un punto.
    val visto = alto.coerceAtLeast(ancho)
    drawRoundRect(color, Offset(x, cero - visto), Size(ancho, visto), CornerRadius(ancho / 2))
}

/** Leyenda de dos colores para [BarrasMensuales]; con [colores], los mismos que se le pasen a las barras. */
@Composable
fun LeyendaIngresosGastos(ingresos: String, gastos: String, colores: Pair<Color, Color>? = null) {
    val c = Conjunta.colores
    val (colorIngresos, colorGastos) = colores ?: (c.cartera to c.acento)
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalAlignment = Alignment.CenterVertically) {
        listOf(ingresos to colorIngresos, gastos to colorGastos).forEach { (texto, color) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(5.dp)).background(color))
                Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
