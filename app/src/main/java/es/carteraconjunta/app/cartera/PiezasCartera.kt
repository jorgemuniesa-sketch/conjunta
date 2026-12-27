package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.TextoImporte
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Dinero
import java.math.BigDecimal

/*
 * Piezas pequeñas que se repiten en la pestaña Cartera y en la pantalla de un ETF: la marca de cada ETF, las cifras que
 * acompañan a la portada, una fila de acción, la ganancia de una fila y el esqueleto mientras llega el primer cálculo.
 * Siguen la guía de docs/DISENO.md: si algo de aquí hiciera falta en otra pestaña, pasaría a `ui/`.
 */

/**
 * La marca de un ETF: su ticker de Xetra sobre la baldosa de esquinas suaves de su color, como un icono de categoría. Es
 * lo que lo identifica en todas las listas de Cartera (sus filas, «Cómo va la bolsa», elegir un ETF). La letra no crece
 * con la del móvil: el ticker ya va escrito al lado y aquí solo dibuja la marca. Sin ticker (un ETF que aún no está dado
 * de alta) lleva el icono de atención.
 */
@Composable
internal fun MarcaEtf(ticker: String?, color: Color, modifier: Modifier = Modifier, tamano: Dp = 40.dp) {
    if (ticker.isNullOrBlank()) {
        IconoCirculo(R.drawable.ic_info, Conjunta.colores.atencion, modifier.clearAndSetSemantics {}, tamano = tamano)
        return
    }
    val corto = ticker.take(5)
    val letra = with(LocalDensity.current) { (tamano * (if (corto.length > 4) 0.22f else 0.26f)).toSp() }
    Box(
        modifier
            .size(tamano)
            .clip(RoundedCornerShape(percent = 32))
            .background(color.copy(alpha = if (esOscuro()) 0.20f else 0.12f))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            corto,
            style = MaterialTheme.typography.labelSmall,
            fontSize = letra,
            lineHeight = letra,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Una cifra que acompaña a la cifra protagonista: su etiqueta pequeña encima y el importe debajo, en `titleMedium` 500
 * (como las de debajo de la portada de Inicio): acompaña a la cifra grande, no compite con ella.
 */
@Composable
internal fun DatoDePortada(etiqueta: String, valor: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = color)
    }
}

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
 * Lo ganado o perdido al vender, en una línea discreta bajo la ganancia de lo que queda (DISENO.md, «Ganancias y
 * cambios»): «Ganado al vender» o «Perdido al vender» en tinta secundaria y el importe con su signo en el color de la
 * ganancia o la pérdida (en blanco sobre el panel de tinta, [sobreDestacado]). La palabra y el signo dicen lo mismo que
 * el color. Sin ventas, o si lo cobrado fue justo lo que costó, no sale. Con los importes ocultos, el importe se tapa.
 */
@Composable
internal fun GanadoAlVender(realizada: Dinero, modifier: Modifier = Modifier, sobreDestacado: Boolean = false) {
    val signo = java.lang.Long.signum(realizada.centimos)
    if (signo == 0) return
    val etiqueta = stringResource(if (signo > 0) R.string.cartera_ganado_al_vender else R.string.cartera_perdido_al_vender)
    val importe = es.carteraconjunta.app.ui.componentes.importeEnPantalla((if (signo > 0) "+" else "") + realizada.formatear())
    val tinta = if (sobreDestacado) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant
    val color = when {
        sobreDestacado -> MaterialTheme.colorScheme.onSurface
        signo > 0 -> Conjunta.colores.positivo
        else -> Conjunta.colores.negativo
    }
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
 * Lo que gana o pierde una fila (un ETF, una persona): flecha, signo, importe y tanto por ciento en su color, sin la
 * pastilla de [es.carteraconjunta.app.ui.componentes.ChipVariacion], que en una fila de lista pesa demasiado. Dice lo
 * mismo con las mismas marcas: nada depende solo del color.
 */
@Composable
internal fun GananciaDeFila(ganancia: Dinero, rentabilidad: BigDecimal?, modifier: Modifier = Modifier) {
    val signo = java.lang.Long.signum(ganancia.centimos)
    val color = when {
        signo > 0 -> Conjunta.colores.positivo
        signo < 0 -> Conjunta.colores.negativo
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (signo != 0) {
            Icon(
                painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(3.dp))
        }
        TextoImporte(
            es.carteraconjunta.app.ui.componentes.textoVariacion(ganancia, rentabilidad),
            estilo = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            proporcion = 1f,
        )
    }
}

/**
 * Una fila de una tarjeta de acciones (la de un ETF): su icono en la baldosa, lo que hace y un chevron. Mide al menos
 * 56 dp. Con [peligro], la acción borra algo: va en el rojo de las pérdidas, que lo dice también el verbo.
 */
@Composable
internal fun FilaAccion(texto: String, @DrawableRes icono: Int, alPulsar: () -> Unit, peligro: Boolean = false) {
    val color = if (peligro) Conjunta.colores.negativo else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = alPulsar)
            .heightIn(min = 56.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(icono, color, tamano = 36.dp)
        Text(
            texto,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = if (peligro) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurface,
        )
        if (!peligro) Flecha()
    }
}

/** Una línea finísima entre filas que llegan al borde de la tarjeta: empieza donde el texto, después de la marca. */
@Composable
internal fun SeparadorDeFila(sangria: Dp = Espacio.relleno + 40.dp + Espacio.m) {
    Separador(Modifier.padding(start = sangria, end = Espacio.relleno))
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
