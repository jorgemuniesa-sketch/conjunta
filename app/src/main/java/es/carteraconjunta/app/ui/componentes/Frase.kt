package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio

/*
 * Cómo habla la app: una frase que dice lo que pasa y, debajo, un libro de cuentas. La frase va en letra ceñida, con lo
 * que importa en negrita; las filas del libro, sobre líneas finas, con todos los importes en la misma columna.
 */

/** [texto] con lo que va entre `**` en negrita. Para lectores de pantalla y pruebas, el texto sin los asteriscos. */
fun conNegritas(texto: String): AnnotatedString = buildAnnotatedString {
    texto.split("**").forEachIndexed { i, trozo ->
        if (i % 2 == 0) append(trozo) else withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(trozo) }
    }
}

/** La frase que abre una pantalla, con lo que importa entre `**`. Se anuncia como encabezado: es de lo que va lo de debajo. */
@Composable
fun Frase(texto: String, modifier: Modifier = Modifier, estilo: TextStyle = MaterialTheme.typography.headlineLarge) {
    Text(remember(texto) { conNegritas(texto) }, modifier.fillMaxWidth().semantics { heading() }, style = estilo, color = MaterialTheme.colorScheme.onSurface)
}

/** El ancho de la columna de los importes: la misma en toda la app, para que se lea de arriba abajo. */
internal val COLUMNA_IMPORTES = 128.dp

/**
 * Las filas de una sección, de borde a borde, con la línea vertical que separa la columna de los importes, como en un
 * libro de cuentas. Va dentro de una [Tarjeta] sin relleno, debajo de su [CabeceraSeccion].
 */
@Composable
fun Libro(modifier: Modifier = Modifier, columna: Boolean = true, filas: @Composable ColumnScope.() -> Unit) {
    val trazo = Conjunta.colores.trazo
    Column(
        modifier.fillMaxWidth().then(
            if (!columna) Modifier else Modifier.drawBehind {
                val x = size.width - (COLUMNA_IMPORTES + Espacio.margen).toPx()
                drawRect(trazo, Offset(x, 0f), Size(1.dp.toPx(), size.height))
            },
        ),
        content = filas,
    )
}

/**
 * Una fila del libro: el [titulo], su [detalle] en gris debajo y, en la columna de la derecha, el [importe] y lo que lo
 * acompaña ([nota]). [icono] va delante, en su sitio; [debajo], una barra o lo que haga falta, bajo el detalle. Con
 * [alTocar] es un botón que hace [accion].
 */
@Composable
fun FilaLibro(
    titulo: String,
    importe: String?,
    modifier: Modifier = Modifier,
    detalle: String? = null,
    nota: String? = null,
    colorDetalle: Color = Color.Unspecified,
    colorNota: Color = Color.Unspecified,
    apagado: Boolean = false,
    total: Boolean = false,
    icono: (@Composable () -> Unit)? = null,
    debajo: (@Composable () -> Unit)? = null,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
) {
    val trazo = Conjunta.colores.trazo
    val raya = Conjunta.colores.raya
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .drawBehind {
                drawRect(trazo, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
                // Un total va debajo de su raya, como al sumar en papel.
                if (total) drawRect(raya, Offset(0f, -1.dp.toPx()), Size(size.width, 1.5.dp.toPx()))
            }
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = Espacio.margen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icono != null) {
            icono()
            androidx.compose.foundation.layout.Spacer(Modifier.padding(end = 10.dp))
        }
        Column(Modifier.weight(1f).heightIn(min = 56.dp).padding(vertical = 9.dp).padding(end = Espacio.m), verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
            Text(
                titulo,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (total) FontWeight.SemiBold else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = colorDetalle.takeOrElse { gris }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            debajo?.invoke()
        }
        if (importe != null || nota != null) {
            Column(Modifier.widthIn(min = COLUMNA_IMPORTES - 12.dp).fillMaxHeight(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                if (importe != null) ImporteDeFila(importe, apagado, total)
                if (nota != null) {
                    Text(nota, style = MaterialTheme.typography.bodySmall, color = colorNota.takeOrElse { gris }, fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null, textAlign = TextAlign.End, maxLines = 1)
                }
            }
        }
    }
}

/** El importe de una fila: los euros en seminegrita y los céntimos en gris, para leer la columna de un vistazo. */
@Composable
fun ImporteDeFila(importe: String, apagado: Boolean = false, total: Boolean = false, color: Color = Color.Unspecified) {
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val tinta = color.takeOrElse { if (apagado) gris else LocalContentColor.current }
    Text(
        remember(importe, tinta, gris, apagado) {
            buildAnnotatedString {
                val corte = importe.lastIndexOf(',').takeIf { it > 0 && importe.getOrNull(it + 1)?.isDigit() == true }
                val peso = if (apagado) FontWeight.Normal else if (total) FontWeight.Bold else FontWeight.SemiBold
                withStyle(SpanStyle(fontWeight = peso, color = tinta)) { append(if (corte == null) importe else importe.substring(0, corte)) }
                if (corte != null) withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = gris)) { append(importe.substring(corte)) }
            }
        },
        style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
    )
}

/** Una cifra de [Cifras]: qué es, cuánto y, si se toca, a dónde lleva. */
@Immutable
class Cifra(val etiqueta: String, val valor: String, val nota: String? = null, val color: Color = Color.Unspecified, val accion: String? = null, val alTocar: (() -> Unit)? = null)

/** Dos o tres cifras hermanas en columnas, de borde a borde, entre dos líneas finas. */
@Composable
fun Cifras(cifras: List<Cifra>, modifier: Modifier = Modifier) {
    val trazo = Conjunta.colores.trazo
    Row(
        modifier.fillMaxWidth().aSangre().height(IntrinsicSize.Min).drawBehind {
            drawRect(trazo, size = Size(size.width, 1.dp.toPx()))
            drawRect(trazo, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        },
    ) {
        cifras.forEachIndexed { i, cifra ->
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .drawBehind { if (i > 0) drawRect(trazo, size = Size(1.dp.toPx(), size.height)) }
                    .then(if (cifra.alTocar != null) Modifier.clickable(onClickLabel = cifra.accion, role = Role.Button, onClick = cifra.alTocar) else Modifier)
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 56.dp)
                    // La primera empieza en el margen, como todo lo demás.
                    .padding(start = if (i == 0) Espacio.margen else 14.dp, end = 8.dp, top = 10.dp, bottom = 11.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(cifra.etiqueta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextoImporte(cifra.valor, estilo = MaterialTheme.typography.headlineSmall, color = cifra.color)
                if (cifra.nota != null) Text(cifra.nota, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
