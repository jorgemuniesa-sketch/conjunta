package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.ui.componentes.BotonTexto
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.core.Dinero

/*
 * Piezas pequeñas que se repiten en la pestaña Cartera y en la pantalla de un ETF: la marca de cada ETF, las cifras que
 * acompañan a la portada, una fila de acción, la ganancia de una fila y el esqueleto mientras llega el primer cálculo.
 * Siguen la guía de docs/DISENO.md: si algo de aquí hiciera falta en otra pestaña, pasaría a `ui/`.
 */

/**
 * Un botón de texto dentro de una tarjeta, con su texto en la misma vertical que el texto de encima: el botón lleva 12 dp
 * de relleno a cada lado, y sin esto su palabra quedaría metida hacia dentro. La zona que se toca no cambia.
 */
internal fun Modifier.conTextoAlineado(): Modifier = offset(x = -RELLENO_BOTON_TEXTO)

/** El relleno de los lados de un `TextButton` de Material. */
private val RELLENO_BOTON_TEXTO = 12.dp

/** Junta trozos de un detalle con « · » y que cada trozo no se parta por dentro: si no cabe, la línea se corta entre ellos. */
internal fun trozos(vararg partes: String?): String = partes.filterNotNull().joinToString(" · ") { it.replace(' ', '\u00A0') }

/**
 * Lo ganado o perdido al vender, en una línea discreta bajo la ganancia de lo que queda: «Ganado al vender» o «Perdido al
 * vender» en gris y el importe con su signo en el color de la ganancia o la pérdida. La palabra y el signo dicen lo mismo que
 * el color. Sin ventas, o si lo cobrado fue justo lo que costó, no sale. Con los importes ocultos, el importe se tapa.
 */
@Composable
internal fun GanadoAlVender(realizada: Dinero, modifier: Modifier = Modifier) {
    val signo = java.lang.Long.signum(realizada.centimos)
    if (signo == 0) return
    val etiqueta = stringResource(if (signo > 0) R.string.cartera_ganado_al_vender else R.string.cartera_perdido_al_vender)
    val importe = es.carteraconjunta.app.ui.componentes.importeEnPantalla((if (signo > 0) "+" else "") + realizada.formatear())
    val tinta = MaterialTheme.colorScheme.onSurfaceVariant
    val color = if (signo > 0) Conjunta.colores.positivo else Conjunta.colores.negativo
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = tinta)) { append(etiqueta + " ") }
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(importe) }
        },
        modifier,
        style = MaterialTheme.typography.bodySmall,
    )
}

/**
 * El esqueleto de la pestaña mientras llega el primer cálculo: el selector de vista, la cifra protagonista con su
 * variación y la tarjeta de los ETF con sus filas. Tiene la misma forma que lo que va a llegar, para que nada salte.
 */
@Composable
internal fun EsqueletoCartera(modifier: Modifier = Modifier) {
    Esqueleto(modifier, separacion = Espacio.l) {
        Hueso(Modifier.fillMaxWidth().height(48.dp), CircleShape)
        Column(Modifier.padding(vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Hueso(Modifier.fillMaxWidth(0.35f).height(14.dp))
            Hueso(Modifier.fillMaxWidth(0.7f).height(48.dp), MaterialTheme.shapes.medium)
            Hueso(Modifier.fillMaxWidth(0.5f).height(26.dp), CircleShape)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(colorTarjeta())
                .padding(Espacio.relleno),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            Hueso(Modifier.fillMaxWidth(0.4f).height(16.dp))
            Hueso(Modifier.fillMaxWidth().height(8.dp), CircleShape)
            repeat(FILAS_DEL_ESQUELETO) { HuesoDeFila() }
        }
    }
}

private const val FILAS_DEL_ESQUELETO = 3

/**
 * Lo que tiene que leerse entero con calma (el resumen de un CSV, qué líneas no valen): un diálogo con el texto y un
 * botón para cerrarlo. Lo que cabe en una línea va en un [es.carteraconjunta.app.ui.componentes.AvisoBreve].
 */
@Composable
internal fun DialogoResultado(texto: String, alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        containerColor = colorTarjeta(),
        shape = RoundedCornerShape(28.dp),
        text = { Text(texto, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_entendido)) }
        },
    )
}
