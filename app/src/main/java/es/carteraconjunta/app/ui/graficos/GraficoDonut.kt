package es.carteraconjunta.app.ui.graficos

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.enPantalla
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Donut de reparto con el total (o la porción elegida) en el centro y la leyenda debajo. Tocar una porción o su fila la
 * resalta; volver a tocarla la suelta. Las porciones crecen en círculo al aparecer. Sin [conImportes] la leyenda dice
 * solo qué parte es cada porción: el importe de cada una ya lo dice otra tarjeta a la vista. Con [acciones], las filas
 * con la suya abren algo al tocarlas (las categorías de los gastos, sus movimientos): para el lector de pantalla son
 * botones con esa acción, no opciones que se marcan; las demás se marcan y se desmarcan.
 */
@Composable
fun GraficoDonut(
    porciones: List<Porcion>,
    colores: List<Color>,
    tituloCentro: String,
    valorCentro: String,
    descripcion: String,
    seleccion: Int?,
    alSeleccionar: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    tamano: Dp = 184.dp,
    iconos: List<Int>? = null,
    conImportes: Boolean = true,
    acciones: List<String?>? = null,
) {
    val progreso = remember(porciones) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val fondo = colorBaldosa()
    val alElegir by rememberUpdatedState(alSeleccionar)
    val seleccionActual by rememberUpdatedState(seleccion)
    val elegida = seleccion?.let { porciones.getOrNull(it) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier
                    .size(tamano)
                    .clearAndSetSemantics { contentDescription = descripcion }
                    .pointerInput(porciones) {
                        detectTapGestures { o ->
                            val centro = Offset(size.width / 2f, size.height / 2f)
                            val distancia = hypot(o.x - centro.x, o.y - centro.y)
                            if (distancia > size.width / 2f || distancia < size.width / 4f) return@detectTapGestures
                            var angulo = Math.toDegrees(atan2((o.y - centro.y).toDouble(), (o.x - centro.x).toDouble())).toFloat() + 90f
                            if (angulo < 0) angulo += 360f
                            var acumulado = 0f
                            val i = porciones.indexOfFirst { p -> acumulado += p.fraccion * 360f; angulo <= acumulado }
                            if (i >= 0) alElegir(if (seleccionActual == i) null else i)
                        }
                    },
            ) {
                val grosor = size.width * 0.11f
                val radio = size.width / 2f - grosor * 0.75f
                val esquina = Offset(center.x - radio, center.y - radio)
                val caja = Size(radio * 2, radio * 2)
                drawCircle(fondo, radius = radio, style = Stroke(grosor))
                val hueco = if (porciones.size > 1) 2.4f else 0f
                var inicio = -90f
                porciones.forEachIndexed { i, p ->
                    val barrido = p.fraccion * 360f * progreso.value
                    val ancho = if (i == seleccion) grosor * 1.4f else grosor
                    val alfa = if (seleccion == null || i == seleccion) 1f else 0.35f
                    if (barrido > hueco) {
                        drawArc(
                            color = colores[i % colores.size].copy(alpha = alfa),
                            startAngle = inicio + hueco / 2,
                            sweepAngle = barrido - hueco,
                            useCenter = false,
                            topLeft = esquina,
                            size = caja,
                            style = Stroke(ancho),
                        )
                    }
                    inicio += barrido
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.size(tamano * 0.56f), verticalArrangement = Arrangement.Center) {
                Text(
                    elegida?.etiqueta ?: tituloCentro,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextoImporte(
                    elegida?.let { Formato.porcentaje(it.porcentaje) } ?: valorCentro,
                    estilo = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            porciones.forEachIndexed { i, p ->
                FilaLeyenda(p, colores[i % colores.size], iconos?.getOrNull(i), seleccion == i, conImportes, acciones?.getOrNull(i)) {
                    alSeleccionar(if (seleccion == i) null else i)
                }
            }
        }
    }
}

/**
 * Fila de leyenda: marca de color (o icono), nombre, porcentaje e importe (sin [conImporte], solo el porcentaje). Toca
 * para resaltar en el donut o, con [accion], para abrir lo suyo: entonces es un botón con esa acción y no se anuncia
 * como marcada o sin marcar.
 */
@Composable
private fun FilaLeyenda(
    p: Porcion,
    color: Color,
    @DrawableRes icono: Int?,
    elegida: Boolean,
    conImporte: Boolean,
    accion: String?,
    alTocar: () -> Unit,
) {
    val fondo = if (elegida) colorBaldosa() else Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(fondo)
            .then(
                if (accion != null) {
                    Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar)
                } else {
                    Modifier.selectable(selected = elegida, onClick = alTocar, role = Role.Button)
                },
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = Espacio.s, vertical = Espacio.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        if (icono != null) IconoCirculo(icono, color, tamano = 32.dp) else Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(p.etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (conImporte) {
            Column(horizontalAlignment = Alignment.End) {
                Text(p.importe.enPantalla(), style = MaterialTheme.typography.labelLarge)
                Text(Formato.porcentaje(p.porcentaje), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Text(Formato.porcentaje(p.porcentaje), style = MaterialTheme.typography.labelLarge)
        }
    }
}
