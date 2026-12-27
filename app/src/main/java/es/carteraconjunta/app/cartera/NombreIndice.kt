package es.carteraconjunta.app.cartera

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.core.modelo.Indice

/** Nombre corto de cada índice para la leyenda. */
@Composable
internal fun nombreIndice(i: Indice): String = stringResource(
    when (i) {
        Indice.SP500 -> R.string.diseno_indice_sp500
        Indice.WORLD -> R.string.diseno_indice_world
        Indice.EUROPE -> R.string.diseno_indice_europa
        Indice.EM -> R.string.diseno_indice_emergentes
        Indice.WORLD_EW -> R.string.diseno_indice_world_ew
        Indice.OTRO -> R.string.diseno_indice_otro
    },
)
