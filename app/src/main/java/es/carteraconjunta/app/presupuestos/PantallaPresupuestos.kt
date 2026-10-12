package es.carteraconjunta.app.presupuestos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver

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
    BackHandler(onBack = alVolver)
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        BotonVolver(volverA, alVolver)
        EditorPresupuestos(app)
    }
}
