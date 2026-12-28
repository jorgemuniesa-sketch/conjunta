package es.carteraconjunta.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.avisos.AperturaDesdeAviso
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraDePestana
import es.carteraconjunta.app.ui.componentes.InterioresAbiertos
import es.carteraconjunta.app.ui.componentes.LocalCabecera
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.LocalInterioresAbiertos
import es.carteraconjunta.app.ui.componentes.rayaDeVista
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.PestanaEntrada

private enum class Pestana(@StringRes val titulo: Int) {
    INICIO(R.string.inicio),
    MOVIMIENTOS(R.string.movimientos),
    CARTERA(R.string.cartera),

    /** No está en la barra: se entra por la rueda de la cabecera, y de ella se vuelve a donde se estaba. */
    AJUSTES(R.string.ajustes),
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
 * La app ya desbloqueada y configurada: arriba, la cabecera (el día que es en Inicio y el nombre en las demás, con el ojo y
 * la rueda de Ajustes); abajo, tres pestañas por su nombre, y en medio lo de cada una, que cambia con un fundido. Las
 * cuentas no tienen pestaña: sus saldos están en Inicio y su pantalla se abre desde ahí o desde Ajustes. Ajustes tampoco: es
 * a donde se va a cambiar algo, no a mirar.
 *
 * Se abre con la pestaña que la persona eligió en Ajustes > Apariencia (Inicio si no eligió nada), y el botón atrás del móvil
 * vuelve a ella desde cualquier otra. El ojo tapa los importes de Inicio ([LocalImportesOcultos]): se recuerda en este
 * móvil y también se cambia en Ajustes > Apariencia.
 */
@Composable
fun PantallaPrincipal(app: AppConjunta) {
    // La pestaña de entrada se lee viva: si se cambia en Ajustes, el botón atrás ya lleva a la nueva.
    val entradaGuardada by app.preferencias.pestanaEntrada.collectAsStateWithLifecycle()
    val entrada = Pestana.de(PestanaEntrada.deId(entradaGuardada))
    var pestana by rememberSaveable { mutableStateOf(entrada) }
    // De dónde se entró a Ajustes: su flecha y el botón atrás llevan ahí.
    var antesDeAjustes by rememberSaveable { mutableStateOf(entrada) }
    // Las pantallas de Ajustes abiertas, una encima de otra (ninguna, su menú). Viven aquí para que Inicio o un aviso puedan
    // llevar a una en concreto: entonces ([directo]) de ella se vuelve a donde se estaba, no a un menú que no se ha abierto.
    var seccionesAjustes by rememberSaveable { mutableStateOf(emptyList<SeccionAjustes>()) }
    var directo by rememberSaveable { mutableStateOf(false) }
    // Si Inicio está enseñando sus tarjetas. Con una pantalla interior abierta los importes se ven siempre, y con la
    // app aún vacía no hay ninguno: en los dos casos el ojo no pintaría nada.
    var inicioConImportes by remember { mutableStateOf(true) }
    val importesOcultos by app.preferencias.importesOcultos.collectAsStateWithLifecycle()
    // Cada pestaña conserva lo que tenía (la vista, el mes, la pantalla interior) al ir a otra y volver.
    val estados = rememberSaveableStateHolder()
    val irAAjustes = { seccion: SeccionAjustes? ->
        if (pestana != Pestana.AJUSTES) antesDeAjustes = pestana
        seccionesAjustes = listOfNotNull(seccion)
        directo = seccion != null
        pestana = Pestana.AJUSTES
    }
    // El botón atrás del móvil vuelve a la pestaña de entrada desde cualquier otra (de Ajustes, a donde se estaba); desde
    // ella sale de la app.
    BackHandler(enabled = pestana != entrada) { pestana = if (pestana == Pestana.AJUSTES) antesDeAjustes else entrada }
    // Cada vez que se entra con la app desbloqueada: se busca el otro móvil en la wifi de casa y se leen los bancos si la
    // última lectura es antigua (antes lo hacía la pestaña Cuentas al abrirla).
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
    // Y tocar un aviso que se arregla en Ajustes, a la pantalla donde se arregla.
    val pedidaDesdeAviso by AperturaDesdeAviso.ajuste.collectAsStateWithLifecycle()
    LaunchedEffect(pedidaDesdeAviso) {
        irAAjustes(pedidaDesdeAviso ?: return@LaunchedEffect)
        AperturaDesdeAviso.ajusteAtendido()
    }
    // Con una pantalla interior abierta, la cabecera de la pestaña se aparta (ver `AvisarInterior`). Cada pestaña lleva la
    // cuenta de las suyas: al cambiar, la cabecera sale con la que llega, sin esperar a que la otra termine de irse.
    val interiores = remember { Pestana.entries.associateWith { InterioresAbiertos() } }
    // Movimientos pone en la cabecera el mes que se mira, con sus flechas.
    val suya = remember { CabeceraDePestana() }
    CompositionLocalProvider(LocalCabecera provides suya) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Cabecera(
                    titulo = if (pestana == Pestana.INICIO) Formato.dia(AppConjunta.hoyMadridFecha()) else stringResource(pestana.titulo),
                    visible = interiores.getValue(pestana).cuantos == 0,
                    alVolver = { pestana = antesDeAjustes }.takeIf { pestana == Pestana.AJUSTES },
                    enVezDelTitulo = suya.contenido.takeIf { pestana == Pestana.MOVIMIENTOS },
                ) {
                    if (pestana == Pestana.INICIO && inicioConImportes) {
                        BotonOcultarImportes(importesOcultos) { app.preferencias.ocultarImportes(!importesOcultos) }
                    }
                    if (pestana != Pestana.AJUSTES) BotonAjustes { irAAjustes(null) }
                }
            },
            bottomBar = {
                BarraPestanas(pestana, app.preferencias.vista.collectAsStateWithLifecycle().value) { pestana = it }
            },
        ) { relleno ->
            // Con el teclado abierto lo de en medio se acorta: el campo en el que se escribe y su botón quedan a la vista.
            val modificador = Modifier.padding(relleno).consumeWindowInsets(relleno).imePadding()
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
                CompositionLocalProvider(LocalInterioresAbiertos provides interiores.getValue(actual)) {
                    estados.SaveableStateProvider(actual.name) {
                        when (actual) {
                            // Ocultar los importes es cosa de Inicio, que es lo que se ve al abrir la app delante de otros.
                            Pestana.INICIO -> CompositionLocalProvider(LocalImportesOcultos provides importesOcultos) {
                                PantallaPanel(
                                    app,
                                    modificador,
                                    alAbrirMovimientos = { pestana = Pestana.MOVIMIENTOS },
                                    alAbrirCartera = { pestana = Pestana.CARTERA },
                                    alAbrirAjustes = { irAAjustes(it) },
                                    alTenerImportes = { inicioConImportes = it },
                                    cuentaPedida = cuentaPedida,
                                    alAbrirCuentaPedida = { cuentaPedida = null },
                                )
                            }
                            Pestana.MOVIMIENTOS -> PantallaMovimientos(app, modificador, alVolverAInicio = { pestana = Pestana.INICIO })
                            Pestana.CARTERA -> PantallaCartera(app, modificador)
                            Pestana.AJUSTES -> PantallaAjustes(
                                app,
                                seccionesAjustes.lastOrNull(),
                                alIrA = { nueva ->
                                    when {
                                        nueva != null -> seccionesAjustes = seccionesAjustes + nueva
                                        directo && seccionesAjustes.size == 1 -> pestana = antesDeAjustes
                                        else -> seccionesAjustes = seccionesAjustes.dropLast(1)
                                    }
                                },
                                modificador,
                                alAbrirCartera = { pestana = Pestana.CARTERA },
                                volverA = stringResource(
                                    when {
                                        seccionesAjustes.size > 1 -> R.string.pasos_titulo
                                        directo -> antesDeAjustes.titulo
                                        else -> R.string.ajustes
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * La cabecera de cada pestaña: su [titulo], grande, y a la derecha sus [acciones]. Con [alVolver] (Ajustes), la flecha
 * delante. Va sobre el papel, sin barra ni sombra, y deja sitio a la barra de estado del móvil.
 */
@Composable
private fun Cabecera(
    titulo: String,
    visible: Boolean,
    alVolver: (() -> Unit)?,
    enVezDelTitulo: (@Composable RowScope.() -> Unit)?,
    acciones: @Composable () -> Unit,
) {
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
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Espacio.margen, end = Espacio.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (alVolver != null) BotonVolver(stringResource(R.string.diseno_volver), alVolver)
                if (enVezDelTitulo != null) {
                    enVezDelTitulo()
                } else {
                    // «Miércoles, 23 de septiembre» con la letra grande: se encoge lo justo para caber entero.
                    val estilo = MaterialTheme.typography.titleLarge
                    BasicText(
                        titulo,
                        Modifier.weight(1f).semantics { heading() },
                        style = estilo.copy(color = MaterialTheme.colorScheme.onSurface),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                    )
                }
                acciones()
            }
        }
    }
}

/**
 * La barra de abajo: las tres pestañas por su nombre, sin iconos, sobre una raya de tinta. La elegida va en negrita y lleva
 * encima la tinta de la vista que se mira. Deja sitio a la barra de navegación del móvil.
 */
@Composable
private fun BarraPestanas(actual: Pestana, vista: Vista, alElegir: (Pestana) -> Unit) {
    val haptico = LocalHapticFeedback.current
    val c = Conjunta.colores
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.raya))
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .selectableGroup(),
        ) {
            DE_LA_BARRA.forEach { p ->
                val elegida = p == actual
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .drawBehind { if (elegida) rayaDeVista(vista, c, grueso = 4.dp, arriba = true) }
                        .selectable(selected = elegida, role = Role.Tab) {
                            if (!elegida) haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            alElegir(p)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Con la letra muy grande el nombre se encoge lo justo para caber entero: nunca «Movimiento…».
                    val estilo = MaterialTheme.typography.titleSmall
                    BasicText(
                        stringResource(p.titulo),
                        style = estilo.copy(
                            fontWeight = if (elegida) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (elegida) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

private val DE_LA_BARRA = listOf(Pestana.INICIO, Pestana.MOVIMIENTOS, Pestana.CARTERA)

/** La rueda de la cabecera, que abre Ajustes. */
@Composable
private fun BotonAjustes(alAbrir: () -> Unit) {
    val nombre = stringResource(R.string.ajustes)
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = alAbrir)
            .semantics { text = AnnotatedString(nombre) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_ajustes), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
    }
}

/** El ojo de la cabecera de Inicio: abierto si los importes se ven, tachado si van tapados. Dice lo que hará al tocarlo. */
@Composable
private fun BotonOcultarImportes(ocultos: Boolean, alCambiar: () -> Unit) {
    val haptico = LocalHapticFeedback.current
    IconButton(onClick = {
        haptico.performHapticFeedback(if (ocultos) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        alCambiar()
    }) {
        Crossfade(ocultos, animationSpec = tween(Movimiento.MEDIO), label = "ojo") { tapados ->
            Icon(
                painterResource(if (tapados) R.drawable.ic_importes_ocultos else R.drawable.ic_importes_visibles),
                contentDescription = stringResource(if (tapados) R.string.inicio_mostrar_importes else R.string.inicio_ocultar_importes),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
