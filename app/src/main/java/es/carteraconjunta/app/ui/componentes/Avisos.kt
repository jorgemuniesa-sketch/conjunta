package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento

/*
 * Los avisos que se quedan en la pantalla (ver *Estados vacíos y de carga* en docs/DISENO.md): un permiso que caduca,
 * una lectura que falla, un saldo que no cuadra. A diferencia del AvisoBreve, no flotan ni se van solos: están donde
 * pasa lo que dicen, hasta que deja de pasar.
 */

/** Lo grave que es un [BandaAviso]: pide atención (ámbar), es un problema (rojo) o solo informa (tinta). */
enum class Gravedad { ATENCION, NEGATIVO, INFORMACION }

/**
 * Un aviso en su banda: el icono en el color de su [gravedad], el [titulo] en ese mismo color (si lo hay) y el [texto]
 * en tinta, que dice qué pasa y cómo se arregla; con [accion], el botón que lo arregla. El fondo es la versión suave del
 * color, así que nunca depende solo de él: lo dicen el icono y las palabras. Se lee entero de una vez.
 */
@Composable
fun BandaAviso(
    texto: String,
    modifier: Modifier = Modifier,
    titulo: String? = null,
    gravedad: Gravedad = Gravedad.ATENCION,
    @DrawableRes icono: Int = if (gravedad == Gravedad.INFORMACION) R.drawable.ic_info else R.drawable.ic_error_circulo,
    accion: Pair<String, () -> Unit>? = null,
) {
    val c = Conjunta.colores
    val (color, fondo) = when (gravedad) {
        Gravedad.ATENCION -> c.atencion to c.atencionSuave
        Gravedad.NEGATIVO -> c.negativo to c.negativoSuave
        Gravedad.INFORMACION -> MaterialTheme.colorScheme.onSurfaceVariant to colorBaldosa()
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(fondo)
            .padding(start = Espacio.m, end = Espacio.m, top = Espacio.m, bottom = if (accion == null) Espacio.m else Espacio.xs),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(
                painterResource(icono),
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .alineadoConPrimeraLinea(if (titulo != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall, 18.dp)
                    .size(18.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (titulo != null) {
                    Text(
                        titulo,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = color,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        accion?.let { (etiqueta, alPulsar) ->
            TextButton(
                onClick = alPulsar,
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = if (gravedad == Gravedad.INFORMACION) MaterialTheme.colorScheme.primary else color),
            ) { Text(etiqueta, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * Lo que se está haciendo ahora (leer el banco, esperar a tener red) en una pastilla discreta: un punto que late si se
 * está haciendo, quieto si se espera, y la frase. Es el «indicador de actualizar» de docs/DISENO.md: lo único que se
 * mueve solo además del brillo de los esqueletos.
 */
@Composable
fun PastillaEnCurso(texto: String, modifier: Modifier = Modifier, activo: Boolean = true) {
    Row(
        modifier.clip(CircleShape).background(colorBaldosa()).heightIn(min = 32.dp).padding(horizontal = Espacio.m, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        PuntoQueLate(if (activo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, activo)
        Text(texto, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PuntoQueLate(color: Color, activo: Boolean) {
    val quieto = !activo || animacionesReducidas()
    val alfa = if (quieto) {
        1f
    } else {
        rememberInfiniteTransition(label = "en-curso").animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(LATIDO_MS, easing = Movimiento.Estandar), RepeatMode.Reverse),
            label = "latido",
        ).value
    }
    Box(Modifier.size(8.dp).clip(CircleShape).background(color.copy(alpha = alfa)))
}

private const val LATIDO_MS = 700
