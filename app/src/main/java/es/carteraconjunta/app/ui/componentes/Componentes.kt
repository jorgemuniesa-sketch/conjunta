package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.EstiloImporte
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.Noche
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

/** Saca lo que lleva hasta los dos bordes de su tarjeta (o de la pantalla), cruzando el margen: los gráficos y lo que se toca entero. */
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

/** true dentro de una [Tarjeta]: lo de dentro no vuelve a hacer caja, y sus bloques van un punto por encima de ella. */
val LocalEnTarjeta = compositionLocalOf { false }

/**
 * Una tarjeta: el bloque redondo que lleva cada cosa. Lo de dentro empieza en su margen; con [relleno] a cero, el margen lo
 * pone cada fila, y así su ripple llega a los bordes. Con [alTocar] entera es un botón. Con [fondo], un bloque de color. Una
 * tarjeta dentro de otra no se dibuja: solo agrupa.
 */
@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    alTocar: (() -> Unit)? = null,
    relleno: Dp = Espacio.relleno,
    separacion: Dp = Espacio.m,
    fondo: Color = Color.Unspecified,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    val dentro = LocalEnTarjeta.current
    val caja = when {
        dentro && fondo.isUnspecified -> modifier.fillMaxWidth().then(if (relleno == 0.dp) Modifier.aSangre() else Modifier)
        else -> modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(fondo.takeOrElse { colorTarjeta() })
    }
    val tocable = if (alTocar == null) caja else caja.clickable(role = Role.Button, onClick = alTocar)
    val margenes = when {
        dentro && fondo.isUnspecified -> PaddingValues(0.dp)
        relleno == 0.dp -> PaddingValues(vertical = Espacio.s)
        else -> PaddingValues(Espacio.relleno)
    }
    CompositionLocalProvider(LocalEnTarjeta provides true, LocalContentColor provides if (fondo.isUnspecified) MaterialTheme.colorScheme.onSurface else Noche) {
        Column(tocable.padding(margenes), verticalArrangement = Arrangement.spacedBy(separacion), content = contenido)
    }
}

/**
 * Una fila de una lista larga que, con sus vecinas, forma una [Tarjeta] sin pintarlas todas a la vez: la [primera] lleva las
 * esquinas de arriba y la [ultima] las de abajo.
 */
@Composable
fun TrozoDeTarjeta(primera: Boolean, ultima: Boolean, modifier: Modifier = Modifier, contenido: @Composable ColumnScope.() -> Unit) {
    val recta = CornerSize(0.dp)
    val entera = MaterialTheme.shapes.large
    val forma = entera.copy(
        topStart = if (primera) entera.topStart else recta,
        topEnd = if (primera) entera.topEnd else recta,
        bottomStart = if (ultima) entera.bottomStart else recta,
        bottomEnd = if (ultima) entera.bottomEnd else recta,
    )
    CompositionLocalProvider(LocalEnTarjeta provides true) {
        Column(
            modifier.fillMaxWidth().clip(forma).background(colorTarjeta())
                .padding(top = if (primera) Espacio.s else 0.dp, bottom = if (ultima) Espacio.s else 0.dp),
            content = contenido,
        )
    }
}

/** El fondo de una tarjeta y de lo que flota (una hoja, un diálogo). */
@Composable
@ReadOnlyComposable
fun colorTarjeta(): Color = MaterialTheme.colorScheme.surfaceContainerLow

/** Un punto por encima de la tarjeta: el fondo de un bloque que va dentro de ella. */
@Composable
@ReadOnlyComposable
fun colorBaldosa(): Color = MaterialTheme.colorScheme.surfaceContainer

/** El fondo de un bloque pequeño (una pastilla, una ficha): sobre la pantalla, el de una tarjeta; dentro de una, un punto por encima. */
@Composable
@ReadOnlyComposable
fun colorDePieza(): Color = if (LocalEnTarjeta.current) colorBaldosa() else colorTarjeta()

/**
 * El título de una tarjeta. Se anuncia como encabezado. A la derecha, si la hay, su [accion]. Con [subtitulo], una línea en
 * gris que dice de qué o de cuándo es.
 */
@Composable
fun CabeceraSeccion(titulo: String, modifier: Modifier = Modifier, subtitulo: String? = null, accion: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = Espacio.s, bottom = if (subtitulo == null) Espacio.xs else Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                titulo,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitulo != null) {
                Text(subtitulo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (accion != null) Box(Modifier.sinDarAlto()) { accion() }
    }
}

/**
 * Para la acción de una cabecera: sus 48 dp de alto, que pide el dedo, se salen por arriba y por abajo en vez de empujar lo
 * de debajo. Así un título con acción queda como los que no la tienen.
 */
private fun Modifier.sinDarAlto(): Modifier = layout { medible, restricciones ->
    val colocable = medible.measure(restricciones.copy(minHeight = 0))
    val alto = minOf(colocable.height, 24.dp.roundToPx())
    layout(colocable.width, alto) { colocable.place(0, (alto - colocable.height) / 2) }
}

/** Una tarjeta hecha de filas (las de un [FilaLibro] o un menú): su título y, debajo, las filas. */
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

/**
 * La vuelta de una pantalla interior: un botón redondo con la flecha, en la esquina de arriba. [texto], el nombre de la
 * pantalla a la que se vuelve, es lo que dice a quien no la ve.
 */
@Composable
fun BotonVolver(texto: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    BotonRedondo(R.drawable.ic_chevron_izquierda, texto, modifier.padding(end = Espacio.m), alPulsar = alVolver)
}

/** Un botón redondo de una cabecera: su icono sobre un círculo del color de las tarjetas. [descripcion] es lo que hace. */
@Composable
fun BotonRedondo(
    @DrawableRes icono: Int,
    descripcion: String,
    modifier: Modifier = Modifier,
    activo: Boolean = true,
    fondo: Color = colorDePieza(),
    alPulsar: () -> Unit,
) {
    val interaccion = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(48.dp)
            .pulsable(interaccion, 0.92f)
            .clip(CircleShape)
            .background(fondo)
            .clickable(interaccion, ripple(), enabled = activo, role = Role.Button, onClick = alPulsar)
            .semantics {
                // Un lector de pantalla lee la descripción; el texto es para buscarlo por su nombre, como a cualquier botón.
                contentDescription = descripcion
                text = AnnotatedString(descripcion)
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icono),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (activo) 1f else 0.3f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/** El lado de la ficha de un icono delante de una fila: así todos los textos empiezan en la misma vertical. */
internal val ANCHO_ICONO = 44.dp

/** Lo que hay entre esa ficha y el nombre de la fila. */
internal val SEPARACION_ICONO = 14.dp

/** La ficha de color de un icono: un cuadrado redondo con su bloque y el icono encima, en [Noche]. Decorativa: lo dice el texto de al lado. */
@Composable
fun FichaIcono(@DrawableRes icono: Int, bloque: Color, modifier: Modifier = Modifier, lado: Dp = ANCHO_ICONO, tinta: Color = Noche) {
    Box(modifier.size(lado).clip(RoundedCornerShape(lado * 0.36f)).background(bloque), contentAlignment = Alignment.Center) {
        Icon(painterResource(icono), contentDescription = null, tint = tinta, modifier = Modifier.size(lado * 0.52f))
    }
}

/** Una ficha con unas [letras] en vez de un icono: las iniciales de un ETF o de una persona, o un día. */
@Composable
fun FichaLetras(letras: String, bloque: Color, modifier: Modifier = Modifier, lado: Dp = ANCHO_ICONO, tinta: Color = Noche) {
    // No crece con la letra del móvil: es un dibujo, y su texto va escrito al lado.
    val tamano = with(LocalDensity.current) { (lado * 0.34f).toSp() }
    Box(modifier.size(lado).clip(RoundedCornerShape(lado * 0.36f)).background(bloque).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(letras, style = EstiloImporte.copy(fontSize = tamano, lineHeight = tamano), color = tinta, maxLines = 1, softWrap = false)
    }
}

/** La ficha de un día: el número grande y, debajo, en pequeño, [debajo] («mar», «ene»). Se lee con su fila. */
@Composable
fun FichaDia(numero: Int, debajo: String, modifier: Modifier = Modifier, bloque: Color = colorDePieza(), tinta: Color = LocalContentColor.current) {
    Column(
        modifier.widthIn(min = ANCHO_ICONO).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(bloque).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(numero.toString(), style = EstiloImporte, color = tinta, maxLines = 1)
        Text(debajo, style = MaterialTheme.typography.labelSmall, color = tinta.copy(alpha = 0.72f), maxLines = 1)
    }
}

/** La ficha de una persona: su inicial sobre su color. */
@Composable
fun FichaPersona(persona: Persona, nombre: String, modifier: Modifier = Modifier, lado: Dp = ANCHO_ICONO) =
    FichaLetras(nombre.trim().take(1).uppercase(), Conjunta.colores.de(if (persona == Persona.P1) Vista.P1 else Vista.P2), modifier, lado)

/** Un icono delante de una fila, en su [color], sobre una ficha discreta. [tamano] es el lado de la ficha. */
@Composable
fun IconoCirculo(@DrawableRes icono: Int, color: Color, modifier: Modifier = Modifier, tamano: Dp = 40.dp, descripcion: String? = null) {
    Box(modifier.size(tamano).clip(RoundedCornerShape(tamano * 0.36f)).background(colorDePieza()), contentAlignment = Alignment.Center) {
        Icon(painterResource(icono), contentDescription = descripcion, tint = color, modifier = Modifier.size(tamano * 0.52f))
    }
}

/** Una pastilla pequeña que dice algo de una cifra («1.280 € menos de lo habitual»): su icono y su texto sobre [fondo]. */
@Composable
fun Pastilla(texto: String, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null, fondo: Color = Noche, tinta: Color = if (fondo == Noche) Color.White else Noche) {
    Row(
        modifier.clip(RoundedCornerShape(18.dp)).background(fondo).heightIn(min = 34.dp).padding(start = if (icono == null) 13.dp else 10.dp, end = 13.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icono != null) Icon(painterResource(icono), contentDescription = null, tint = tinta, modifier = Modifier.size(18.dp))
        Text(texto, style = MaterialTheme.typography.labelLarge, color = tinta)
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

/** Una línea finísima para separar bloques dentro de una tarjeta. */
@Composable
fun Separador(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Conjunta.colores.trazo))
}

/**
 * De quién es lo que se mira: total, cada persona o la conjunta. La elegida va en su color, en una pastilla que se desliza
 * hasta ella, y la pantalla entera se tiñe de lo mismo. Al cambiar, el móvil da un toque suave.
 */
@Composable
fun SelectorVista(actual: Vista, nombres: Map<Vista, String>, alElegir: (Vista) -> Unit, modifier: Modifier = Modifier) {
    PastillasQueDeslizan(
        VISTAS_EN_ORDEN.map { nombres.getValue(it) },
        VISTAS_EN_ORDEN.indexOf(actual),
        { alElegir(VISTAS_EN_ORDEN[it]) },
        modifier,
        color = Conjunta.colores.de(actual),
    )
}

/**
 * El [SelectorVista] de una pantalla, fijo encima de lo que se desplaza: se cambia de vista desde cualquier sitio. Lo que
 * va debajo lleva [nieblaArriba], y arriba, el hueco que falta hasta el de siempre ([Espacio.bajoSelector]).
 */
@Composable
fun SelectorVistaFijo(actual: Vista, nombres: Map<Vista, String>, alElegir: (Vista) -> Unit, modifier: Modifier = Modifier) =
    SelectorVista(actual, nombres, alElegir, modifier.padding(horizontal = Espacio.margen).padding(bottom = Espacio.xs))

/**
 * Lo que se desplaza se desvanece al llegar arriba, donde hay algo fijo, en vez de cortarse a cuchillo: como abajo, al
 * llegar a la barra de las pestañas. Sin desplazar no hay nada que desvanecer.
 */
@Composable
fun Modifier.nieblaArriba(estado: ScrollableState): Modifier {
    val fondo = MaterialTheme.colorScheme.background
    return drawWithContent {
        drawContent()
        if (estado.canScrollBackward) {
            val niebla = 16.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(fondo, fondo.copy(alpha = 0f)), endY = niebla), size = Size(size.width, niebla))
        }
    }
}

/** El total primero, que es con lo que se abre la app; después, cada uno y lo de los dos. */
private val VISTAS_EN_ORDEN = listOf(Vista.TOTAL, Vista.P1, Vista.P2, Vista.CONJUNTA)

/**
 * Para elegir una de pocas cosas hermanas (un periodo, un modo de un gráfico): sus nombres en fila, con la elegida en una
 * pastilla del color de la vista que se desliza hasta ella. Con [descripciones], cada una se anuncia con la suya («el último
 * mes» en vez de «1M»).
 */
@Composable
fun Segmentado(
    opciones: List<String>,
    elegida: Int,
    alElegir: (Int) -> Unit,
    modifier: Modifier = Modifier,
    descripciones: List<String>? = null,
) = PastillasQueDeslizan(opciones, elegida, alElegir, modifier, descripciones, Conjunta.colores.bloque)

/** El control de [SelectorVista] y de [Segmentado]: cada opción mide 48 dp de alto y es una de un grupo para los lectores de pantalla. */
@Composable
private fun PastillasQueDeslizan(
    opciones: List<String>,
    elegida: Int,
    alElegir: (Int) -> Unit,
    modifier: Modifier = Modifier,
    descripciones: List<String>? = null,
    color: Color,
) {
    val haptico = LocalHapticFeedback.current
    val fondo by animateColorAsState(color, tween(Movimiento.MEDIO), label = "color")
    val aire = 4.dp
    BoxWithConstraints(modifier.fillMaxWidth().clip(CircleShape).background(colorDePieza())) {
        val ancho = (maxWidth - aire * 2) / opciones.size.coerceAtLeast(1)
        val x by animateDpAsState(ancho * elegida.coerceAtLeast(0), spring(dampingRatio = 0.82f, stiffness = 480f), label = "pastilla")
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = aire)
                .drawBehind {
                    if (elegida < 0) return@drawBehind
                    val hueco = aire.toPx()
                    val alto = size.height - 2 * hueco
                    drawRoundRect(fondo, Offset(x.toPx(), hueco), Size(ancho.toPx(), alto), CornerRadius(alto / 2))
                }
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            opciones.forEachIndexed { i, texto ->
                val esta = i == elegida
                val descripcion = descripciones?.getOrNull(i)
                val tinta by animateColorAsState(if (esta) Noche else MaterialTheme.colorScheme.onSurfaceVariant, tween(Movimiento.MEDIO), label = "tinta")
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(CircleShape)
                        .selectable(selected = esta, interactionSource = null, indication = null, role = Role.RadioButton) {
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
                        Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        style = estilo.copy(color = tinta, textAlign = TextAlign.Center),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                    )
                }
            }
        }
    }
}

/**
 * El chip de elegir de toda la app (titular, filtros): una pastilla; la elegida, en el color de la vista y con una marca de
 * verificación, para que no dependa solo del color.
 */
@Composable
fun ChipOpcion(texto: String, elegida: Boolean, alElegir: () -> Unit, modifier: Modifier = Modifier, activa: Boolean = true) {
    FilterChip(
        selected = elegida,
        onClick = alElegir,
        modifier = modifier.heightIn(min = 44.dp),
        enabled = activa,
        label = { Text(texto, maxLines = 1, style = MaterialTheme.typography.labelLarge) },
        leadingIcon = if (elegida) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
        } else {
            null
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colorDePieza(),
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = Conjunta.colores.bloque,
            selectedLabelColor = Noche,
            selectedLeadingIconColor = Noche,
        ),
        border = null,
    )
}

/**
 * Lo hecho frente a lo que falta (un tope de gasto, un objetivo, el colchón): una barra redonda que crece desde cero al
 * aparecer. [fraccion] va de 0 a 1. Con [marca] (también de 0 a 1), una muesca que dice por dónde se suele ir. Se anuncia
 * como progreso.
 */
@Composable
fun BarraProgreso(fraccion: Float, color: Color, modifier: Modifier = Modifier, alto: Dp = 12.dp, marca: Float? = null) {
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
                val redondo = CornerRadius(size.height / 2)
                drawRoundRect(pista, cornerRadius = redondo)
                // Con algo hecho, por poco que sea, se ve al menos un punto.
                if (avance.value > 0f) drawRoundRect(color, size = Size((size.width * avance.value).coerceAtLeast(size.height), size.height), cornerRadius = redondo)
                if (marca != null) {
                    val ancho = 3.dp.toPx()
                    val sale = 4.dp.toPx()
                    val x = (size.width * marca.coerceIn(0f, 1f) - ancho / 2).coerceIn(0f, size.width - ancho)
                    drawRoundRect(muesca, Offset(x, -sale), Size(ancho, size.height + 2 * sale), CornerRadius(ancho / 2))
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
