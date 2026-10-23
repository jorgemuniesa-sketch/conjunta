package es.carteraconjunta.app.pareja

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.pareja.CifrasPeriodo
import java.math.BigDecimal
import java.math.RoundingMode

/*
 * Piezas que comparten la tarjeta de Inicio y la pantalla de la cuenta conjunta: la barra de una parte, la baldosa de
 * una cifra, el signo y su color, y el tanto por ciento de una parte.
 */

/**
 * Una barra fina con la parte [parte] de [total] rellena de [color] sobre su pista: la de una categoría frente a la de
 * más gasto, o lo que ha salido frente a lo que ha entrado. Decorativa: la cifra va escrita al lado.
 */
@Composable
internal fun BarraProporcion(parte: Long, total: Long, color: Color, modifier: Modifier = Modifier, alto: Dp = 6.dp) {
    // La pista, del mismo color muy diluido, como la de BarraProgreso: la barra se lee como una parte de su total.
    val pista = color.copy(alpha = if (esOscuro()) 0.16f else 0.13f)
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
 * Una baldosa de cifra, como las de «Este mes» en Inicio: la flecha en [color] y la etiqueta arriba, en el gris del
 * detalle, y la cifra debajo, grande y en [color], sobre el fondo de las baldosas. Se lee entera de una vez.
 */
@Composable
internal fun Baldosa(etiqueta: String, valor: String, color: Color, @DrawableRes icono: Int, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall, color = color)
    }
}

/** Lo que ha entrado en [cifras] desde vuestras cuentas: los traspasos. El resto de lo que entra llega de fuera. */
internal fun entraDeVuestrasCuentas(cifras: CifrasPeriodo): Dinero = cifras.entradasPorCategoria[Categoria.TRASPASO] ?: Dinero.CERO

/**
 * De lo que entra, cuánto son traspasos de vuestras cuentas y cuánto llega de fuera, en una frase en tinta secundaria.
 * Es lo que explica que la conjunta no dé lo mismo que «Este mes», que no cuenta los traspasos. Sin traspasos no dice
 * nada: todo llega de fuera.
 */
@Composable
internal fun DesgloseEntra(cifras: CifrasPeriodo, modifier: Modifier = Modifier) {
    val traspasos = entraDeVuestrasCuentas(cifras)
    if (traspasos.centimos <= 0) return
    Text(
        stringResource(R.string.pareja_entra_desglose, traspasos.enPantalla(), (cifras.entra - traspasos).enPantalla()),
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
