package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.LetraCenida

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
    Text(remember(texto) { conNegritas(texto) }, modifier.fillMaxWidth().semantics { heading() }, style = estilo, fontWeight = PESO_FRASE, color = MaterialTheme.colorScheme.onSurface)
}

/** Lo que pesa una frase: fina, para que lo que va en negrita se vea. */
private val PESO_FRASE = FontWeight(430)

/** El ancho de la columna de los importes: la misma en toda la app, para que se lea de arriba abajo. */
internal val COLUMNA_IMPORTES = 128.dp

/** Desde qué tamaño de letra dos columnas ya no caben una al lado de la otra, y van una encima de otra. Android llega a 2. */
internal const val LETRA_ENORME = 1.4f

/**
 * El ancho de esa columna con la letra de este móvil: con la letra grande crece lo justo para que «-12.345,67 €» siga
 * cabiendo a la derecha de su línea en vez de pisarla.
 */
@Composable
@ReadOnlyComposable
internal fun columnaDeImportes(): Dp = maxOf(COLUMNA_IMPORTES, 14.dp + 95.dp * LocalDensity.current.fontScale)

/** Las filas de una sección, de borde a borde. Va dentro de una [Tarjeta] sin relleno, debajo de su [CabeceraSeccion]. */
@Composable
fun Libro(modifier: Modifier = Modifier, filas: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), content = filas)
}

/**
 * Lo que hace de una fila una línea del libro: la línea fina de abajo y, con [columna], la vertical que separa los
 * importes, que en una fila detrás de otra se ve entera. Con [total], la raya de sumar encima.
 */
@Composable
fun Modifier.lineaDeLibro(columna: Boolean = true, total: Boolean = false): Modifier {
    val trazo = Conjunta.colores.trazo
    val raya = Conjunta.colores.raya
    val importes = columnaDeImportes()
    return drawBehind {
        val fina = 1.dp.toPx()
        drawRect(trazo, Offset(0f, size.height - fina), Size(size.width, fina))
        if (columna) drawRect(trazo, Offset(size.width - (importes + Espacio.margen).toPx(), 0f), Size(fina, size.height))
        if (total) drawRect(raya, Offset(0f, -fina), Size(size.width, 1.5.dp.toPx()))
    }
}

/**
 * Una fila del libro: el [titulo], su [detalle] en gris debajo y, en la columna de la derecha, el [importe] y lo que lo
 * acompaña ([nota]); con la letra enorme, el importe va debajo. [icono] va delante, en su sitio; [debajo], una barra o lo que haga falta, bajo el detalle. Con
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
    colorImporte: Color = Color.Unspecified,
) {
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val conCifras = importe != null || nota != null
    // Con la letra enorme el nombre no cabe al lado del importe sin partirse a media palabra («Mercado|na»): el importe baja.
    val apilada = conCifras && LocalDensity.current.fontScale > LETRA_ENORME
    val textos: @Composable ColumnScope.() -> Unit = {
        Text(
            titulo,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (total) FontWeight.SemiBold else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (detalle != null) {
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = colorDetalle.takeOrElse { gris }, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        debajo?.invoke()
    }
    val cifras: @Composable ColumnScope.() -> Unit = {
        if (importe != null) ImporteDeFila(importe, apagado, total, colorImporte)
        if (nota != null) {
            Text(nota, style = MaterialTheme.typography.bodySmall, color = colorNota.takeOrElse { gris }, fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null, textAlign = TextAlign.End, maxLines = 2)
        }
    }
    val fila = modifier
        .fillMaxWidth()
        .then(if (apilada) Modifier else Modifier.height(IntrinsicSize.Min))
        .lineaDeLibro(columna = importe != null && !apilada, total = total)
        .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = Espacio.margen)
    if (apilada) {
        Column(fila.padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icono != null) {
                    icono()
                    Spacer(Modifier.width(SEPARACION_ICONO))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp), content = textos)
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, content = cifras)
        }
        return
    }
    Row(fila, verticalAlignment = Alignment.CenterVertically) {
        if (icono != null) {
            icono()
            Spacer(Modifier.width(SEPARACION_ICONO))
        }
        Column(
            Modifier.weight(1f).heightIn(min = 56.dp).padding(vertical = 9.dp).padding(end = 20.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
            content = textos,
        )
        if (conCifras) {
            Column(
                Modifier.widthIn(min = columnaDeImportes() - 12.dp).fillMaxHeight().padding(vertical = 9.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
                content = cifras,
            )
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
                // Con la letra grande se encoge lo justo para caber: nunca «Participaci…».
                TextoImporte(cifra.etiqueta, estilo = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextoImporte(cifra.valor, estilo = MaterialTheme.typography.headlineSmall, color = cifra.color)
                if (cifra.nota != null) Text(cifra.nota, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Una parte de una [Tira]: cómo se llama, cuánto es y qué parte del total (de 0 a 1). */
@Immutable
class ParteDeTira(val nombre: String, val valor: String, val fraccion: Float)

/**
 * De qué está hecho un total, de borde a borde y con cada nombre debajo de su trozo: la tinta de la vista, cada vez más
 * clara. Los trozos muy pequeños se ensanchan lo justo para que quepa su nombre; con la letra enorme ya no cabe, y los
 * nombres van en una lista debajo, cada uno con su color. Se lee entera de una vez.
 */
@Composable
fun Tira(partes: List<ParteDeTira>, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null, accion: String? = null) {
    if (partes.isEmpty()) return
    val c = Conjunta.colores
    val enLista = LocalDensity.current.fontScale > LETRA_ENORME
    Column(
        modifier
            .fillMaxWidth()
            .aSangre()
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            partes.forEachIndexed { i, parte ->
                Column(Modifier.weight(parte.fraccion.coerceAtLeast(MINIMO_DE_TIRA))) {
                    Box(Modifier.fillMaxWidth().height(28.dp).background(c.serie(i)))
                    if (!enLista) {
                        Column(Modifier.padding(start = if (i == 0) Espacio.margen else 4.dp, top = 6.dp, bottom = 8.dp)) {
                            TextoImporte(parte.nombre, estilo = MaterialTheme.typography.labelMedium.copy(fontFamily = LetraCenida, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                            Text(parte.valor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (enLista) {
            Column(Modifier.padding(horizontal = Espacio.margen, vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                partes.forEachIndexed { i, parte ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        Box(Modifier.size(12.dp).background(c.serie(i)))
                        Text(parte.nombre, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(parte.valor, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Lo que mide como poco un trozo de una [Tira], para que se lea su nombre. */
private const val MINIMO_DE_TIRA = 0.17f

/**
 * Un dato de una ficha (un movimiento, una cuenta, un recibo): qué es, en gris, y al lado lo que vale, con su [detalle]
 * debajo; la línea fina lo separa del siguiente. Va dentro de una [Tarjeta] sin relleno, como un [FilaLibro]. Con [alTocar] es un botón que hace [accion] y lleva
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
    val letra = LocalDensity.current.fontScale
    val apilado = letra > LETRA_ENORME
    Row(
        modifier
            .fillMaxWidth()
            .lineaDeLibro(columna = false)
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            // Con botones dentro (las etiquetas) cada uno se lee por su cuenta.
            .then(if (extra == null) Modifier.semantics(mergeDescendants = true) {} else Modifier)
            .padding(horizontal = Espacio.margen, vertical = 14.dp),
    ) {
        val nombre: @Composable (Modifier) -> Unit = { sitio ->
            Text(etiqueta, sitio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!apilado) nombre(Modifier.width(ANCHO_ETIQUETA * maxOf(1f, letra)).padding(end = Espacio.s))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (apilado) nombre(Modifier)
            if (valor != null) Text(valor, style = MaterialTheme.typography.titleSmall)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra?.invoke(this)
        }
        if (alTocar != null) Entrar(Modifier.padding(start = Espacio.s).align(Alignment.CenterVertically))
    }
}

/** El ancho de la columna de las etiquetas de una ficha, con la letra a su tamaño; con la letra grande crece con ella. */
private val ANCHO_ETIQUETA = 104.dp
