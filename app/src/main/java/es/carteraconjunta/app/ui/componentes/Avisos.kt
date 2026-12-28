package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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

/** Lo grave que es un [BandaAviso]: espera algo de vosotros (rosa), es un problema (rojo) o solo informa (gris). */
enum class Gravedad { ATENCION, NEGATIVO, INFORMACION }

/**
 * Un aviso en su propia tarjeta, del color suave de su [gravedad]: el [titulo] (si lo hay) en el color de su [gravedad] y el [texto] en tinta, que
 * dice qué pasa y cómo se arregla; con [accion], el botón que lo arregla. El fondo es la versión suave del color, así que
 * nunca depende solo de él. Se lee entero de una vez.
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
        Gravedad.INFORMACION -> MaterialTheme.colorScheme.onSurfaceVariant to colorDePieza()
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(fondo)
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.l, bottom = if (accion == null) Espacio.l else 6.dp),
    ) {
        Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                painterResource(icono),
                contentDescription = null,
                tint = color,
                modifier = Modifier
                    .alineadoConPrimeraLinea(if (titulo != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, 20.dp)
                    .size(20.dp),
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
                if (texto.isNotEmpty()) Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        accion?.let { (etiqueta, alPulsar) ->
            BotonTexto(
                onClick = alPulsar,
                // Empieza donde el texto del aviso: es su continuación.
                modifier = Modifier.padding(start = 22.dp).heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = if (gravedad == Gravedad.INFORMACION) MaterialTheme.colorScheme.primary else color),
            ) { Text(etiqueta, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/**
 * Algo que espera una decisión vuestra, en una tarjeta que se toca entera: el [titulo] y lo que hay que saber en [detalle]. Se va cuando está resuelto.
 */
@Composable
fun BandaPendiente(titulo: String, detalle: String?, modifier: Modifier = Modifier, alTocar: () -> Unit) {
    val c = Conjunta.colores
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(c.atencionSuave)
            .clickable(role = Role.Button, onClick = alTocar)
            .heightIn(min = 60.dp)
            .padding(horizontal = Espacio.margen, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.atencion)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
        }
        Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = null, tint = c.atencion, modifier = Modifier.size(20.dp))
    }
}

/**
 * Lo que se está haciendo ahora (leer el banco, esperar a tener red) en una línea discreta: un punto que late si se
 * está haciendo, quieto si se espera, y la frase. Es el «indicador de actualizar» de docs/DISENO.md: lo único que se
 * mueve solo además del brillo de los esqueletos.
 */
@Composable
fun PastillaEnCurso(texto: String, modifier: Modifier = Modifier, activo: Boolean = true) {
    Row(
        modifier.heightIn(min = 32.dp).padding(vertical = 6.dp),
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
