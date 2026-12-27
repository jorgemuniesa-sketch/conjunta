package es.carteraconjunta.app.presupuestos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.PantallaInterior

/**
 * El editor de presupuestos como pantalla interior de una pestaña (Movimientos o Ajustes), con la vuelta arriba y el
 * botón atrás del móvil. [volverA] es el nombre de la pantalla a la que se vuelve. Se abre en la vista de toda la app
 * (la que se estaba mirando).
 */
@Composable
fun PantallaPresupuestos(
    app: AppConjunta,
    volverA: String,
    alVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.presupuestos_titulo),
        descripcion = stringResource(R.string.presupuestos_editor_ayuda),
    ) {
        EditorPresupuestos(app)
    }
}
