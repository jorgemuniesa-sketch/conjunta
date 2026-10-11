package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
 * Estado vacío: una ilustración sencilla (los dos aros de la marca, o un icono en su baldosa), un título, un texto que
 * dice qué hacer y, si hay, la acción que lo resuelve. Nunca un «no hay datos» a secas.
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
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Ilustracion(if (compacto) 56.dp else 88.dp, icono)
        Text(
            titulo,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = Espacio.xs),
        )
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        accion?.let { (etiqueta, alPulsar) ->
            FilledTonalButton(onClick = alPulsar, modifier = Modifier.padding(top = Espacio.s).heightIn(min = 48.dp)) { Text(etiqueta) }
        }
    }
}

/**
 * Sin [icono], los dos aros que se cruzan (lo de cada uno y lo de los dos) con una línea que sube, sobre un disco muy
 * suave; con él, el icono en su baldosa. Decorativa.
 */
@Composable
private fun Ilustracion(tamano: Dp, @DrawableRes icono: Int?) {
    val primario = MaterialTheme.colorScheme.primary
    val fondo = primario.copy(alpha = if (esOscuro()) 0.14f else 0.08f)
    val acento = Conjunta.colores.serie(2)
    Box(Modifier.size(tamano), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(tamano)) {
            drawRoundRect(fondo, cornerRadius = CornerRadius(size.width * 0.32f))
            if (icono == null) {
                val radio = size.width * 0.17f
                val grosor = size.width * 0.045f
                drawCircle(primario, radius = radio, center = Offset(size.width * 0.42f, size.height * 0.5f), style = Stroke(grosor))
                drawCircle(primario.copy(alpha = 0.55f), radius = radio, center = Offset(size.width * 0.58f, size.height * 0.5f), style = Stroke(grosor))
                val linea = Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.78f)
                    lineTo(size.width * 0.42f, size.height * 0.72f)
                    lineTo(size.width * 0.56f, size.height * 0.75f)
                    lineTo(size.width * 0.76f, size.height * 0.66f)
                }
                drawPath(linea, acento, style = Stroke(width = size.width * 0.03f, cap = StrokeCap.Round))
            }
        }
        if (icono != null) {
            Icon(painterResource(icono), contentDescription = null, tint = primario, modifier = Modifier.size(tamano * 0.44f))
        }
    }
}
