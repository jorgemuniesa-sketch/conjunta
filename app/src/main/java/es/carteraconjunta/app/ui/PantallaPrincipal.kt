package es.carteraconjunta.app.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.PantallaCuentas
import es.carteraconjunta.app.cartera.PantallaCartera
import es.carteraconjunta.app.cartera.PantallaPanel
import es.carteraconjunta.app.movimientos.PantallaMovimientos

private enum class Pestana(@StringRes val titulo: Int, @DrawableRes val icono: Int) {
    INICIO(R.string.inicio, R.drawable.ic_inicio),
    MOVIMIENTOS(R.string.movimientos, R.drawable.ic_movimientos),
    CARTERA(R.string.cartera, R.drawable.ic_cartera),
    CUENTAS(R.string.cuentas, R.drawable.ic_cuentas),
    AJUSTES(R.string.ajustes, R.drawable.ic_ajustes),
}

/** La app ya desbloqueada y configurada: pestañas abajo y el contenido de cada una. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaPrincipal(app: AppConjunta) {
    var pestana by rememberSaveable { mutableStateOf(Pestana.INICIO) }
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Text(if (pestana == Pestana.INICIO) stringResource(R.string.app_name) else stringResource(pestana.titulo))
            })
        },
        bottomBar = {
            NavigationBar {
                Pestana.entries.forEach { p ->
                    NavigationBarItem(
                        selected = pestana == p,
                        onClick = { pestana = p },
                        icon = { Icon(painterResource(p.icono), contentDescription = null) },
                        label = { Text(stringResource(p.titulo)) },
                    )
                }
            }
        },
    ) { relleno ->
        val modificador = Modifier.padding(relleno)
        when (pestana) {
            Pestana.INICIO -> PantallaPanel(app, modificador)
            Pestana.MOVIMIENTOS -> PantallaMovimientos(app, modificador)
            Pestana.CARTERA -> PantallaCartera(app, modificador)
            Pestana.CUENTAS -> PantallaCuentas(app, modificador)
            Pestana.AJUSTES -> PantallaAjustes(app, modificador)
        }
    }
}
