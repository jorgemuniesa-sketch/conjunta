package es.carteraconjunta.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.avisos.AperturaDesdeAviso
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.ImportarCsv
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import es.carteraconjunta.app.movimientos.CabeceraDelMes
import es.carteraconjunta.app.movimientos.LocalCabeceraDelMes
import es.carteraconjunta.app.movimientos.MesEnCabecera
import es.carteraconjunta.app.movimientos.MesYBuscar
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.app.ui.componentes.BotonRedondo
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.InterioresAbiertos
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.LocalInterioresAbiertos
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.pantallas.PestanaEntrada

private enum class Pestana(@StringRes val titulo: Int, @DrawableRes val icono: Int) {
    INICIO(R.string.inicio, R.drawable.ic_inicio),
    MOVIMIENTOS(R.string.movimientos, R.drawable.ic_movimientos),
    CARTERA(R.string.cartera, R.drawable.ic_cartera),

    /** No está en la barra: se entra por la rueda de la cabecera, y de ella se vuelve a donde se estaba. */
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
 * Una pestaña y la vez que se entra en ella. Lo que se abre dentro (una pantalla interior, el mes que se mira, por dónde iba
 * la lista) es de esa vez: al entrar de nuevo se empieza por su página principal, y al volver a donde se estaba (de Ajustes,
 * o a Inicio desde una cifra suya) sigue como se dejó.
 */
private data class Lugar(val pestana: Pestana, val vez: Int) {
    val clave: String get() = "${pestana.name}:$vez"
}

/** Lo que cada [Lugar] le dice a la cabecera: si tiene una pantalla interior abierta y, en Movimientos, el mes. */
private class ParaLaCabecera {
    val interiores = InterioresAbiertos()
    val mes = CabeceraDelMes()
}

/**
 * La app ya desbloqueada y configurada: arriba, la cabecera (el día que es en Inicio y el nombre en las demás, con el ojo y
 * la rueda de Ajustes); abajo, una barra que flota con las tres pestañas, y en medio lo de cada una, que cambia con un fundido. Las
 * cuentas no tienen pestaña: sus saldos están en Inicio y su pantalla se abre desde ahí o desde Ajustes. Ajustes tampoco: es
 * a donde se va a cambiar algo, no a mirar.
 *
 * Al entrar en una pestaña, por la barra o por un enlace, se ve siempre su página principal ([Lugar]); tocar la que ya se
 * está viendo cierra lo que tenga abierto.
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
    // Cuántas veces se ha entrado en cada pestaña, y lo que tiene abierto cada una la última vez (ver [Lugar]).
    var veces by rememberSaveable { mutableStateOf(Pestana.entries.map { 0 }) }
    val estados = rememberSaveableStateHolder()
    val lugar = Lugar(pestana, veces[pestana.ordinal])
    // Entrar en una pestaña: por su página principal. Para volver a donde se estaba, solo se cambia `pestana`.
    val irA = { destino: Pestana ->
        estados.removeState(Lugar(destino, veces[destino.ordinal]).clave)
        veces = veces.mapIndexed { i, n -> if (i == destino.ordinal) n + 1 else n }
        pestana = destino
    }
    val irAAjustes = { seccion: SeccionAjustes? ->
        if (pestana != Pestana.AJUSTES) antesDeAjustes = pestana
        seccionesAjustes = listOfNotNull(seccion)
        directo = seccion != null
        irA(Pestana.AJUSTES)
    }
    // El botón atrás del móvil vuelve a la pestaña de entrada desde cualquier otra (de Ajustes, a donde se estaba); desde
    // ella sale de la app.
    BackHandler(enabled = pestana != entrada) { if (pestana == Pestana.AJUSTES) pestana = antesDeAjustes else irA(entrada) }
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
        irA(Pestana.de(pedida.pestana))
        cuentaPedida = pedida.cuenta
        AperturaDesdeWidget.atendida()
    }
    // Y tocar un aviso que se arregla en Ajustes, a la pantalla donde se arregla.
    val pedidaDesdeAviso by AperturaDesdeAviso.ajuste.collectAsStateWithLifecycle()
    LaunchedEffect(pedidaDesdeAviso) {
        irAAjustes(pedidaDesdeAviso ?: return@LaunchedEffect)
        AperturaDesdeAviso.ajusteAtendido()
    }
    // Con una pantalla interior abierta, la cabecera de la pestaña se aparta (ver `AvisarInterior`), y Movimientos pone en
    // ella el mes que se mira, con sus flechas. Cada lugar lleva lo suyo: al cambiar, la cabecera sale con el que llega, sin
    // esperar a que el otro termine de irse.
    val deCada = remember { HashMap<Lugar, ParaLaCabecera>() }
    val deCabecera = { l: Lugar -> deCada.getOrPut(l) { ParaLaCabecera() } }
    val suya = deCabecera(lugar)
    // Los de veces anteriores ya no vuelven: se olvidan.
    SideEffect { deCada.keys.removeAll { it != lugar && it.vez < veces[it.pestana.ordinal] - 1 } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Cabecera(
                titulo = when {
                    pestana == Pestana.INICIO -> Formato.dia(AppConjunta.hoyMadridFecha())
                    pestana == Pestana.MOVIMIENTOS && !suya.mes.dicha -> ""
                    else -> stringResource(pestana.titulo)
                },
                visible = suya.interiores.cuantos == 0,
                alVolver = { pestana = antesDeAjustes }.takeIf { pestana == Pestana.AJUSTES },
                mes = suya.mes.mes,
            ) {
                if (pestana == Pestana.INICIO && inicioConImportes) {
                    BotonOcultarImportes(importesOcultos) { app.preferencias.ocultarImportes(!importesOcultos) }
                }
                if (pestana != Pestana.AJUSTES) BotonAjustes { irAAjustes(null) }
            }
        },
        bottomBar = {
            // Tocar la que ya se ve solo hace algo si tiene una pantalla abierta: la cierra y deja su página principal.
            BarraPestanas(pestana) { if (it != pestana || suya.interiores.cuantos > 0) irA(it) }
        },
    ) { relleno ->
        // Con el teclado abierto lo de en medio se acorta: el campo en el que se escribe y su botón quedan a la vista.
        val modificador = Modifier.padding(relleno).consumeWindowInsets(relleno).imePadding()
        // Entre pestañas, un fundido con un leve acercamiento: son hermanas, no hay un antes y un después, así que nada
        // se desliza. La que se va desaparece deprisa y la que llega se posa despacio.
        AnimatedContent(
            targetState = lugar,
            transitionSpec = {
                val llega = tween<Float>(Movimiento.MEDIO, delayMillis = 60, easing = Movimiento.Llegada)
                (fadeIn(llega) + scaleIn(llega, initialScale = 0.985f)) togetherWith fadeOut(tween(90, easing = Movimiento.Salida))
            },
            label = "pestana",
        ) { actual ->
            val paraLaCabecera = remember(actual) { deCabecera(actual) }
            CompositionLocalProvider(
                LocalInterioresAbiertos provides paraLaCabecera.interiores,
                LocalCabeceraDelMes provides paraLaCabecera.mes,
            ) {
                estados.SaveableStateProvider(actual.clave) {
                    when (actual.pestana) {
                        // Ocultar los importes es cosa de Inicio, que es lo que se ve al abrir la app delante de otros.
                        Pestana.INICIO -> CompositionLocalProvider(LocalImportesOcultos provides importesOcultos) {
                            PantallaPanel(
                                app,
                                modificador,
                                alAbrirMovimientos = { irA(Pestana.MOVIMIENTOS) },
                                alAbrirCartera = { irA(Pestana.CARTERA) },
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
                            alAbrirCartera = { irA(Pestana.CARTERA) },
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
    // Las preguntas de importar un CSV salen encima de donde se esté: se pide desde Cartera, desde Por revisar o al
    // compartirlo con la app.
    ImportarCsv(app)
}

/**
 * La cabecera de cada pestaña: su [titulo], grande (en Movimientos, el [mes] con sus flechas), y a la derecha sus [acciones]. Con [alVolver] (Ajustes), la flecha
 * delante. Va sobre el fondo, sin barra ni sombra, y deja sitio a la barra de estado del móvil.
 */
@Composable
private fun Cabecera(
    titulo: String,
    visible: Boolean,
    alVolver: (() -> Unit)?,
    mes: MesEnCabecera?,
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
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Espacio.margen, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            ) {
                if (alVolver != null) BotonVolver(stringResource(R.string.diseno_volver), alVolver)
                if (mes != null) {
                    MesYBuscar(mes)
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
 * La barra de abajo: una pastilla que flota con las tres pestañas, cada una con su icono y su nombre. La elegida va sobre el
 * color de la vista que se mira, que se desliza hasta ella. Lo de debajo se desvanece al llegar, para que no parezca cortado.
 * Deja sitio a la barra de navegación del móvil.
 */
@Composable
private fun BarraPestanas(actual: Pestana, alElegir: (Pestana) -> Unit) {
    val haptico = LocalHapticFeedback.current
    val fondo = MaterialTheme.colorScheme.background
    val bloque by animateColorAsState(Conjunta.colores.bloque, tween(Movimiento.MEDIO), label = "bloque")
    val oscuro = esOscuro()
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val niebla = 28.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(fondo.copy(alpha = 0f), fondo), startY = -niebla, endY = 0f), Offset(0f, -niebla), Size(size.width, niebla))
                drawRect(fondo)
            }
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = Espacio.margen)
            .padding(top = 2.dp, bottom = 10.dp),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .shadow(if (oscuro) 0.dp else 10.dp, CircleShape, ambientColor = Noche.copy(alpha = 0.25f), spotColor = Noche.copy(alpha = 0.25f))
                .clip(CircleShape)
                .background(if (oscuro) colorBaldosa() else colorTarjeta()),
        ) {
            val aire = 6.dp
            val ancho = (maxWidth - aire * 2) / DE_LA_BARRA.size
            // Desde Ajustes no hay ninguna elegida: la pastilla se queda donde estaba, apagada.
            val indice = DE_LA_BARRA.indexOf(actual)
            var ultima by remember { mutableIntStateOf(indice.coerceAtLeast(0)) }
            if (indice >= 0) ultima = indice
            val x by animateDpAsState(ancho * ultima, spring(dampingRatio = 0.8f, stiffness = 420f), label = "pestana")
            val fuerza by animateFloatAsState(if (indice >= 0) 1f else 0f, tween(Movimiento.MEDIO), label = "elegida")
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val hueco = aire.toPx()
                        val alto = size.height - 2 * hueco
                        drawRoundRect(bloque, Offset(hueco + x.toPx(), hueco), Size(ancho.toPx(), alto), CornerRadius(alto / 2), alpha = fuerza)
                    }
                    .padding(horizontal = aire)
                    .selectableGroup(),
            ) {
                DE_LA_BARRA.forEach { p ->
                    val elegida = p == actual
                    val tinta by animateColorAsState(if (elegida) Noche else MaterialTheme.colorScheme.onSurfaceVariant, tween(Movimiento.MEDIO), label = "tinta")
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 70.dp)
                            .clip(CircleShape)
                            .selectable(selected = elegida, interactionSource = null, indication = null, role = Role.Tab) {
                                if (!elegida) haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                alElegir(p)
                            },
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(p.icono), contentDescription = null, tint = tinta, modifier = Modifier.size(24.dp))
                        // Con la letra muy grande el nombre se encoge lo justo para caber entero: nunca «Movimiento…».
                        val estilo = MaterialTheme.typography.labelSmall
                        BasicText(
                            stringResource(p.titulo),
                            style = estilo.copy(fontWeight = FontWeight.SemiBold, color = tinta),
                            maxLines = 1,
                            softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = estilo.fontSize, stepSize = 0.5.sp),
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

private val DE_LA_BARRA = listOf(Pestana.INICIO, Pestana.MOVIMIENTOS, Pestana.CARTERA)

/** Los mandos de la cabecera, que abren Ajustes. */
@Composable
private fun BotonAjustes(alAbrir: () -> Unit) = BotonRedondo(R.drawable.ic_ajustes, stringResource(R.string.ajustes), alPulsar = alAbrir)

/** El ojo de la cabecera de Inicio: abierto si los importes se ven, tachado si van tapados. Dice lo que hará al tocarlo. */
@Composable
private fun BotonOcultarImportes(ocultos: Boolean, alCambiar: () -> Unit) {
    val haptico = LocalHapticFeedback.current
    BotonRedondo(
        if (ocultos) R.drawable.ic_importes_ocultos else R.drawable.ic_importes_visibles,
        stringResource(if (ocultos) R.string.inicio_mostrar_importes else R.string.inicio_ocultar_importes),
    ) {
        haptico.performHapticFeedback(if (ocultos) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        alCambiar()
    }
}
