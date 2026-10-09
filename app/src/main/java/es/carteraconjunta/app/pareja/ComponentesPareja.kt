package es.carteraconjunta.app.pareja

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Piezas que comparten la tarjeta de Inicio y la pantalla de la cuenta conjunta: el color de cada persona y de cada
 * origen del dinero, su inicial, la barra partida y el tanto por ciento de una parte.
 */

/**
 * El color de cada persona en todo el módulo (barra, gráfico e iniciales): los dos primeros de la paleta de series. No
 * es la única pista: el nombre o la inicial van siempre al lado.
 */
@Composable
@ReadOnlyComposable
internal fun colorDe(persona: Persona): Color = Conjunta.colores.serie(if (persona == Persona.P1) 0 else 1)

/** El color de lo que no se sabe de quién es: el ámbar de lo que está pendiente. */
@Composable
@ReadOnlyComposable
internal fun colorSinIdentificar(): Color = Conjunta.colores.estimado

/** El color de lo que entra sin ponerlo ninguno de los dos (intereses, devoluciones): un gris que no compite. */
@Composable
@ReadOnlyComposable
internal fun colorOtrasEntradas(): Color = MaterialTheme.colorScheme.outline

/** Un punto del color de una serie, para acompañar a un nombre. Decorativo. */
@Composable
internal fun Punto(color: Color, modifier: Modifier = Modifier, tamano: Dp = 10.dp) {
    Box(modifier.size(tamano).clip(CircleShape).background(color))
}

/** La inicial de [nombre] dentro de un círculo de su [color] suave; sin nombre, un interrogante. Decorativa. */
@Composable
internal fun Inicial(nombre: String?, color: Color, modifier: Modifier = Modifier, tamano: Dp = 36.dp) {
    Box(
        modifier.size(tamano).clip(CircleShape).background(color.copy(alpha = if (esOscuro()) 0.22f else 0.14f)).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            nombre?.trim()?.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * Barra horizontal partida en tramos proporcionales a sus céntimos, cada uno de su color; los tramos a cero no se
 * pintan y, si todos lo están, queda la pista vacía. Para un lector de pantalla es solo [descripcion]; sin ella no se
 * lee, porque las cifras ya van escritas al lado.
 */
@Composable
internal fun BarraPartida(
    tramos: List<Pair<Long, Color>>,
    descripcion: String?,
    modifier: Modifier = Modifier,
    alto: Dp = 12.dp,
) {
    val pista = MaterialTheme.colorScheme.surfaceVariant
    val visibles = tramos.filter { it.first > 0 }
    val total = visibles.sumOf { it.first }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(alto)
            .clearAndSetSemantics { if (descripcion != null) contentDescription = descripcion },
    ) {
        val altoBarra = alto.toPx()
        val arriba = (size.height - altoBarra) / 2f
        val redonda = Path().apply {
            addRoundRect(RoundRect(0f, arriba, size.width, arriba + altoBarra, CornerRadius(altoBarra / 2f)))
        }
        clipPath(redonda) {
            if (total == 0L) {
                drawRect(pista, Offset(0f, arriba), Size(size.width, altoBarra))
            } else {
                val hueco = 2.dp.toPx()
                val ancho = size.width - hueco * (visibles.size - 1)
                var x = 0f
                visibles.forEach { (centimos, color) ->
                    // Solo la fracción que se dibuja pasa a Float.
                    val tramo = ancho * (centimos.toFloat() / total.toFloat())
                    drawRect(color, Offset(x, arriba), Size(tramo, altoBarra))
                    x += tramo + hueco
                }
            }
        }
    }
}

/**
 * Una barra fina con la parte [parte] de [total] rellena de [color] sobre su pista: la de una categoría frente a la de
 * más gasto, o lo que ha salido frente a lo que ha entrado. Decorativa: la cifra va escrita al lado.
 */
@Composable
internal fun BarraProporcion(parte: Long, total: Long, color: Color, modifier: Modifier = Modifier, alto: Dp = 6.dp) {
    val pista = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(alto).clearAndSetSemantics {}) {
        val radio = CornerRadius(size.height / 2f)
        drawRoundRect(pista, cornerRadius = radio)
        if (total > 0 && parte > 0) {
            // Solo la fracción que se dibuja pasa a Float; un tramo diminuto se ve como un punto.
            val ancho = (size.width * (parte.coerceAtMost(total).toFloat() / total.toFloat())).coerceAtLeast(size.height)
            drawRoundRect(color, size = Size(ancho, size.height), cornerRadius = radio)
        }
    }
}

/**
 * Una baldosa de cifra, como las de «Este mes» en Inicio: el icono y la etiqueta arriba, en el gris del detalle, y la
 * cifra debajo en [color], sobre un fondo suave del mismo color. Se lee entera de una vez.
 */
@Composable
internal fun Baldosa(etiqueta: String, valor: String, color: Color, @DrawableRes icono: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(color.copy(alpha = if (esOscuro()) 0.14f else 0.08f))
            .padding(Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Con el signo delante si es positivo: `+406,83 €`, `-12,00 €`, `0,00 €`. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()

/** Verde si es positivo, coral si es negativo y, a cero, el color del texto: el cero no es ni lo uno ni lo otro. */
@Composable
@ReadOnlyComposable
internal fun colorDeSigno(importe: Dinero): Color = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> MaterialTheme.colorScheme.onSurface
}

/** El tanto por ciento que es [parte] de [total], con un decimal; cero si no hay total. No es dinero: es una proporción. */
internal fun porcentaje(parte: Dinero, total: Dinero): BigDecimal =
    if (total.centimos <= 0) {
        BigDecimal.ZERO
    } else {
        BigDecimal(parte.centimos).multiply(BigDecimal(100)).divide(BigDecimal(total.centimos), 1, RoundingMode.HALF_UP)
    }
