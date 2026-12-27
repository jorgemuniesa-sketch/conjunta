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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.enPantalla

/**
 * De qué está hecho un total: su cifra ([tituloCentro] y [valorCentro]), una tira de borde a borde partida en proporción y,
 * debajo, una fila por porción con su importe y su tanto por ciento. En una tira se comparan largos, que se ven mejor que
 * los ángulos de una rosquilla, y caben los nombres. Tocar una porción o su fila la resalta; volver a tocarla la suelta.
 * Sin [conImportes] las filas dicen solo qué parte es cada porción. Con [acciones], las filas con la suya abren algo al
 * tocarlas (las categorías de los gastos, sus movimientos): para el lector de pantalla son botones con esa acción.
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
    iconos: List<Int>? = null,
    conImportes: Boolean = true,
    acciones: List<String?>? = null,
) {
    val progreso = remember(porciones) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val alElegir by rememberUpdatedState(alSeleccionar)
    val seleccionActual by rememberUpdatedState(seleccion)
    val elegida = seleccion?.let { porciones.getOrNull(it) }
    val papel = MaterialTheme.colorScheme.background

    Column(modifier.fillMaxWidth()) {
        Column(Modifier.padding(bottom = Espacio.m), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(elegida?.etiqueta ?: tituloCentro, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextoImporte(elegida?.let { Formato.porcentaje(it.porcentaje) } ?: valorCentro, estilo = MaterialTheme.typography.displaySmall)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .aSangre()
                .height(40.dp)
                .clearAndSetSemantics { contentDescription = descripcion }
                .pointerInput(porciones) {
                    detectTapGestures { o ->
                        val x = o.x / size.width
                        var acumulado = 0f
                        val i = porciones.indexOfFirst { p -> acumulado += p.fraccion; x <= acumulado }
                        if (i >= 0) alElegir(if (seleccionActual == i) null else i)
                    }
                },
        ) {
            val filo = if (porciones.size > 1) 2.dp.toPx() else 0f
            var x = 0f
            porciones.forEachIndexed { i, p ->
                val ancho = p.fraccion * size.width * progreso.value
                val alfa = if (seleccion == null || i == seleccion) 1f else 0.3f
                drawRect(colores[i % colores.size].copy(alpha = alfa), Offset(x, 0f), Size(ancho, size.height))
                x += ancho
                // El filo, del papel, encima del final de cada porción: una muy pequeña no desaparece por él.
                if (i < porciones.lastIndex && ancho > filo) drawRect(papel, Offset(x - filo, 0f), Size(filo, size.height))
            }
        }
        porciones.forEachIndexed { i, p ->
            FilaLeyenda(p, colores[i % colores.size], iconos?.getOrNull(i), seleccion == i, conImportes, acciones?.getOrNull(i)) {
                alSeleccionar(if (seleccion == i) null else i)
            }
        }
    }
}

/**
 * Una porción: la muestra de su color, el icono si lo tiene, el nombre con su tanto por ciento y, a la derecha, el importe
 * (sin [conImporte], el tanto por ciento). Toca para resaltarla o, con [accion], para abrir lo suyo: entonces es un botón
 * con esa acción y no se anuncia como marcada o sin marcar.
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
    val trazo = Conjunta.colores.trazo
    Row(
        Modifier
            .fillMaxWidth()
            .aSangre()
            .background(if (elegida) colorBaldosa() else Color.Transparent)
            .drawBehind { drawRect(trazo, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .then(
                if (accion != null) {
                    Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar)
                } else {
                    Modifier.selectable(selected = elegida, onClick = alTocar, role = Role.Button)
                },
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = Espacio.margen, vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Box(Modifier.size(12.dp, 24.dp).background(color))
        if (icono != null) Icon(painterResource(icono), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(p.etiqueta, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (conImporte) Text(Formato.porcentaje(p.porcentaje), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(if (conImporte) p.importe.enPantalla() else Formato.porcentaje(p.porcentaje), style = MaterialTheme.typography.titleSmall)
    }
}
