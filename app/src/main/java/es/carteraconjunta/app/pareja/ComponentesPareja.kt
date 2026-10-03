package es.carteraconjunta.app.pareja

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Piezas que comparten la tarjeta de Inicio y la pantalla de la cuenta conjunta: el color de cada persona, su inicial,
 * la barra partida y el tanto por ciento de una parte.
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

/** Un nombre con el punto de su color delante. */
@Composable
internal fun NombreConPunto(nombre: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Punto(color)
        Text(
            nombre,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Barra horizontal partida en tramos proporcionales a sus céntimos, cada uno de su color; los tramos a cero no se
 * pintan y, si todos lo están, queda la pista vacía. Con [marca] (de 0 a 1) se dibuja una raya donde cae lo acordado.
 * Para un lector de pantalla es solo [descripcion]; sin ella no se lee, porque las cifras ya van escritas al lado.
 */
@Composable
internal fun BarraPartida(
    tramos: List<Pair<Long, Color>>,
    descripcion: String?,
    modifier: Modifier = Modifier,
    alto: Dp = 12.dp,
    marca: Float? = null,
) {
    val pista = MaterialTheme.colorScheme.surfaceVariant
    val tinta = MaterialTheme.colorScheme.onSurface
    val fondo = if (esOscuro()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest
    val visibles = tramos.filter { it.first > 0 }
    val total = visibles.sumOf { it.first }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(if (marca == null) alto else alto + SOBRA_DE_LA_MARCA * 2)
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
        if (marca != null) {
            val x = (size.width * marca.coerceIn(0f, 1f)).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
            // Un borde del color de la tarjeta separa la raya de los tramos, sean del color que sean.
            drawLine(fondo, Offset(x, 0f), Offset(x, size.height), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tinta, Offset(x, 1.dp.toPx()), Offset(x, size.height - 1.dp.toPx()), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

private val SOBRA_DE_LA_MARCA = 5.dp

/** El tanto por ciento que es [parte] de [total], con un decimal; cero si no hay total. No es dinero: es una proporción. */
internal fun porcentaje(parte: Dinero, total: Dinero): BigDecimal =
    if (total.centimos <= 0) {
        BigDecimal.ZERO
    } else {
        BigDecimal(parte.centimos).multiply(BigDecimal(100)).divide(BigDecimal(total.centimos), 1, RoundingMode.HALF_UP)
    }
