package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.EstiloImporte
import es.carteraconjunta.app.ui.Movimiento

/*
 * Las filas, las cifras y las frases con las que se construye cada tarjeta.
 */

/** [texto] con lo que va entre `**` en negrita (y en [color], si se dice). Para lectores de pantalla y pruebas, el texto sin los asteriscos. */
fun conNegritas(texto: String, color: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    texto.split("**").forEachIndexed { i, trozo ->
        if (i % 2 == 0) append(trozo) else withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(trozo) }
    }
}

/**
 * Una frase que dice lo que pasa, con lo que importa entre `**`. Se anuncia como encabezado: es de lo que va lo de debajo.
 * [colorNegrita] es solo para lo que va en rojo en toda la app (una cuenta en negativo).
 */
@Composable
fun Frase(texto: String, modifier: Modifier = Modifier, estilo: TextStyle = MaterialTheme.typography.headlineLarge, colorNegrita: Color = Color.Unspecified) {
    Text(remember(texto, colorNegrita) { conNegritas(texto, colorNegrita) }, modifier.fillMaxWidth().semantics { heading() }, style = estilo)
}

/** Desde qué tamaño de letra dos columnas ya no caben una al lado de la otra, y van una encima de otra. Android llega a 2. */
internal const val LETRA_ENORME = 1.4f

/** Las filas de una tarjeta. Va dentro de una [Tarjeta] sin relleno, debajo de su [CabeceraSeccion]. */
@Composable
fun Libro(modifier: Modifier = Modifier, filas: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), content = filas)
}

/** Lo que separa la suma de una lista de lo que suma: una línea corta encima, sin llegar a los bordes. Las demás filas se separan con aire. */
@Composable
fun Modifier.filaDeTarjeta(total: Boolean = false): Modifier {
    if (!total) return this
    val trazo = Conjunta.colores.trazo
    return drawBehind {
        val margen = Espacio.margen.toPx()
        drawRect(trazo, Offset(margen, 0f), Size(size.width - 2 * margen, 1.5.dp.toPx()))
    }
}

/**
 * Una fila de una tarjeta: el [titulo], su [detalle] en gris debajo y, a la derecha, el [importe] y lo que lo
 * acompaña ([nota]). [icono] va delante, en su sitio; [debajo], una barra o lo que haga falta, bajo el detalle. Con
 * [alTocar] es un botón que hace [accion]. Si lo que hace es desplegar algo debajo, [desplegada] dice si lo está y pinta
 * junto al título la flecha que lo indica.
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
    colorImporte: Color = Color.Unspecified,
    desplegada: Boolean? = null,
) {
    // Con la letra enorme el nombre no cabe al lado del importe sin partirse a media palabra («Mercado|na»): el importe baja.
    if (importe != null && LocalDensity.current.fontScale > LETRA_ENORME) {
        FilaApilada(
            modifier
                .fillMaxWidth()
                .filaDeTarjeta(total)
                .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
                .semantics(mergeDescendants = true) {},
            icono,
            textos = {
                val gris = MaterialTheme.colorScheme.onSurfaceVariant
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(titulo, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, fontWeight = if (total) FontWeight.SemiBold else null)
                    if (desplegada != null) FlechaDesplegar(desplegada)
                }
                if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = colorDetalle.takeOrElse { gris })
                debajo?.invoke()
            },
        ) {
            ImporteDeFila(importe, apagado, total, colorImporte)
            if (nota != null) {
                Text(
                    nota,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorNota.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                    fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null,
                    textAlign = TextAlign.End,
                )
            }
        }
        return
    }
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .filaDeTarjeta(total)
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = Espacio.margen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icono != null) {
            icono()
            Spacer(Modifier.width(SEPARACION_ICONO))
        }
        Column(Modifier.weight(1f).heightIn(min = 60.dp).padding(vertical = 9.dp).padding(end = Espacio.m), verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    titulo,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (total) FontWeight.SemiBold else null,
                    // Con la letra grande cabe menos en cada línea: una más, para que el nombre no acabe en «…».
                    maxLines = if (LocalDensity.current.fontScale > 1.15f) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (desplegada != null) FlechaDesplegar(desplegada)
            }
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = colorDetalle.takeOrElse { gris }, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            debajo?.invoke()
        }
        if (importe != null || nota != null) {
            // El importe nunca se parte; lo de debajo baja de línea antes de comerse el nombre.
            Column(Modifier.fillMaxHeight().padding(vertical = 9.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                if (importe != null) ImporteDeFila(importe, apagado, total, colorImporte)
                if (nota != null) {
                    Text(nota, Modifier.widthIn(max = 132.dp), style = MaterialTheme.typography.bodySmall, color = colorNota.takeOrElse { gris }, fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null, textAlign = TextAlign.End, maxLines = 2)
                }
            }
        }
    }
}

/** Un [FilaLibro] con la letra enorme: el nombre a lo ancho y, debajo, a la derecha, las [cifras]. */
@Composable
private fun FilaApilada(modifier: Modifier, icono: (@Composable () -> Unit)?, textos: @Composable ColumnScope.() -> Unit, cifras: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(horizontal = Espacio.margen, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icono != null) {
                icono()
                Spacer(Modifier.width(SEPARACION_ICONO))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp), content = textos)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, content = cifras)
    }
}

/** La flecha de una fila que se despliega ahí mismo: abajo si está plegada y arriba si no. Decorativa: el estado lo dice la fila. */
@Composable
private fun FlechaDesplegar(desplegada: Boolean) {
    val giro by animateFloatAsState(if (desplegada) -90f else 90f, tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "desplegar")
    Icon(
        painterResource(R.drawable.ic_chevron_derecha),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp).size(16.dp).rotate(giro),
    )
}

/** El importe de una fila, en la letra de las cifras. [apagado], en gris: no cuenta o es lo de siempre. */
@Composable
fun ImporteDeFila(importe: String, apagado: Boolean = false, total: Boolean = false, color: Color = Color.Unspecified) {
    Text(
        importe,
        style = EstiloImporte,
        fontWeight = if (apagado) FontWeight.Medium else if (total) FontWeight.Bold else null,
        color = color.takeOrElse { if (apagado) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current },
        textAlign = TextAlign.End,
        maxLines = 1,
        softWrap = false,
    )
}

/** Una cifra de [Cifras]: qué es, cuánto y, si se toca, a dónde lleva. */
@Immutable
class Cifra(val etiqueta: String, val valor: String, val nota: String? = null, val color: Color = Color.Unspecified, val accion: String? = null, val alTocar: (() -> Unit)? = null)

/** Dos o tres cifras hermanas, cada una en su ficha. */
@Composable
fun Cifras(cifras: List<Cifra>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        cifras.forEach { cifra ->
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.medium)
                    .background(colorDePieza())
                    .then(if (cifra.alTocar != null) Modifier.clickable(onClickLabel = cifra.accion, role = Role.Button, onClick = cifra.alTocar) else Modifier)
                    .semantics(mergeDescendants = true) {}
                    .heightIn(min = 64.dp)
                    .padding(horizontal = if (cifras.size > 2) 11.dp else 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Con la letra grande se encoge lo justo para caber: nunca «Participaci…».
                TextoImporte(cifra.etiqueta, estilo = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextoImporte(cifra.valor, estilo = MaterialTheme.typography.headlineSmall, color = cifra.color)
                if (cifra.nota != null) Text(cifra.nota, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Una parte de una [Tira]: cómo se llama, cuánto es y qué parte del total (de 0 a 1). Con [color], el suyo; si no, el que le toque. */
@Immutable
class ParteDeTira(val nombre: String, val valor: String, val fraccion: Float, val color: Color = Color.Unspecified)

/**
 * De qué está hecho un total: un trozo redondo por parte, cada uno de su color y del ancho que le toca, y debajo sus nombres
 * con lo que es cada uno. Se lee entera de una vez.
 */
@Composable
fun Tira(partes: List<ParteDeTira>, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null, accion: String? = null) {
    if (partes.isEmpty()) return
    val c = Conjunta.colores
    val colores = partes.mapIndexed { i, parte -> parte.color.takeOrElse { c.serie(i) } }
    val fracciones = partes.map { it.fraccion }
    Column(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            GeometriaDeTira.trozos(fracciones, size.width, separacion = 4.dp.toPx(), minimo = 8.dp.toPx()).forEachIndexed { i, (x, ancho) ->
                drawRoundRect(colores[i], Offset(x, 0f), Size(ancho, size.height), CornerRadius(minOf(13.dp.toPx(), ancho / 2)))
            }
        }
        // Cuatro van en dos columnas: seguidas, la última se quedaba sola en su línea.
        val enDos = partes.size == 4
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(Espacio.s), maxItemsInEachRow = if (enDos) 2 else Int.MAX_VALUE) {
            partes.forEachIndexed { i, parte ->
                Column(if (enDos) Modifier.weight(1f) else Modifier) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(4.dp)).background(colores[i]))
                        Text(parte.nombre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(parte.valor, style = EstiloImporte, maxLines = 1)
                }
            }
        }
    }
}

/** Las cuentas de una [Tira]: dónde va cada trozo y dónde cabe su nombre. Son de píxeles, no de dinero. */
internal object GeometriaDeTira {

    /** Dónde empieza y lo que mide cada trozo en [ancho], en proporción a [fracciones] y con [minimo] para que ninguno se pierda. */
    fun trozos(fracciones: List<Float>, ancho: Float, separacion: Float, minimo: Float): List<Pair<Float, Float>> {
        val libre = (ancho - separacion * (fracciones.size - 1)).coerceAtLeast(0f)
        val total = fracciones.sumOf { it.coerceAtLeast(0f).toDouble() }.toFloat()
        val medidas = fracciones.map { f -> maxOf(minimo, if (total > 0f) libre * f.coerceAtLeast(0f) / total else libre / fracciones.size) }
        // Lo que se ha ensanchado a los pequeños se le quita al mayor.
        val mayor = medidas.indices.maxByOrNull { medidas[it] }
        var x = 0f
        return medidas.mapIndexed { i, medida ->
            val suya = if (i == mayor) (medida - (medidas.sum() - libre)).coerceAtLeast(minimo) else medida
            (x to suya).also { x += suya + separacion }
        }
    }
}

/**
 * Un dato de una ficha (un movimiento, una cuenta, un recibo): qué es, en gris, y al lado lo que vale, con su [detalle]
 * debajo. Va dentro de una [Tarjeta] sin relleno, como un [FilaLibro]. Con [alTocar] es un botón que hace [accion] y lleva
 * su flecha. [extra] va debajo del valor.
 */
@Composable
fun Dato(
    etiqueta: String,
    valor: String?,
    modifier: Modifier = Modifier,
    detalle: String? = null,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    // Con la letra muy grande no caben las dos columnas («Notificacio|nes»): el nombre va encima de lo que vale.
    val apilado = LocalDensity.current.fontScale > LETRA_ENORME
    Row(
        modifier
            .fillMaxWidth()
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            // Con botones dentro (las etiquetas) cada uno se lee por su cuenta.
            .then(if (extra == null) Modifier.semantics(mergeDescendants = true) {} else Modifier)
            .padding(horizontal = Espacio.margen, vertical = 11.dp),
    ) {
        val nombre: @Composable (Modifier) -> Unit = { sitio ->
            Text(etiqueta, sitio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!apilado) nombre(Modifier.width(sangriaDeDato()).padding(end = Espacio.s))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (apilado) nombre(Modifier)
            if (valor != null) Text(valor, style = MaterialTheme.typography.titleSmall)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra?.invoke(this)
        }
        if (alTocar != null) Entrar(Modifier.padding(start = Espacio.s).align(Alignment.CenterVertically))
    }
}

/** El ancho de la columna de los nombres de una ficha. */
private val ANCHO_ETIQUETA = 104.dp

/** Dónde empiezan los valores de una ficha de [Dato], desde el margen: lo que no es un dato y va con ellos se alinea ahí. */
@Composable
@ReadOnlyComposable
internal fun sangriaDeDato(): Dp {
    val letra = LocalDensity.current.fontScale
    return if (letra > LETRA_ENORME) 0.dp else ANCHO_ETIQUETA * maxOf(1f, letra)
}
