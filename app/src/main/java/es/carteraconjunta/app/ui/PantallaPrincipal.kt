package es.carteraconjunta.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.movimientos.PantallaMovimientos
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.app.ui.componentes.LogoConjunta

private enum class Pestana(@StringRes val titulo: Int, @DrawableRes val icono: Int) {
    INICIO(R.string.inicio, R.drawable.ic_inicio),
    MOVIMIENTOS(R.string.movimientos, R.drawable.ic_movimientos),
    CARTERA(R.string.cartera, R.drawable.ic_cartera),
    AJUSTES(R.string.ajustes, R.drawable.ic_ajustes),
}

/**
 * La app ya desbloqueada y configurada: cuatro pestañas abajo y el contenido de cada una, con un fundido al cambiar.
 * Las cuentas no tienen pestaña: sus saldos están en una tarjeta de Inicio y su pantalla se abre desde ahí o desde Ajustes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaPrincipal(app: AppConjunta) {
    var pestana by rememberSaveable { mutableStateOf(Pestana.INICIO) }
    // Cada pestaña conserva lo que tenía (la vista, el mes, la pantalla interior) al ir a otra y volver.
    val estados = rememberSaveableStateHolder()
    // El botón atrás del móvil vuelve a Inicio desde cualquier otra pestaña; desde Inicio sale de la app.
    BackHandler(enabled = pestana != Pestana.INICIO) { pestana = Pestana.INICIO }
    // Cada vez que se entra con la app desbloqueada: se mira el buzón cifrado por si el otro móvil dejó algo y se leen
    // los bancos si la última lectura es antigua (antes lo hacía la pestaña Cuentas al abrirla).
    LaunchedEffect(Unit) {
        ProgramacionSincronizacion.alAbrir(app)
        ProgramacionBancos.alAbrir(app)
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Pestana.entries.forEach { p ->
                    NavigationBarItem(
                        selected = pestana == p,
                        onClick = { pestana = p },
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
                    Pestana.INICIO -> PantallaPanel(
                        app,
                        modificador,
                        alAbrirMovimientos = { pestana = Pestana.MOVIMIENTOS },
                        alAbrirCartera = { pestana = Pestana.CARTERA },
                    )
                    Pestana.MOVIMIENTOS -> PantallaMovimientos(app, modificador)
                    Pestana.CARTERA -> PantallaCartera(app, modificador)
                    Pestana.AJUSTES -> PantallaAjustes(app, modificador)
                }
            }
        }
    }
}
