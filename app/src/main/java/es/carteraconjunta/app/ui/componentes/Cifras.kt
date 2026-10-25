package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.LocalContentColor
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento

/*
 * Cómo se pintan las cifras (ver *Números* en docs/DISENO.md): la parte entera manda; los céntimos y el símbolo del
 * euro van más pequeños, sobre la misma línea base, para que el ojo lea primero los euros.
 */

/** Los céntimos y lo que sigue (`,66 €`, `,66 € al mes`) de un importe ya formateado; null si no es un importe. */
private val CENTIMOS = Regex("""^(.*\d)(,\d{2})([\s\u00A0]?€.*)$""")

/**
 * [texto] (un importe ya formateado con `formatear()` o tapado con [IMPORTE_OCULTO]) con los céntimos y el euro al
 * [proporcion] del tamaño de la parte entera. Lo que no es un importe se pinta tal cual. Para lectores de pantalla y
 * pruebas el texto es el mismo: solo cambia el tamaño de una parte.
 */
fun textoConCentimos(texto: String, proporcion: Float = 0.6f): AnnotatedString {
    val partes = CENTIMOS.matchEntire(texto) ?: return AnnotatedString(texto)
    val (entero, centimos, resto) = partes.destructured
    return buildAnnotatedString {
        append(entero)
        withStyle(SpanStyle(fontSize = proporcion.em)) {
            append(centimos)
            append(resto)
        }
    }
}

/**
 * Una cifra grande con los céntimos pequeños ([textoConCentimos]). Para las cifras protagonistas (`display*`,
 * `headline*`); en filas y listas los importes van enteros, al mismo tamaño, para que las columnas se lean.
 *
 * Sin [proporcion], la de su tamaño ([proporcionCentimos]): cuanto más grande la cifra, más pequeños, en proporción, los
 * céntimos, para que la parte entera mande sin que los céntimos de una baldosa se queden en nada.
 */
@Composable
fun TextoImporte(
    texto: String,
    modifier: Modifier = Modifier,
    estilo: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    proporcion: Float = Float.NaN,
) {
    val parte = if (proporcion.isNaN()) proporcionCentimos(estilo) else proporcion
    val anotado = remember(texto, parte) { textoConCentimos(texto, parte) }
    val tinta = if (color.isSpecified) color else LocalContentColor.current
    val estiloFinal = estilo.copy(color = tinta)
    val medidor = rememberTextMeasurer()
    // Lo medido en la última pasada, para pintarlo: se mide al colocar, que es cuando se sabe el ancho que hay. Es un
    // estado que el dibujo lee: si cambia la cifra pero no su tamaño (con cifras de ancho fijo, «-514,70 €» y
    // «-212,40 €» miden lo mismo), el dibujo se repinta igual. Con un array no se enteraba y se quedaba la de antes.
    var medida by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Si no cabe (millones, letra muy grande), la cifra se encoge hasta caber en una línea: nunca se corta. Se mide a
    // mano en vez de con el autoSize de BasicText, que dentro de una fila con IntrinsicSize.Min se quedaba en el mínimo.
    Box(
        modifier
            // Como un Text, da lo medido a quien lo pida (TalkBack, las pruebas): así se puede comprobar que la cifra
            // cabe en lo que ocupa, también con la letra grande.
            .semantics {
                text = anotado
                getTextLayoutResult { lista -> medida?.let { lista += it } != null }
            }
            .layout { medible, restricciones ->
                val r = ajustarCifra(medidor, anotado, estiloFinal, restricciones.maxWidth)
                medida = r
                val ancho = r.size.width.coerceIn(restricciones.minWidth, restricciones.maxWidth)
                val alto = r.size.height.coerceIn(restricciones.minHeight, restricciones.maxHeight)
                // Lo de dentro (el dibujo) ocupa exactamente lo medido.
                val colocable = medible.measure(Constraints.fixed(ancho, alto))
                layout(ancho, alto) { colocable.place(0, 0) }
            }
            .drawBehind { medida?.let { drawText(it) } },
    )
}

/**
 * El tamaño de los céntimos respecto a la parte entera: 0,55 en las cifras de portada (40 sp o más), 0,6 en las de
 * tarjeta y baldosa. Así unos céntimos de una cifra de 22 sp no bajan de 13 sp.
 */
fun proporcionCentimos(estilo: TextStyle): Float =
    if (estilo.fontSize.isSp && estilo.fontSize.value >= 40f) 0.55f else 0.6f

/** La cifra medida al tamaño de [estilo] o, si no cabe en [ancho], al mayor que quepa hasta la mitad. */
private fun ajustarCifra(medidor: TextMeasurer, texto: AnnotatedString, estilo: TextStyle, ancho: Int): TextLayoutResult {
    var factor = 1f
    while (true) {
        val r = medidor.measure(
            texto,
            if (factor == 1f) estilo else estilo.copy(fontSize = estilo.fontSize * factor, lineHeight = estilo.lineHeight * factor),
            maxLines = 1,
            softWrap = false,
        )
        if (ancho == Constraints.Infinity || r.size.width <= ancho || factor <= 0.5f) return r
        factor = (factor * ancho / r.size.width.toFloat()).coerceAtMost(factor - 0.02f).coerceAtLeast(0.5f)
    }
}

/**
 * La portada de una pantalla: su cifra protagonista al aire, sin tarjeta, sobre el lienzo. Arriba la [etiqueta] (con un
 * chevron si se toca); debajo la [cifra] en `displayLarge` con los céntimos pequeños, que cambia con un fundido
 * cuando cambia; y debajo lo que acompaña ([detalle]). Con [alTocar] toda la portada es un botón que dice [accion].
 */
@Composable
fun Portada(
    etiqueta: String,
    cifra: String,
    modifier: Modifier = Modifier,
    alTocar: (() -> Unit)? = null,
    accion: String? = null,
    estilo: TextStyle = MaterialTheme.typography.displayLarge,
    detalle: @Composable ColumnScope.() -> Unit = {},
) {
    val interaccion = remember { MutableInteractionSource() }
    val tocable = if (alTocar == null) {
        Modifier
    } else {
        Modifier.pulsable(interaccion, 0.99f).clickable(interaccion, indication = null, onClickLabel = accion, role = Role.Button, onClick = alTocar)
    }
    Column(
        modifier.fillMaxWidth().then(tocable).padding(vertical = Espacio.s),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (alTocar != null) {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        AnimatedContent(
            targetState = cifra,
            // Sin recortar mientras la caja cambia de ancho: una cifra más ancha que la de antes salía cortada unos fotogramas.
            transitionSpec = {
                fadeIn(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) togetherWith fadeOut(tween(Movimiento.CORTO)) using
                    SizeTransform(clip = false)
            },
            label = "cifra",
        ) { texto ->
            TextoImporte(texto, estilo = estilo, color = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.s), content = detalle)
    }
}
