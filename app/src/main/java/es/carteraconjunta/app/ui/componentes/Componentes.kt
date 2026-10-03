package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal

/** true con el tema oscuro (también con Material You). */
@Composable
@ReadOnlyComposable
fun esOscuro(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Tarjeta base de la app: blanca con borde suave en claro, gris verdoso en oscuro. */
@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    alTocar: (() -> Unit)? = null,
    relleno: Dp = Espacio.l,
    separacion: Dp = Espacio.m,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val oscuro = esOscuro()
    val colores = CardDefaults.cardColors(
        containerColor = if (oscuro) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
    )
    val borde = if (oscuro) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    val interior: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(relleno), verticalArrangement = Arrangement.spacedBy(separacion), content = contenido)
    }
    if (alTocar != null) {
        Card(alTocar, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colores, border = borde, content = interior)
    } else {
        Card(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, colors = colores, border = borde, content = interior)
    }
}

/** Tarjeta principal con el degradado verde de la marca; el texto de dentro va en blanco. */
@Composable
fun TarjetaDestacada(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) {
    val c = Conjunta.colores
    Box(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(c.destacadoInicio, c.destacadoFin))),
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.padding(Espacio.xl), verticalArrangement = Arrangement.spacedBy(Espacio.s), content = contenido)
        }
    }
}

/** Título de una sección, con icono y acción opcionales. Se anuncia como encabezado. */
@Composable
fun CabeceraSeccion(
    titulo: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    subtitulo: String? = null,
    accion: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icono != null) {
            Icon(
                painterResource(icono),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = Espacio.s).size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                titulo,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitulo != null) {
                Text(subtitulo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        accion?.invoke()
    }
}

/**
 * Vuelta desde una pantalla interior de una pestaña: una flecha y el nombre de la pantalla a la que se vuelve. La
 * flecha queda alineada con el borde del contenido de debajo: el relleno del botón se saca hacia fuera.
 */
@Composable
fun BotonVolver(texto: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = alVolver, modifier = modifier.offset(x = -Espacio.m)) {
        Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(texto, Modifier.padding(start = Espacio.xs))
    }
}

/** Icono dentro de un círculo de su color suave (categorías, bancos, estados). */
@Composable
fun IconoCirculo(@DrawableRes icono: Int, color: Color, modifier: Modifier = Modifier, tamano: Dp = 40.dp, descripcion: String? = null) {
    Box(
        modifier.size(tamano).clip(CircleShape).background(color.copy(alpha = if (esOscuro()) 0.22f else 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = Modifier.size(tamano * 0.55f))
    }
}

/**
 * Variación con flecha y signo (no solo color): `▲ +1.234,56 € · +5,23 %`. En [sobreDestacado] va en blanco translúcido
 * para leerse sobre el degradado verde. Con los importes ocultos ([LocalImportesOcultos]) deja solo el porcentaje.
 */
@Composable
fun ChipVariacion(importe: Dinero, porcentaje: BigDecimal?, modifier: Modifier = Modifier, sobreDestacado: Boolean = false) {
    val c = Conjunta.colores
    val signo = java.lang.Long.signum(importe.centimos)
    val (fondo, tinta) = when {
        sobreDestacado -> Color.White.copy(alpha = 0.18f) to Color.White
        signo > 0 -> c.positivoSuave to c.positivo
        signo < 0 -> c.negativoSuave to c.negativo
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val texto = variacionEnPantalla(importe, porcentaje)
    val descripcion = stringResource(
        when {
            signo > 0 -> R.string.diseno_sube
            signo < 0 -> R.string.diseno_baja
            else -> R.string.diseno_igual
        },
        texto,
    )
    Surface(color = fondo, contentColor = tinta, shape = CircleShape, modifier = modifier.clearAndSetSemantics { contentDescription = descripcion }) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (signo != 0) {
                Icon(
                    painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Hueco()
            }
            Text(texto, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Hueco() = Box(Modifier.size(4.dp))

/** `+1.234,56 € · +5,23 %`, o solo el importe si no hay porcentaje. */
fun textoVariacion(importe: Dinero, porcentaje: BigDecimal?): String {
    val cifra = (if (importe.centimos > 0) "+" else "") + importe.formatear()
    return if (porcentaje == null) cifra else cifra + " · " + (if (porcentaje.signum() > 0) "+" else "") + Formato.porcentaje(porcentaje)
}

/** Marca de cifra estimada: `≈ Estimado`, en ámbar. */
@Composable
fun MarcaEstimado(modifier: Modifier = Modifier, sobreDestacado: Boolean = false) {
    val c = Conjunta.colores
    val descripcion = stringResource(R.string.diseno_estimado_descripcion)
    Surface(
        color = if (sobreDestacado) Color.White.copy(alpha = 0.18f) else c.estimadoSuave,
        contentColor = if (sobreDestacado) Color.White else c.estimado,
        shape = CircleShape,
        modifier = modifier.clearAndSetSemantics { contentDescription = descripcion },
    ) {
        Text(
            stringResource(R.string.diseno_estimado),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Fila etiqueta–valor. */
@Composable
fun FilaDato(etiqueta: String, valor: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, destacada: Boolean = false) {
    val estilo = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, Modifier.weight(1f), style = estilo, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = estilo, color = color)
    }
}

/** Selector de vista (persona 1, persona 2, conjunta, total) con chips que se desplazan si no caben. */
@Composable
fun SelectorVista(actual: Vista, nombres: Map<Vista, String>, alElegir: (Vista) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Vista.entries.forEach { v -> ChipOpcion(nombres.getValue(v), actual == v, { alElegir(v) }) }
    }
}

/**
 * El chip de elegir de toda la app (vista, periodo, titular, filtros): el elegido va en el verde de la marca y con
 * una marca de verificación, para que no dependa solo del color.
 */
@Composable
fun ChipOpcion(texto: String, elegida: Boolean, alElegir: () -> Unit, modifier: Modifier = Modifier, activa: Boolean = true) {
    FilterChip(
        selected = elegida,
        onClick = alElegir,
        modifier = modifier,
        enabled = activa,
        label = { Text(texto, maxLines = 1) },
        leadingIcon = if (elegida) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/** Nombres de las cuatro vistas con los nombres de las personas. */
@Composable
fun nombresVista(nombre: (Persona) -> String): Map<Vista, String> = mapOf(
    Vista.P1 to nombre(Persona.P1),
    Vista.P2 to nombre(Persona.P2),
    Vista.CONJUNTA to stringResource(R.string.diseno_vista_conjunta),
    Vista.TOTAL to stringResource(R.string.diseno_vista_total),
)
