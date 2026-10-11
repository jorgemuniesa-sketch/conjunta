package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento

/*
 * Cómo se pintan las cifras (ver *Números* en docs/DISENO.md): la parte entera manda; los céntimos y el símbolo del
 * euro van más pequeños y un poco subidos en las cifras grandes, para que el ojo lea primero los euros.
 */

/** Los céntimos y lo que sigue (`,66 €`, `,66 € al mes`) de un importe ya formateado; null si no es un importe. */
private val CENTIMOS = Regex("""^(.*\d)(,\d{2})(\s?€.*)$""")

/**
 * [texto] (un importe ya formateado con `formatear()` o tapado con [IMPORTE_OCULTO]) con los céntimos y el euro al
 * [proporcion] del tamaño de la parte entera. Lo que no es un importe se pinta tal cual. Para lectores de pantalla y
 * pruebas el texto es el mismo: solo cambia el tamaño de una parte.
 */
fun textoConCentimos(texto: String, proporcion: Float = 0.58f): AnnotatedString {
    val partes = CENTIMOS.matchEntire(texto) ?: return AnnotatedString(texto)
    val (entero, centimos, resto) = partes.destructured
    return buildAnnotatedString {
        append(entero)
        withStyle(SpanStyle(fontSize = proporcion.em, baselineShift = BaselineShift(0.62f))) {
            append(centimos)
            append(resto)
        }
    }
}

/**
 * Una cifra grande con los céntimos pequeños ([textoConCentimos]). Para las cifras protagonistas (`display*`,
 * `headline*`); en filas y listas los importes van enteros, al mismo tamaño, para que las columnas se lean.
 */
@Composable
fun TextoImporte(
    texto: String,
    modifier: Modifier = Modifier,
    estilo: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    proporcion: Float = 0.58f,
) {
    val anotado = remember(texto, proporcion) { textoConCentimos(texto, proporcion) }
    val tinta = if (color.isSpecified) color else LocalContentColor.current
    // Si no cabe (millones, letra muy grande), la cifra se encoge hasta caber en una línea: nunca se corta.
    BasicText(
        anotado,
        modifier,
        style = estilo.copy(color = tinta),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = estilo.fontSize * 0.5f, maxFontSize = estilo.fontSize, stepSize = 1.sp),
    )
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
            transitionSpec = { fadeIn(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) togetherWith fadeOut(tween(Movimiento.CORTO)) },
            label = "cifra",
        ) { texto ->
            TextoImporte(texto, estilo = estilo, color = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.s), content = detalle)
    }
}
