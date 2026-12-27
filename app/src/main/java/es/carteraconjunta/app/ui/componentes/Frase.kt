package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.Layout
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.LetraCenida
import es.carteraconjunta.app.ui.Movimiento
import kotlin.math.roundToInt

/*
 * Cómo habla la app: una frase que dice lo que pasa y, debajo, un libro de cuentas. La frase va en letra ceñida, con lo
 * que importa en negrita; las filas del libro, sobre líneas finas, con todos los importes en la misma columna.
 */

/** [texto] con lo que va entre `**` en negrita (y en [color], si se dice). Para lectores de pantalla y pruebas, el texto sin los asteriscos. */
fun conNegritas(texto: String, color: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    texto.split("**").forEachIndexed { i, trozo ->
        if (i % 2 == 0) append(trozo) else withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(trozo) }
    }
}

/**
 * La frase que abre una pantalla, con lo que importa entre `**`. Se anuncia como encabezado: es de lo que va lo de debajo.
 * [colorNegrita] es solo para lo que va en rojo en toda la app (una cuenta en negativo).
 */
@Composable
fun Frase(texto: String, modifier: Modifier = Modifier, estilo: TextStyle = MaterialTheme.typography.headlineLarge, colorNegrita: Color = Color.Unspecified) {
    Text(remember(texto, colorNegrita) { conNegritas(texto, colorNegrita) }, modifier.fillMaxWidth().semantics { heading() }, style = estilo, fontWeight = PESO_FRASE, color = MaterialTheme.colorScheme.onSurface)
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

/** Desde qué tamaño de letra dos columnas ya no caben una al lado de la otra, y van una encima de otra. Android llega a 2. */
internal const val LETRA_ENORME = 1.4f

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
                .lineaDeLibro(columna = false, total = total)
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
            // El importe nunca se parte; lo de debajo baja de línea antes de pisar la raya de la columna.
            Column(Modifier.widthIn(min = columnaDeImportes() - 12.dp).fillMaxHeight().padding(vertical = 9.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                if (importe != null) ImporteDeFila(importe, apagado, total, colorImporte)
                if (nota != null) {
                    Text(nota, Modifier.widthIn(max = columnaDeImportes() - 8.dp), style = MaterialTheme.typography.bodySmall, color = colorNota.takeOrElse { gris }, fontWeight = if (colorNota.isSpecified) FontWeight.SemiBold else null, textAlign = TextAlign.End, maxLines = 2)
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
 * clara. Cada trozo mide lo que es del total; si es tan pequeño que su nombre no cabe debajo, el nombre se corre lo justo
 * hacia la izquierda y, si ni así caben todos, se queda sin nombre el más pequeño. Se lee entera de una vez.
 */
@Composable
fun Tira(partes: List<ParteDeTira>, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null, accion: String? = null) {
    if (partes.isEmpty()) return
    val c = Conjunta.colores
    val colores = partes.indices.map { c.serie(it) }
    val fracciones = partes.map { it.fraccion }
    Column(
        modifier
            .fillMaxWidth()
            .aSangre()
            .then(if (alTocar != null) Modifier.clickable(onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
            .semantics(mergeDescendants = true) {},
    ) {
        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
            GeometriaDeTira.trozos(fracciones, size.width, separacion = 2.dp.toPx(), minimo = 3.dp.toPx())
                .forEachIndexed { i, (x, ancho) -> drawRect(colores[i], Offset(x, 0f), Size(ancho, size.height)) }
        }
        Layout(
            content = {
                partes.forEach { parte ->
                    Column(Modifier.padding(top = 6.dp, bottom = 8.dp)) {
                        Text(
                            parte.nombre,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = LetraCenida, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(parte.valor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            },
        ) { medibles, restricciones ->
            val ancho = restricciones.maxWidth
            val margen = Espacio.margen.roundToPx()
            val nombres = medibles.map { it.measure(Constraints(maxWidth = (ancho - 2 * margen).coerceAtLeast(0))) }
            val inicios = GeometriaDeTira.trozos(fracciones, ancho.toFloat(), 2.dp.toPx(), 3.dp.toPx()).map { it.first.roundToInt() }
            val sitios = GeometriaDeTira.sitios(inicios, nombres.map { it.width }, fracciones, desde = margen, hasta = ancho - margen, separacion = 10.dp.roundToPx())
            layout(ancho, nombres.maxOf { it.height }) { nombres.forEachIndexed { i, nombre -> sitios[i]?.let { nombre.place(it, 0) } } }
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

    /**
     * Dónde empieza el nombre de cada trozo, o null si no cabe: debajo del principio del suyo ([inicios]) o lo más cerca que
     * se pueda entre [desde] y [hasta] sin pisar al de al lado. Si no caben todos, se quita el del trozo más pequeño.
     */
    fun sitios(inicios: List<Int>, anchos: List<Int>, fracciones: List<Float>, desde: Int, hasta: Int, separacion: Int): List<Int?> {
        var quedan = inicios.indices.toList()
        while (quedan.isNotEmpty()) {
            val x = IntArray(inicios.size)
            var libre = desde
            quedan.forEach { i ->
                x[i] = maxOf(inicios[i], libre)
                libre = x[i] + anchos[i] + separacion
            }
            var tope = hasta
            quedan.asReversed().forEach { i ->
                x[i] = minOf(x[i], tope - anchos[i])
                tope = x[i] - separacion
            }
            if (quedan.size == 1 || x[quedan.first()] >= desde) return inicios.indices.map { i -> x[i].coerceAtLeast(0).takeIf { i in quedan } }
            quedan = quedan - quedan.minBy { fracciones[it] }
        }
        return inicios.map { null }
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
    // Con la letra muy grande no caben las dos columnas («Notificacio|nes»): el nombre va encima de lo que vale.
    val apilado = LocalDensity.current.fontScale > LETRA_ENORME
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
