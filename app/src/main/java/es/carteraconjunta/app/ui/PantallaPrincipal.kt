package es.carteraconjunta.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.app.ui.componentes.InterioresAbiertos
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.LocalInterioresAbiertos
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.pantallas.PestanaEntrada

private enum class Pestana(@StringRes val titulo: Int, @DrawableRes val icono: Int) {
    INICIO(R.string.inicio, R.drawable.ic_inicio),
    MOVIMIENTOS(R.string.movimientos, R.drawable.ic_movimientos),
    CARTERA(R.string.cartera, R.drawable.ic_cartera),
    AJUSTES(R.string.ajustes, R.drawable.ic_ajustes),
    ;

    companion object {
        fun de(entrada: PestanaEntrada): Pestana = when (entrada) {
            PestanaEntrada.INICIO -> INICIO
            PestanaEntrada.MOVIMIENTOS -> MOVIMIENTOS
            PestanaEntrada.CARTERA -> CARTERA
        }
    }
}

/**
 * La app ya desbloqueada y configurada: la cabecera de la pestaña arriba, cuatro pestañas abajo y el contenido de cada
 * una, que cambia con un fundido. Las cuentas no tienen pestaña: sus saldos están en una tarjeta de Inicio y su
 * pantalla se abre desde ahí o desde Ajustes.
 *
 * Se abre con la pestaña que la persona eligió en Ajustes > Apariencia (Inicio si no eligió nada), y el botón atrás del
 * móvil vuelve a ella desde cualquier otra.
 *
 * La cabecera de Inicio lleva el ojo que tapa los importes de sus tarjetas ([LocalImportesOcultos]): se recuerda en este
 * móvil y también se cambia en Ajustes > Apariencia.
 */
@Composable
fun PantallaPrincipal(app: AppConjunta) {
    // La pestaña de entrada se lee viva: si se cambia en Ajustes, el botón atrás ya lleva a la nueva.
    val entradaGuardada by app.preferencias.pestanaEntrada.collectAsStateWithLifecycle()
    val entrada = Pestana.de(PestanaEntrada.deId(entradaGuardada))
    var pestana by rememberSaveable { mutableStateOf(entrada) }
    // La pantalla de Ajustes que está abierta (null, su menú). Vive aquí para que Inicio pueda llevar a una en concreto.
    var seccionAjustes by rememberSaveable { mutableStateOf<SeccionAjustes?>(null) }
    // Si Inicio está enseñando sus tarjetas. Con una pantalla interior abierta los importes se ven siempre, y con la
    // app aún vacía no hay ninguno: en los dos casos el ojo no pintaría nada.
    var inicioConImportes by remember { mutableStateOf(true) }
    val importesOcultos by app.preferencias.importesOcultos.collectAsStateWithLifecycle()
    // Cada pestaña conserva lo que tenía (la vista, el mes, la pantalla interior) al ir a otra y volver.
    val estados = rememberSaveableStateHolder()
    // El botón atrás del móvil vuelve a la pestaña de entrada desde cualquier otra; desde ella sale de la app.
    BackHandler(enabled = pestana != entrada) { pestana = entrada }
    // Cada vez que se entra con la app desbloqueada: se mira el buzón cifrado por si el otro móvil dejó algo y se leen
    // los bancos si la última lectura es antigua (antes lo hacía la pestaña Cuentas al abrirla).
    LaunchedEffect(Unit) {
        ProgramacionSincronizacion.alAbrir(app)
        ProgramacionBancos.alAbrir(app)
        Notificaciones.alAbrir(app)
    }
    // Tocar un widget de la pantalla de inicio del móvil lleva a su pestaña y, desde «Cuentas», a una cuenta concreta.
    val pedidaDesdeWidget by AperturaDesdeWidget.pedida.collectAsStateWithLifecycle()
    var cuentaPedida by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pedidaDesdeWidget) {
        val pedida = pedidaDesdeWidget ?: return@LaunchedEffect
        pestana = Pestana.de(pedida.pestana)
        cuentaPedida = pedida.cuenta
        AperturaDesdeWidget.atendida()
    }
    // Con una pantalla interior abierta, la cabecera de la pestaña se aparta (ver `AvisarInterior`).
    val interiores = remember { InterioresAbiertos() }
    CompositionLocalProvider(LocalInterioresAbiertos provides interiores) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Cabecera(
                    titulo = if (pestana == Pestana.INICIO) stringResource(R.string.app_name) else stringResource(pestana.titulo),
                    conLogo = pestana == Pestana.INICIO,
                    visible = interiores.cuantos == 0,
                ) {
                    if (pestana == Pestana.INICIO && inicioConImportes) {
                        BotonOcultarImportes(importesOcultos) { app.preferencias.ocultarImportes(!importesOcultos) }
                    }
                }
            },
            bottomBar = {
                BarraPestanas(pestana) { p ->
                    // Tocar Ajustes estando ya en Ajustes vuelve a su menú, como en las apps del móvil.
                    if (p == Pestana.AJUSTES && pestana == p) seccionAjustes = null
                    pestana = p
                }
            },
        ) { relleno ->
            val modificador = Modifier.padding(relleno)
            // Entre pestañas, un fundido con un leve acercamiento: son hermanas, no hay un antes y un después, así que nada
            // se desliza. La que se va desaparece deprisa y la que llega se posa despacio.
            AnimatedContent(
                targetState = pestana,
                transitionSpec = {
                    val llega = tween<Float>(Movimiento.MEDIO, delayMillis = 60, easing = Movimiento.Llegada)
                    (fadeIn(llega) + scaleIn(llega, initialScale = 0.985f)) togetherWith fadeOut(tween(90, easing = Movimiento.Salida))
                },
                label = "pestana",
            ) { actual ->
                estados.SaveableStateProvider(actual.name) {
                    when (actual) {
                        // Ocultar los importes es cosa de Inicio, que es lo que se ve al abrir la app delante de otros.
                        Pestana.INICIO -> CompositionLocalProvider(LocalImportesOcultos provides importesOcultos) {
                            PantallaPanel(
                                app,
                                modificador,
                                alAbrirMovimientos = { pestana = Pestana.MOVIMIENTOS },
                                alAbrirCartera = { pestana = Pestana.CARTERA },
                                alAbrirAjustes = { seccion ->
                                    seccionAjustes = seccion
                                    pestana = Pestana.AJUSTES
                                },
                                alTenerImportes = { inicioConImportes = it },
                                cuentaPedida = cuentaPedida,
                                alAbrirCuentaPedida = { cuentaPedida = null },
                            )
                        }
                        Pestana.MOVIMIENTOS -> PantallaMovimientos(app, modificador, alVolverAInicio = { pestana = Pestana.INICIO })
                        Pestana.CARTERA -> PantallaCartera(app, modificador)
                        Pestana.AJUSTES -> PantallaAjustes(
                            app,
                            seccionAjustes,
                            alIrA = { seccionAjustes = it },
                            modificador,
                            alAbrirCartera = { pestana = Pestana.CARTERA },
                        )
                    }
                }
            }
        }
    }
}

/**
 * La cabecera de cada pestaña: su nombre en la letra de los títulos (en Inicio, el logo y el nombre de la app) y, a la
 * derecha, sus [acciones]. Va sobre el lienzo, sin barra ni sombra, y deja sitio a la barra de estado del móvil.
 */
@Composable
private fun Cabecera(titulo: String, conLogo: Boolean, visible: Boolean, acciones: @Composable () -> Unit) {
    // Lo de la barra de estado se queda siempre: sin cabecera, lo de debajo no se mete bajo la hora.
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO)),
            exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeOut(tween(Movimiento.CORTO)),
        ) {
            FilaCabecera(titulo, conLogo, acciones)
        }
    }
}

@Composable
private fun FilaCabecera(titulo: String, conLogo: Boolean, acciones: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = Espacio.margen, end = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (conLogo) LogoConjunta(30.dp, Modifier.padding(end = Espacio.m))
        Text(
            titulo,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        acciones()
    }
}

/**
 * La barra de abajo: cuatro pestañas con su icono y su nombre siempre a la vista, y una pastilla que se desliza a la
 * elegida. Va sobre una superficie lisa con una línea finísima arriba y deja sitio a la barra de navegación del móvil.
 */
@Composable
private fun BarraPestanas(actual: Pestana, alElegir: (Pestana) -> Unit) {
    val haptico = LocalHapticFeedback.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (esOscuro()) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Separador()
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = Espacio.s),
        ) {
            val ancho = maxWidth / Pestana.entries.size
            val x by animateDpAsState(ancho * actual.ordinal, spring(dampingRatio = 0.82f, stiffness = 520f), label = "indicador")
            Box(
                Modifier
                    // Se lee al colocar, no al componer: el muelle mueve la pastilla sin volver a pintar la barra.
                    .offset { IntOffset((x + (ancho - ANCHO_INDICADOR) / 2).roundToPx(), 10.dp.roundToPx()) }
                    .size(ANCHO_INDICADOR, 32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                Pestana.entries.forEach { p ->
                    val elegida = p == actual
                    val color by animateColorAsState(
                        if (elegida) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        tween(Movimiento.CORTO),
                        label = "icono",
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 68.dp)
                            .selectable(
                                selected = elegida,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (!elegida) haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                alElegir(p)
                            }
                            .padding(top = 10.dp, bottom = Espacio.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.size(ANCHO_INDICADOR, 32.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(p.icono), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                        }
                        // Con la letra muy grande el nombre se encoge lo justo para caber entero: nunca «Movimiento…».
                        val estilo = MaterialTheme.typography.labelMedium
                        BasicText(
                            stringResource(p.titulo),
                            style = estilo.copy(
                                fontWeight = if (elegida) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                            modifier = Modifier.padding(horizontal = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

private val ANCHO_INDICADOR = 60.dp

/** El ojo de la cabecera de Inicio: abierto si los importes se ven, tachado si van tapados. Dice lo que hará al tocarlo. */
@Composable
private fun BotonOcultarImportes(ocultos: Boolean, alCambiar: () -> Unit) {
    val haptico = LocalHapticFeedback.current
    IconButton(onClick = {
        haptico.performHapticFeedback(if (ocultos) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        alCambiar()
    }) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).background(colorTarjeta()).border(1.dp, Conjunta.colores.trazo, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(ocultos, animationSpec = tween(Movimiento.MEDIO), label = "ojo") { tapados ->
                Icon(
                    painterResource(if (tapados) R.drawable.ic_importes_ocultos else R.drawable.ic_importes_visibles),
                    contentDescription = stringResource(if (tapados) R.string.inicio_mostrar_importes else R.string.inicio_ocultar_importes),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
