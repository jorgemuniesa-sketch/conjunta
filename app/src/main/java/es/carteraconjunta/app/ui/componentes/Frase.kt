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
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.Constraints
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

/**
 * El ancho de la columna de los importes: la misma en toda la app, para que se lea de arriba abajo. Crece con la letra del
 * móvil, para que un importe largo («≈ 12.853,63 €») no cruce su línea.
 */
@Composable
@ReadOnlyComposable
internal fun columnaDeImportes(): Dp = 120.dp + 50.dp * (LocalDensity.current.fontScale.coerceIn(1f, 1.6f) - 1f)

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
    val columnaImportes = columnaDeImportes()
    return drawBehind {
        val fina = 1.dp.toPx()
        drawRect(trazo, Offset(0f, size.height - fina), Size(size.width, fina))
        if (columna) drawRect(trazo, Offset(size.width - (columnaImportes + Espacio.margen).toPx(), 0f), Size(fina, size.height))
        if (total) drawRect(raya, Offset(0f, -fina), Size(size.width, 1.5.dp.toPx()))
    }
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
    colorImporte: Color = Color.Unspecified,
) {
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .lineaDeLibro(columna = importe != null, total = total)
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = Espacio.margen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icono != null) {
            icono()
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f).heightIn(min = 56.dp).padding(vertical = 9.dp).padding(end = 20.dp), verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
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
        if (importe != null || nota != null) {
            Column(Modifier.widthIn(min = columnaDeImportes() - 12.dp).fillMaxHeight().padding(vertical = 9.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                if (importe != null) ImporteDeFila(importe, apagado, total, colorImporte)
                if (nota != null) {
                    Text(nota, style = MaterialTheme.typography.bodySmall, color = colorNota.takeOrElse { gris }, fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null, textAlign = TextAlign.End, maxLines = 2)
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
 * clara. Los trozos muy pequeños se ensanchan lo justo para que quepa su nombre, siempre a su tamaño ([anchosDeTira]); si no
 * caben todos en una línea, los de varias palabras se parten. Se lee entera de una vez.
 */
@Composable
fun Tira(partes: List<ParteDeTira>, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null, accion: String? = null) {
    if (partes.isEmpty()) return
    val c = Conjunta.colores
    Layout(
        content = {
            partes.forEachIndexed { i, parte ->
                Column {
                    Box(Modifier.fillMaxWidth().height(28.dp).background(c.serie(i)))
                    Column(Modifier.padding(start = if (i == 0) Espacio.margen else 4.dp, end = 6.dp, top = 6.dp, bottom = 8.dp)) {
                        Text(parte.nombre, style = MaterialTheme.typography.labelMedium, fontFamily = LetraCenida, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(parte.valor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .aSangre()
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) { medibles, restricciones ->
        val hueco = 2.dp.roundToPx()
        val ancho = restricciones.maxWidth - hueco * (medibles.size - 1)
        val enteros = medibles.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val minimos = if (enteros.sum() <= ancho) enteros else medibles.map { it.minIntrinsicWidth(Constraints.Infinity) }
        val trozos = medibles.zip(anchosDeTira(partes.map { it.fraccion }, minimos, ancho)) { m, w -> m.measure(Constraints.fixedWidth(w)) }
        layout(restricciones.maxWidth, trozos.maxOf { it.height }) {
            var x = 0
            trozos.forEach {
                it.place(x, 0)
                x += it.width + hueco
            }
        }
    }
}

/**
 * Lo que mide cada trozo de una [Tira] de [total] de ancho: su parte de lo que hay ([fracciones]) o, si es menos, lo que
 * pide su nombre ([minimos]); lo que se ensancha uno se lo quitan los demás en proporción. Suman siempre [total]. Si ni los
 * mínimos caben, se reparte según lo que pide cada uno.
 */
internal fun anchosDeTira(fracciones: List<Float>, minimos: List<Int>, total: Int): List<Int> {
    val justos = minimos.sum() >= total
    val pesos = if (justos) minimos.map { it.toFloat() } else fracciones.map { it.coerceAtLeast(0f) }
    val fijos = HashSet<Int>()
    while (true) {
        val libre = total - fijos.sumOf { minimos[it] }
        val suma = pesos.withIndex().filter { it.index !in fijos }.sumOf { it.value.toDouble() }
        fun parte(i: Int) = if (suma > 0) (pesos[i] * libre / suma).toInt() else 0
        val cortos = if (justos) emptyList() else pesos.indices.filter { it !in fijos && parte(it) < minimos[it] }
        if (cortos.isEmpty() || fijos.size + cortos.size == pesos.size) {
            val anchos = pesos.indices.map { if (it in fijos) minimos[it] else maxOf(parte(it), if (justos) 0 else minimos[it]) }
            // Lo que se pierde al redondear, al más ancho.
            val mayor = anchos.indices.maxBy { anchos[it] }
            return anchos.mapIndexed { i, w -> if (i == mayor) w + total - anchos.sum() else w }
        }
        fijos += cortos
    }
}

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
    Row(
        modifier
            .fillMaxWidth()
            .lineaDeLibro(columna = false)
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            // Con botones dentro (las etiquetas) cada uno se lee por su cuenta.
            .then(if (extra == null) Modifier.semantics(mergeDescendants = true) {} else Modifier)
            .padding(horizontal = Espacio.margen, vertical = 14.dp),
    ) {
        Text(etiqueta, Modifier.width(ANCHO_ETIQUETA).padding(end = Espacio.s), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (valor != null) Text(valor, style = MaterialTheme.typography.titleSmall)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra?.invoke(this)
        }
        // Con algo debajo (las etiquetas que se proponen), la flecha es de la primera línea: en medio lo pisaba.
        if (alTocar != null) Entrar(Modifier.padding(start = Espacio.s).align(if (extra == null) Alignment.CenterVertically else Alignment.Top))
    }
}

/** El ancho de la columna de las etiquetas de una ficha. */
internal val ANCHO_ETIQUETA = 104.dp
