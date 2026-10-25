package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import java.math.BigDecimal

/*
 * Los componentes básicos del sistema visual (ver docs/DISENO.md, *Componentes*). Cada pantalla se construye con estos:
 * si falta algo, se añade aquí antes que pintarlo a mano en una pantalla.
 */

/** true con el tema oscuro (también con Material You). */
@Composable
@ReadOnlyComposable
fun esOscuro(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/**
 * Lo que hace al pulsar algo grande (una tarjeta, una baldosa): encoge un pelo mientras el dedo está encima, como un
 * botón físico. Con las animaciones del móvil quitadas no se mueve.
 */
@Composable
fun Modifier.pulsable(interaccion: MutableInteractionSource, cuanto: Float = 0.985f): Modifier {
    val pulsado by interaccion.collectIsPressedAsState()
    val quieto = animacionesReducidas()
    val escala by animateFloatAsState(
        if (pulsado && !quieto) cuanto else 1f,
        spring(dampingRatio = 0.8f, stiffness = 900f),
        label = "pulsado",
    )
    return graphicsLayer {
        scaleX = escala
        scaleY = escala
    }
}

/**
 * Para un icono de [lado] que va delante de un texto de [estilo] que puede ocupar varias líneas: lo baja lo justo para
 * que quede centrado en la primera línea, también con la letra grande (la interlínea crece con ella). Se usa con
 * `Alignment.Top` en la fila.
 */
@Composable
fun Modifier.alineadoConPrimeraLinea(estilo: TextStyle, lado: Dp): Modifier {
    val linea = with(LocalDensity.current) { estilo.lineHeight.toDp() }
    return padding(top = ((linea - lado) / 2).coerceAtLeast(0.dp))
}

/**
 * Tarjeta base de la app: una superficie blanca (pizarra verdosa en oscuro) con un borde finísimo y esquinas de 24 dp.
 * Con [alTocar] entera es un botón, con su ripple y un leve hundimiento al pulsar.
 */
@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    alTocar: (() -> Unit)? = null,
    relleno: Dp = Espacio.relleno,
    separacion: Dp = Espacio.m,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val forma = MaterialTheme.shapes.large
    val interaccion = remember { MutableInteractionSource() }
    val base = modifier
        .fillMaxWidth()
        .then(if (alTocar != null) Modifier.pulsable(interaccion) else Modifier)
        .clip(forma)
        .background(colorTarjeta())
        .border(BorderStroke(1.dp, Conjunta.colores.trazo), forma)
    val tocable = if (alTocar == null) base else base.clickable(interaccion, ripple(), role = Role.Button, onClick = alTocar)
    // Lo de dentro va en tinta aunque la tarjeta esté sobre otra superficie (una hoja, un diálogo): como una Surface.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(tocable.padding(relleno), verticalArrangement = Arrangement.spacedBy(separacion), content = contenido)
    }
}

/** El color de una [Tarjeta]: blanco en claro, pizarra verdosa en oscuro. Para lo que tiene que parecer una tarjeta. */
@Composable
@ReadOnlyComposable
fun colorTarjeta(): Color =
    if (esOscuro()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest

/**
 * El fondo de una baldosa: un bloque dentro de una tarjeta (una cifra del mes, un periodo de la bolsa, una fecha). Un
 * gris verdoso apenas distinto de la tarjeta: agrupa sin hacer ruido. Las baldosas llevan `MaterialTheme.shapes.medium`.
 */
@Composable
@ReadOnlyComposable
fun colorBaldosa(): Color =
    if (esOscuro()) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainer

/**
 * Panel de tinta: la cifra principal de una pantalla interior sobre el verde pino de la marca, con una luz suave arriba
 * a la izquierda. El texto de dentro va en blanco. En Inicio la cifra principal va al aire, en [Portada].
 */
@Composable
fun TarjetaDestacada(modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) {
    val c = Conjunta.colores
    Box(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(c.destacadoInicio, c.destacadoFin), start = Offset.Zero, end = Offset(0f, Float.POSITIVE_INFINITY)))
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.12f, 0f),
                        radius = size.width * 0.9f,
                    ),
                    radius = size.width * 0.9f,
                    center = Offset(size.width * 0.12f, 0f),
                )
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.padding(Espacio.xl), verticalArrangement = Arrangement.spacedBy(Espacio.s), content = contenido)
        }
    }
}

/**
 * Título de una tarjeta o de un bloque, con icono y acción opcionales. Se anuncia como encabezado. El icono va pequeño
 * y en el gris de la tinta secundaria: acompaña al título, no compite con las cifras.
 */
@Composable
fun CabeceraSeccion(
    titulo: String,
    modifier: Modifier = Modifier,
    @DrawableRes icono: Int? = null,
    subtitulo: String? = null,
    accion: (@Composable () -> Unit)? = null,
) {
    // Con una acción al lado, la fila mide lo que un botón de texto, para que título y botón vayan centrados; sin ella, lo
    // que mida el título, para que no sobre aire encima de él.
    Row(modifier.fillMaxWidth().heightIn(min = if (accion != null) 32.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
        // El icono va siempre con la primera línea del título: con la letra grande (o un título largo al lado de una
        // acción) el título se parte en dos y el icono no puede quedarse flotando entre las dos líneas.
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            if (icono != null) {
                Icon(
                    painterResource(icono),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .alineadoConPrimeraLinea(MaterialTheme.typography.titleMedium, 18.dp)
                        .padding(end = 10.dp)
                        .size(18.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
        }
        accion?.invoke()
    }
}

/**
 * Vuelta desde una pantalla interior: una flecha en un círculo y el nombre de la pantalla a la que se vuelve. La
 * flecha queda alineada con el borde del contenido de debajo. Mide al menos 48 dp de alto.
 */
@Composable
fun BotonVolver(texto: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val interaccion = remember { MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = 48.dp)
            .offset(x = -Espacio.xs)
            .clip(CircleShape)
            .clickable(interaccion, ripple(), role = Role.Button, onClick = alVolver)
            .padding(start = Espacio.xs, end = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).background(colorTarjeta()).border(1.dp, Conjunta.colores.trazo, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_chevron_izquierda),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(texto, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Icono sobre una baldosa de esquinas suaves de su color, muy diluido (categorías, bancos, estados). Es el mismo
 * «squircle» en toda la app: nunca un círculo, para que se reconozca de un vistazo.
 */
@Composable
fun IconoCirculo(@DrawableRes icono: Int, color: Color, modifier: Modifier = Modifier, tamano: Dp = 40.dp, descripcion: String? = null) {
    Box(
        modifier.size(tamano).clip(RoundedCornerShape(percent = 32)).background(color.copy(alpha = if (esOscuro()) 0.18f else 0.11f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = Modifier.size(tamano * 0.52f))
    }
}

/**
 * Variación con flecha y signo (no solo color): `↑ +1.234,56 € · +5,23 %`. En [sobreDestacado] va en blanco translúcido
 * para leerse sobre el panel de tinta. Con los importes ocultos ([LocalImportesOcultos]) deja solo el porcentaje.
 */
@Composable
fun ChipVariacion(importe: Dinero, porcentaje: BigDecimal?, modifier: Modifier = Modifier, sobreDestacado: Boolean = false) {
    val c = Conjunta.colores
    val signo = java.lang.Long.signum(importe.centimos)
    val (fondo, tinta) = when {
        sobreDestacado -> Color.White.copy(alpha = 0.14f) to Color.White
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
        Row(Modifier.padding(start = if (signo != 0) 8.dp else 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (signo != 0) {
                Icon(
                    painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Box(Modifier.width(4.dp))
            }
            Text(texto, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** `+1.234,56 € · +5,23 %`, o solo el importe si no hay porcentaje. */
fun textoVariacion(importe: Dinero, porcentaje: BigDecimal?): String {
    val cifra = (if (importe.centimos > 0) "+" else "") + importe.formatear()
    return if (porcentaje == null) cifra else cifra + " · " + (if (porcentaje.signum() > 0) "+" else "") + Formato.porcentaje(porcentaje)
}

/**
 * Fila etiqueta–valor: la etiqueta en tinta secundaria a la izquierda, el valor a la derecha con cifras de ancho fijo.
 * La [destacada] (un total, lo más importante de la lista) lleva la etiqueta en tinta y el valor más grande; las dos van
 * centradas en la fila, así que una etiqueta de dos líneas no descoloca la cifra.
 */
@Composable
fun FilaDato(etiqueta: String, valor: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, destacada: Boolean = false) {
    val tipo = MaterialTheme.typography
    Row(modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            etiqueta,
            Modifier.weight(1f).padding(end = Espacio.m),
            style = if (destacada) tipo.titleSmall else tipo.bodyMedium,
            color = if (destacada) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            valor,
            style = if (destacada) tipo.titleMedium else tipo.bodyMedium,
            color = color,
            fontWeight = if (destacada) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.End,
        )
    }
}

/** Una línea finísima para separar filas dentro de una tarjeta. */
@Composable
fun Separador(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Conjunta.colores.trazo))
}

/**
 * Selector de vista (persona 1, persona 2, conjunta, total): un [Segmentado] con las cuatro. Al cambiar de vista el
 * móvil da un toque suave.
 */
@Composable
fun SelectorVista(actual: Vista, nombres: Map<Vista, String>, alElegir: (Vista) -> Unit, modifier: Modifier = Modifier) {
    val opciones = Vista.entries
    Segmentado(
        opciones = opciones.map { nombres.getValue(it) },
        elegida = opciones.indexOf(actual),
        alElegir = { alElegir(opciones[it]) },
        modifier = modifier,
    )
}

/**
 * El control segmentado de la app: un carril con las [opciones] a partes iguales y una pastilla que se desliza a la
 * [elegida]. Para elegir una de pocas cosas hermanas (la vista, un periodo, un modo de un gráfico). Cada opción mide
 * 40 dp de alto (48 con el margen del carril) y es una opción de un grupo para los lectores de pantalla; con
 * [descripciones], cada una se anuncia con la suya (p. ej. «el último mes» en vez de «1M»).
 */
@Composable
fun Segmentado(
    opciones: List<String>,
    elegida: Int,
    alElegir: (Int) -> Unit,
    modifier: Modifier = Modifier,
    descripciones: List<String>? = null,
) {
    val haptico = LocalHapticFeedback.current
    val oscuro = esOscuro()
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(if (oscuro) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
    ) {
        val ancho = maxWidth / opciones.size.coerceAtLeast(1)
        val x by animateDpAsState(ancho * elegida.coerceAtLeast(0), tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "pastilla")
        val pastilla = if (oscuro) MaterialTheme.colorScheme.surfaceBright else MaterialTheme.colorScheme.surfaceContainerLowest
        val borde = if (oscuro) Color.Transparent else Conjunta.colores.trazo
        // La pastilla se pinta detrás de la fila: así mide lo que mida la fila, también con la letra grande.
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (elegida < 0) return@drawBehind
                    val esquina = CornerRadius(size.height / 2)
                    val origen = Offset(x.toPx(), 0f)
                    val medida = Size(ancho.toPx(), size.height)
                    drawRoundRect(pastilla, origen, medida, esquina)
                    drawRoundRect(borde, origen, medida, esquina, style = Stroke(1.dp.toPx()))
                }
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            opciones.forEachIndexed { i, texto ->
                val esta = i == elegida
                val color by animateColorAsState(
                    if (esta) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(Movimiento.CORTO),
                    label = "texto",
                )
                val descripcion = descripciones?.getOrNull(i)
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(CircleShape)
                        // Sin ripple: lo que responde al dedo es la pastilla, que se desliza.
                        .selectable(selected = esta, interactionSource = null, indication = null, role = Role.RadioButton) {
                            if (!esta) {
                                haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                alElegir(i)
                            }
                        }
                        .then(if (descripcion != null) Modifier.semantics { contentDescription = descripcion } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        texto,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (esta) FontWeight.SemiBold else FontWeight.Medium,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

/**
 * El chip de elegir de toda la app (periodo, titular, filtros): una pastilla con borde fino; la elegida, en el verde de
 * la marca y con una marca de verificación, para que no dependa solo del color.
 */
@Composable
fun ChipOpcion(texto: String, elegida: Boolean, alElegir: () -> Unit, modifier: Modifier = Modifier, activa: Boolean = true) {
    FilterChip(
        selected = elegida,
        onClick = alElegir,
        modifier = modifier.heightIn(min = 36.dp),
        enabled = activa,
        label = { Text(texto, maxLines = 1, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (elegida) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colorTarjeta(),
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = activa,
            selected = elegida,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = Color.Transparent,
            borderWidth = 1.dp,
        ),
    )
}

/**
 * Una barra de composición: las [partes] (fracción de 0 a 1 y su color) una detrás de otra, con un hueco entre ellas.
 * Para decir de un vistazo de qué está hecho un total (cuentas frente a cartera). Decorativa: lo que dice va escrito al
 * lado.
 */
@Composable
fun BarraComposicion(partes: List<Pair<Float, Color>>, modifier: Modifier = Modifier, alto: Dp = 8.dp) {
    val visibles = partes.filter { it.first > 0f }
    Row(modifier.fillMaxWidth().height(alto), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        visibles.forEach { (fraccion, color) ->
            val animada by animateFloatAsState(fraccion, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada), label = "parte")
            Box(Modifier.weight(animada.coerceAtLeast(0.001f)).fillMaxHeight().clip(CircleShape).background(color))
        }
    }
}

/**
 * Una barra de progreso de la app (presupuestos, objetivos, colchón): una pista redonda del mismo color muy diluido y lo
 * hecho encima, que crece desde cero al aparecer. [fraccion] va de 0 a 1. Se anuncia como progreso.
 */
@Composable
fun BarraProgreso(fraccion: Float, color: Color, modifier: Modifier = Modifier, alto: Dp = 8.dp) {
    val objetivo = fraccion.coerceIn(0f, 1f)
    val avance = remember { Animatable(0f) }
    LaunchedEffect(objetivo) { avance.animateTo(objetivo, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    Box(
        modifier
            .fillMaxWidth()
            .height(alto)
            .clip(CircleShape)
            // La pista, apenas teñida: en oscuro, más tenue, para que una barra a cero no parezca llena.
            .background(color.copy(alpha = if (esOscuro()) 0.14f else 0.13f))
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(objetivo, 0f..1f) },
    ) {
        Box(Modifier.fillMaxWidth(avance.value).fillMaxHeight().clip(CircleShape).background(color))
    }
}

/** Nombres de las cuatro vistas con los nombres de las personas. */
@Composable
fun nombresVista(nombre: (Persona) -> String): Map<Vista, String> = mapOf(
    Vista.P1 to nombre(Persona.P1),
    Vista.P2 to nombre(Persona.P2),
    Vista.CONJUNTA to stringResource(R.string.diseno_vista_conjunta),
    Vista.TOTAL to stringResource(R.string.diseno_vista_total),
)
