package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio

/**
 * Estado vacío: una ilustración sencilla (un gráfico dibujado con los colores del tema, o un icono), un título, un
 * texto y, si hay, la acción que lo resuelve.
 */
@Composable
fun EstadoVacio(
    titulo: String,
    texto: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    accion: Pair<String, () -> Unit>? = null,
    compacto: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = if (compacto) Espacio.s else Espacio.xl, horizontal = Espacio.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Ilustracion(if (compacto) 72.dp else 112.dp, icono)
        Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        accion?.let { (etiqueta, alPulsar) -> FilledTonalButton(onClick = alPulsar) { Text(etiqueta) } }
    }
}

/** Círculo suave con tres barras y una línea que sube; con [icono], el icono en su lugar. Decorativa. */
@Composable
private fun Ilustracion(tamano: Dp, @DrawableRes icono: Int?) {
    val primario = MaterialTheme.colorScheme.primary
    val fondo = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (esOscuro()) 0.45f else 0.7f)
    val acento = Conjunta.colores.estimado
    Box(Modifier.size(tamano), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(tamano)) {
            drawCircle(fondo)
            if (icono == null) {
                val ancho = size.width * 0.12f
                val base = size.height * 0.70f
                listOf(0.22f to 0.30f, 0.44f to 0.45f, 0.66f to 0.62f).forEachIndexed { i, (x, alto) ->
                    drawRoundRect(
                        color = primario.copy(alpha = 0.45f + 0.2f * i),
                        topLeft = Offset(size.width * x, base - size.height * alto * 0.7f),
                        size = Size(ancho, size.height * alto * 0.7f),
                        cornerRadius = CornerRadius(ancho / 3),
                    )
                }
                val linea = Path().apply {
                    moveTo(size.width * 0.20f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.40f)
                    lineTo(size.width * 0.58f, size.height * 0.46f)
                    lineTo(size.width * 0.80f, size.height * 0.26f)
                }
                drawPath(linea, acento, style = Stroke(width = size.width * 0.035f, cap = StrokeCap.Round))
                drawCircle(acento, radius = size.width * 0.045f, center = Offset(size.width * 0.80f, size.height * 0.26f))
            }
        }
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, tint = primario, modifier = Modifier.size(tamano * 0.42f))
        }
    }
}
