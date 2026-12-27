package es.carteraconjunta.app.bancos

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE

/*
 * Las cuentas para Inicio, que las enseña en «Lo que hay», y su lista (conectar, actualizar) como pantalla interior.
 */

/**
 * Las cuentas vivas para Inicio; null mientras llega la primera lectura. Inicio las recuerda una sola vez
 * para las cuatro vistas: al cambiar de vista ya están ahí.
 */
@Composable
fun recordarCuentasDeInicio(app: AppConjunta): State<List<CuentaE>?> =
    app.bancos.repo.cuentas.collectAsStateWithLifecycle(null)

/**
 * Las cuentas como pantalla interior, con la vuelta arriba y el botón atrás del móvil. [volverA] es el nombre de la
 * pantalla a la que se vuelve. Con [cuentaInicial] (el identificador de una cuenta) se abre directamente la pantalla
 * de esa cuenta, y al volver de ella se vuelve a [volverA], sin pasar por la lista.
 */
@Composable
fun PantallaCuentasInterior(
    app: AppConjunta,
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
    cuentaInicial: String? = null,
) {
    BackHandler(onBack = alVolver)
    ContenidoCuentas(app, modifier, volverA = volverA, alVolver = alVolver, cuentaInicial = cuentaInicial)
}
