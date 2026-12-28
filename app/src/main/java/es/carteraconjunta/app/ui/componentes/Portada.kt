package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.ColoresConjunta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.Noche
import es.carteraconjunta.core.modelo.Vista

/*
 * Los bloques de color: la portada con la que se abre una pantalla (la cifra que se viene a mirar) y las fichas de una rejilla.
 */

/**
 * La portada de una pantalla: un bloque del color de [vista] con la [cifra] que se viene a mirar, enorme, y encima lo que es
 * ([etiqueta]). En una esquina asoman los círculos de la marca: los dos en el total, uno en lo demás. Debajo de la cifra va
 * lo que haga falta ([contenido]): una pastilla, un gráfico. Se anuncia como encabezado. Con [alTocar] es un botón.
 */
@Composable
fun Portada(
    etiqueta: String,
    cifra: String,
    vista: Vista,
    modifier: Modifier = Modifier,
    estilo: TextStyle = MaterialTheme.typography.displayLarge,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
    contenido: (@Composable ColumnScope.() -> Unit)? = null,
) = BloqueDePortada(vista, modifier, accion, alTocar) {
    Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
        Text(etiqueta, style = MaterialTheme.typography.titleSmall, color = Noche.copy(alpha = 0.76f))
        TextoImporte(cifra, Modifier.padding(top = 2.dp), estilo = estilo, proporcion = 0.52f)
    }
    contenido?.invoke(this)
}

/** El bloque de una [Portada], sin la cifra: para la que abre con una frase. */
@Composable
fun BloqueDePortada(vista: Vista, modifier: Modifier = Modifier, accion: String? = null, alTocar: (() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit) {
    val c = Conjunta.colores
    val fondo by animateColorAsState(c.de(vista), tween(Movimiento.MEDIO), label = "portada")
    BloqueDeColor(fondo, modifier, accion, alTocar, detras = { if (vista == Vista.TOTAL) asomanLosDos(c, fondo) else asomaUno(fondo) }, contenido)
}

/** Un bloque grande de color con lo que importa encima, en [Noche]. [detras] es el dibujo que asoma por la esquina. */
@Composable
fun BloqueDeColor(
    fondo: Color,
    modifier: Modifier = Modifier,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
    detras: DrawScope.() -> Unit = { asomaUno(fondo) },
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val interaccion = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalContentColor provides Noche, LocalEnTarjeta provides true) {
        Column(
            modifier
                .fillMaxWidth()
                .then(if (alTocar != null) Modifier.pulsable(interaccion) else Modifier)
                .clip(MaterialTheme.shapes.extraLarge)
                .drawBehind {
                    drawRect(fondo)
                    detras()
                }
                .then(if (alTocar != null) Modifier.clickable(interaccion, ripple(), onClickLabel = accion, role = Role.Button, onClick = alTocar) else Modifier)
                .padding(horizontal = 22.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
            content = contenido,
        )
    }
}

/** Un círculo asomando por la esquina de arriba, un tono más claro que su bloque: detrás de todo y sin decir nada. */
private fun DrawScope.asomaUno(fondo: Color) =
    drawCircle(lerp(fondo, Color.White, 0.34f), 110.dp.toPx(), Offset(size.width - 14.dp.toPx(), 18.dp.toPx()))

/** Los dos círculos de la marca, el de cada uno, pisándose en la esquina: lo del total es de los dos. */
private fun DrawScope.asomanLosDos(c: ColoresConjunta, fondo: Color) {
    val radio = 92.dp.toPx()
    val uno = Path().apply { addOval(Rect(Offset(size.width - 62.dp.toPx(), -10.dp.toPx()), radio)) }
    val dos = Path().apply { addOval(Rect(Offset(size.width + 14.dp.toPx(), 64.dp.toPx()), radio)) }
    drawPath(uno, lerp(c.uno, fondo, 0.25f))
    drawPath(dos, lerp(c.dos, fondo, 0.12f))
    drawPath(Path.combine(PathOperation.Intersect, uno, dos), c.ambos)
}

/** Lo que lleva una [Ficha]: qué es, de quién o cómo va, cuánto y, si se toca, a dónde lleva. [marca] es un aviso corto en su esquina. */
@Immutable
class DatosFicha(
    val titulo: String,
    val detalle: String?,
    val cifra: String,
    val bloque: Color,
    @param:DrawableRes val icono: Int,
    val marca: String? = null,
    val accion: String? = null,
    val alTocar: (() -> Unit)? = null,
)

/**
 * Fichas de color de dos en dos: una cuenta, la cartera… Las dos de una fila miden lo mismo; si son impares, la última ocupa
 * todo el ancho. Con la letra muy grande van de una en una.
 */
@Composable
fun RejillaDeFichas(fichas: List<DatosFicha>, modifier: Modifier = Modifier) {
    val porFila = if (LocalDensity.current.fontScale > LETRA_ENORME) 1 else 2
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        fichas.chunked(porFila).forEach { fila ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                fila.forEach { Ficha(it, Modifier.weight(1f).fillMaxHeight(), ancha = fila.size == 1 && porFila == 2) }
            }
        }
    }
}

@Composable
private fun Ficha(f: DatosFicha, modifier: Modifier, ancha: Boolean) {
    val interaccion = remember { MutableInteractionSource() }
    CompositionLocalProvider(LocalContentColor provides Noche) {
        Box(
            modifier
                .then(if (f.alTocar != null) Modifier.pulsable(interaccion, 0.97f) else Modifier)
                .clip(MaterialTheme.shapes.large)
                .background(f.bloque)
                .then(if (f.alTocar != null) Modifier.clickable(interaccion, ripple(), onClickLabel = f.accion, role = Role.Button, onClick = f.alTocar) else Modifier)
                .semantics(mergeDescendants = true) {}
                .padding(Espacio.l),
        ) {
            val textos: @Composable ColumnScope.() -> Unit = {
                Text(f.titulo, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (f.detalle != null) Text(f.detalle, style = MaterialTheme.typography.labelSmall, color = Noche.copy(alpha = 0.76f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (ancha) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SEPARACION_ICONO)) {
                    FichaIcono(f.icono, Noche.copy(alpha = 0.12f))
                    Column(Modifier.weight(1f), content = textos)
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        if (f.marca != null) MarcaDeFicha(f.marca)
                        TextoImporte(f.cifra, estilo = MaterialTheme.typography.headlineSmall, proporcion = 0.68f)
                    }
                }
            } else {
                Column(Modifier.fillMaxHeight().heightIn(min = 116.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        FichaIcono(f.icono, Noche.copy(alpha = 0.12f), lado = 40.dp)
                        if (f.marca != null) MarcaDeFicha(f.marca)
                    }
                    Spacer(Modifier.weight(1f).heightIn(min = Espacio.s))
                    textos()
                    TextoImporte(f.cifra, Modifier.padding(top = 3.dp), estilo = MaterialTheme.typography.headlineSmall, proporcion = 0.68f)
                }
            }
        }
    }
}

@Composable
private fun MarcaDeFicha(texto: String) {
    Text(
        texto,
        Modifier.clip(MaterialTheme.shapes.small).background(Noche).padding(horizontal = 9.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
    )
}
