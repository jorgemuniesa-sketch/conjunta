package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.ColoresConjunta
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
 * Lo que hace al pulsar algo grande (una fila, un botón): encoge un pelo mientras el dedo está encima, como un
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

/** Saca lo que lleva hasta los dos bordes de la pantalla, cruzando el margen: las rayas, los gráficos y lo que se toca entero. */
fun Modifier.aSangre(margen: Dp = Espacio.margen): Modifier = layout { medible, restricciones ->
    val fuera = margen.roundToPx()
    if (!restricciones.hasBoundedWidth) {
        val suelto = medible.measure(restricciones)
        return@layout layout(suelto.width, suelto.height) { suelto.place(0, 0) }
    }
    val ancho = restricciones.maxWidth + 2 * fuera
    val colocable = medible.measure(restricciones.copy(minWidth = ancho, maxWidth = ancho))
    layout(restricciones.maxWidth, colocable.height) { colocable.place(-fuera, 0) }
}

/** Llega solo hasta el borde derecho: lo que se desliza a lo ancho se va por el canto de la pantalla, no se corta en el margen. */
fun Modifier.hastaElBorde(margen: Dp = Espacio.margen): Modifier = layout { medible, restricciones ->
    val ancho = if (restricciones.hasBoundedWidth) restricciones.maxWidth + margen.roundToPx() else restricciones.maxWidth
    val colocable = medible.measure(restricciones.copy(minWidth = 0, maxWidth = ancho))
    layout(colocable.width.coerceAtMost(restricciones.maxWidth), colocable.height) { colocable.placeRelative(0, 0) }
}

/**
 * Una sección de la pantalla, sin caja: va sobre el papel, de borde a borde, y la abre la raya de su [CabeceraSeccion]. Lo
 * de dentro empieza en el margen; con [relleno] a cero, el margen lo pone cada fila, y así su ripple y sus líneas llegan a
 * los bordes. Con [alTocar] entera es un botón.
 */
@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    alTocar: (() -> Unit)? = null,
    relleno: Dp = Espacio.relleno,
    separacion: Dp = Espacio.m,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.fillMaxWidth().aSangre()
    val tocable = if (alTocar == null) base else base.clickable(role = Role.Button, onClick = alTocar).padding(vertical = Espacio.s)
    // Lo de dentro va en tinta aunque la sección esté sobre otra superficie (una hoja, un diálogo): como una Surface.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            tocable.padding(horizontal = if (relleno == 0.dp) 0.dp else Espacio.margen),
            verticalArrangement = Arrangement.spacedBy(separacion),
            content = contenido,
        )
    }
}

/** El fondo de lo que flota (una hoja, un diálogo): el papel; de noche, un punto más claro para que se despegue. */
@Composable
@ReadOnlyComposable
fun colorTarjeta(): Color = MaterialTheme.colorScheme.surfaceContainerLow

/** El gris apenas visible de un bloque dentro de una sección, cuando de verdad hace falta agrupar. Se usa poco. */
@Composable
@ReadOnlyComposable
fun colorBaldosa(): Color = MaterialTheme.colorScheme.surfaceContainer

/**
 * Abre una sección: su título y, debajo, una raya de tinta de borde a borde. Se anuncia como encabezado. A la derecha, si
 * la hay, su [accion]. Con [subtitulo], una línea en gris que dice de qué o de cuándo es.
 */
@Composable
fun CabeceraSeccion(
    titulo: String,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    accion: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(Espacio.m), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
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
            if (accion != null) Box(Modifier.sinDarAlto()) { accion() }
        }
        Raya()
    }
}

/**
 * Para la acción de una cabecera: sus 48 dp de alto, que pide el dedo, se salen por arriba y por abajo en vez de separar el
 * título de su raya. Así un título con acción queda como los que no la tienen.
 */
private fun Modifier.sinDarAlto(): Modifier = layout { medible, restricciones ->
    val colocable = medible.measure(restricciones.copy(minHeight = 0))
    val alto = minOf(colocable.height, 24.dp.roundToPx())
    layout(colocable.width, alto) { colocable.place(0, (alto - colocable.height) / 2) }
}

/**
 * Una sección hecha de filas (las de un [FilaLibro] o un menú): su título sobre la raya y, debajo, las filas de borde a
 * borde, una detrás de otra.
 */
@Composable
fun Seccion(
    titulo: String,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    accion: (@Composable () -> Unit)? = null,
    filas: @Composable ColumnScope.() -> Unit,
) {
    Tarjeta(modifier, relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(titulo, Modifier.padding(horizontal = Espacio.margen), subtitulo = subtitulo, accion = accion)
        filas()
    }
}

/** La raya de tinta que abre una sección o cierra una suma, de borde a borde. */
@Composable
fun Raya(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().aSangre().height(1.5.dp).background(Conjunta.colores.raya))
}

/**
 * La vuelta de una pantalla interior: la flecha, en la esquina de arriba. [texto], el nombre de la pantalla a la que se
 * vuelve, es lo que dice a quien no la ve. Va en el margen: su punta cae en la vertical en la que empieza todo lo de debajo,
 * y el título que la sigue, en la de los nombres de las filas con icono. Lo que se toca llega hasta el borde.
 */
@Composable
fun BotonVolver(texto: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val enSuSitio = Modifier.layout { medible, restricciones ->
        val boton = medible.measure(restricciones.copy(minWidth = 0, minHeight = 0))
        layout((ANCHO_ICONO + SEPARACION_ICONO).roundToPx(), boton.height) { boton.place(-Espacio.margen.roundToPx(), 0) }
    }
    IconButton(alVolver, modifier.then(enSuSitio).semantics { text = AnnotatedString(texto) }) {
        Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
    }
}

/** El sitio de un icono delante de una fila: así todos los textos empiezan en la misma vertical. */
internal val ANCHO_ICONO = 28.dp

/** Lo que hay entre ese sitio y el nombre de la fila. */
internal val SEPARACION_ICONO = 10.dp

/** Un icono delante de una fila, en su [color]. [tamano] es el alto que ocupa en la fila. */
@Composable
fun IconoCirculo(@DrawableRes icono: Int, color: Color, modifier: Modifier = Modifier, tamano: Dp = 40.dp, descripcion: String? = null) {
    Box(modifier.width(maxOf(ANCHO_ICONO, tamano * 0.6f)).heightIn(min = minOf(tamano, 32.dp)), contentAlignment = Alignment.CenterStart) {
        Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = Modifier.size(maxOf(20.dp, tamano * 0.56f)))
    }
}

/**
 * Lo que ha ganado o perdido la cartera, con flecha y signo (no solo color): `↑ +1.234,56 € · +5,23 %`. Con los importes
 * ocultos ([LocalImportesOcultos]) deja solo el porcentaje.
 */
@Composable
fun ChipVariacion(importe: Dinero, porcentaje: BigDecimal?, modifier: Modifier = Modifier) {
    val c = Conjunta.colores
    val signo = java.lang.Long.signum(importe.centimos)
    val tinta = when {
        signo > 0 -> c.positivo
        signo < 0 -> c.negativo
        else -> MaterialTheme.colorScheme.onSurfaceVariant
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
    Row(modifier.clearAndSetSemantics { contentDescription = descripcion }, verticalAlignment = Alignment.CenterVertically) {
        if (signo != 0) {
            Icon(
                painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
                contentDescription = null,
                tint = tinta,
                modifier = Modifier.padding(end = 4.dp).size(16.dp),
            )
        }
        Text(texto, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = tinta, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** `+1.234,56 € · +5,23 %`, o solo el importe si no hay porcentaje. */
fun textoVariacion(importe: Dinero, porcentaje: BigDecimal?): String {
    val cifra = (if (importe.centimos > 0) "+" else "") + importe.formatear()
    return if (porcentaje == null) cifra else cifra + " · " + (if (porcentaje.signum() > 0) "+" else "") + Formato.porcentaje(porcentaje)
}

/** Una línea finísima para separar filas dentro de una tarjeta. */
@Composable
fun Separador(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Conjunta.colores.trazo))
}

/**
 * De quién es lo que se mira: total, cada persona o la conjunta, cada una con sus círculos y su nombre. La elegida lleva
 * debajo una raya de su tinta (la del total, de las dos), la misma con la que se tiñe la pantalla. Al cambiar, el móvil da
 * un toque suave.
 */
@Composable
fun SelectorVista(actual: Vista, nombres: Map<Vista, String>, alElegir: (Vista) -> Unit, modifier: Modifier = Modifier) {
    val haptico = LocalHapticFeedback.current
    val c = Conjunta.colores
    Row(modifier.fillMaxWidth().drawBehind { drawRect(c.trazo, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.selectableGroup()) {
        VISTAS_EN_ORDEN.forEach { vista ->
            val esta = vista == actual
            val apagado by animateFloatAsState(if (esta) 1f else 0.45f, tween(Movimiento.CORTO), label = "circulos")
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .drawBehind { if (esta) rayaDeVista(vista, c) }
                    .selectable(selected = esta, interactionSource = null, indication = ripple(), role = Role.RadioButton) {
                        if (!esta) {
                            haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            alElegir(vista)
                        }
                    }
                    .padding(top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Circulos(vista, Modifier.graphicsLayer { alpha = apagado })
                // Con la letra muy grande el nombre se encoge lo justo para caber: nunca «Conju…».
                val estilo = MaterialTheme.typography.labelMedium
                BasicText(
                    nombres.getValue(vista),
                    Modifier.padding(horizontal = 2.dp),
                    style = estilo.copy(
                        fontWeight = if (esta) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (esta) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                )
            }
        }
    }
}

/** El total primero, que es con lo que se abre la app; después, cada uno y lo de los dos. */
private val VISTAS_EN_ORDEN = listOf(Vista.TOTAL, Vista.P1, Vista.P2, Vista.CONJUNTA)

/** La raya de la vista elegida, abajo del todo: de su tinta o, en el total, mitad de una y mitad de otra. */
internal fun DrawScope.rayaDeVista(vista: Vista, c: ColoresConjunta, grueso: Dp = 3.dp, arriba: Boolean = false) {
    val alto = grueso.toPx()
    val y = if (arriba) 0f else size.height - alto
    val (izquierda, derecha) = when (vista) {
        Vista.P1 -> c.uno to c.uno
        Vista.P2 -> c.dos to c.dos
        Vista.CONJUNTA -> c.ambos to c.ambos
        Vista.TOTAL -> c.uno to c.dos
    }
    drawRect(izquierda, Offset(0f, y), Size(size.width / 2f, alto))
    drawRect(derecha, Offset(size.width / 2f, y), Size(size.width / 2f, alto))
}

/**
 * Para elegir una de pocas cosas hermanas (un periodo, un modo de un gráfico): sus nombres en fila sobre una línea fina,
 * con la elegida en negrita y una raya de la tinta de la vista que se desliza hasta ella. Cada una mide 48 dp de alto y es
 * una opción de un grupo para los lectores de pantalla; con [descripciones], se anuncia con la suya («el último mes» en
 * vez de «1M»).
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
    val c = Conjunta.colores
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val ancho = maxWidth / opciones.size.coerceAtLeast(1)
        val x by animateDpAsState(ancho * elegida.coerceAtLeast(0), tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "raya")
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    val fina = 1.dp.toPx()
                    drawRect(c.trazo, Offset(0f, size.height - fina), Size(size.width, fina))
                    if (elegida >= 0) drawRect(c.acento, Offset(x.toPx(), size.height - 3.dp.toPx()), Size(ancho.toPx(), 3.dp.toPx()))
                }
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            opciones.forEachIndexed { i, texto ->
                val esta = i == elegida
                val descripcion = descripciones?.getOrNull(i)
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(selected = esta, interactionSource = null, indication = ripple(), role = Role.RadioButton) {
                            if (!esta) {
                                haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                alElegir(i)
                            }
                        }
                        .then(if (descripcion != null) Modifier.semantics { contentDescription = descripcion } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    // Con la letra grande el nombre se encoge lo justo para caber entero: nunca «Mías y conju…».
                    val estilo = MaterialTheme.typography.labelLarge
                    BasicText(
                        texto,
                        Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                        style = estilo.copy(
                            fontWeight = if (esta) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (esta) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
}

/**
 * El chip de elegir de toda la app (titular, filtros): un recuadro de borde fino; el elegido, relleno y con una marca de
 * verificación, para que no dependa solo del color.
 */
@Composable
fun ChipOpcion(texto: String, elegida: Boolean, alElegir: () -> Unit, modifier: Modifier = Modifier, activa: Boolean = true) {
    FilterChip(
        selected = elegida,
        onClick = alElegir,
        modifier = modifier.heightIn(min = 40.dp),
        enabled = activa,
        label = { Text(texto, maxLines = 1, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (elegida) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        shape = MaterialTheme.shapes.small,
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
 * De qué está hecho un total: las [partes] (fracción de 0 a 1 y su color) una detrás de otra, separadas por un filo de
 * papel. Decorativa: lo que dice va escrito al lado.
 */
@Composable
fun BarraComposicion(partes: List<Pair<Float, Color>>, modifier: Modifier = Modifier, alto: Dp = 24.dp) {
    val visibles = partes.filter { it.first > 0f }
    Row(modifier.fillMaxWidth().height(alto), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        visibles.forEach { (fraccion, color) ->
            val animada by animateFloatAsState(fraccion, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada), label = "parte")
            Box(Modifier.weight(animada.coerceAtLeast(0.001f)).fillMaxHeight().background(color))
        }
    }
}

/**
 * Lo hecho frente a lo que falta (un tope de gasto, un objetivo, el colchón): una barra fina a escuadra que crece desde
 * cero al aparecer. [fraccion] va de 0 a 1. Con [marca] (también de 0 a 1), una muesca que dice por dónde se suele ir. Se
 * anuncia como progreso.
 */
@Composable
fun BarraProgreso(fraccion: Float, color: Color, modifier: Modifier = Modifier, alto: Dp = 6.dp, marca: Float? = null) {
    val objetivo = fraccion.coerceIn(0f, 1f)
    val avance = remember { Animatable(0f) }
    LaunchedEffect(objetivo) { avance.animateTo(objetivo, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val pista = Conjunta.colores.hueco
    val muesca = Conjunta.colores.raya
    Box(
        modifier
            .fillMaxWidth()
            .height(alto)
            .drawBehind {
                drawRect(pista)
                drawRect(color, size = Size(size.width * avance.value, size.height))
                if (marca != null) {
                    val ancho = 2.dp.toPx()
                    val sale = 4.dp.toPx()
                    val x = (size.width * marca.coerceIn(0f, 1f) - ancho / 2).coerceIn(0f, size.width - ancho)
                    drawRect(muesca, Offset(x, -sale), Size(ancho, size.height + 2 * sale))
                }
            }
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(objetivo, 0f..1f) },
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
