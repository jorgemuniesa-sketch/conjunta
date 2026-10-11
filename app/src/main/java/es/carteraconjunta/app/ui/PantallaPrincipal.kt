package es.carteraconjunta.app.ui

import es.carteraconjunta.app.escritorio.AperturaDesdeWidget
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.LogoConjunta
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
 * La app ya desbloqueada y configurada: cuatro pestañas abajo y el contenido de cada una, con un fundido al cambiar.
 * Las cuentas no tienen pestaña: sus saldos están en una tarjeta de Inicio y su pantalla se abre desde ahí o desde Ajustes.
 *
 * Se abre con la pestaña que la persona eligió en Ajustes > Apariencia (Inicio si no eligió nada), y el botón atrás del
 * móvil vuelve a ella desde cualquier otra.
 *
 * La cabecera de Inicio lleva el ojo que tapa los importes de sus tarjetas ([LocalImportesOcultos]): se recuerda en este
 * móvil y también se cambia en Ajustes > Apariencia.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (pestana == Pestana.INICIO) LogoConjunta(32.dp, Modifier.padding(end = Espacio.m))
                        Text(
                            if (pestana == Pestana.INICIO) stringResource(R.string.app_name) else stringResource(pestana.titulo),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                actions = {
                    if (pestana == Pestana.INICIO && inicioConImportes) {
                        BotonOcultarImportes(importesOcultos) { app.preferencias.ocultarImportes(!importesOcultos) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Pestana.entries.forEach { p ->
                    NavigationBarItem(
                        selected = pestana == p,
                        onClick = {
                            // Tocar Ajustes estando ya en Ajustes vuelve a su menú, como en las apps del móvil.
                            if (p == Pestana.AJUSTES && pestana == p) seccionAjustes = null
                            pestana = p
                        },
                        icon = { Icon(painterResource(p.icono), contentDescription = null) },
                        label = { Text(stringResource(p.titulo), maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            }
        },
    ) { relleno ->
        val modificador = Modifier.padding(relleno)
        Crossfade(targetState = pestana, animationSpec = tween(220), label = "pestana") { actual ->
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

/** El ojo de la cabecera de Inicio: abierto si los importes se ven, tachado si van tapados. Dice lo que hará al tocarlo. */
@Composable
private fun BotonOcultarImportes(ocultos: Boolean, alCambiar: () -> Unit) {
    IconButton(onClick = alCambiar) {
        Icon(
            painterResource(if (ocultos) R.drawable.ic_importes_ocultos else R.drawable.ic_importes_visibles),
            contentDescription = stringResource(if (ocultos) R.string.inicio_mostrar_importes else R.string.inicio_ocultar_importes),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
