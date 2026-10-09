package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import kotlinx.coroutines.delay

/** Lo que dura a la vista el aviso de algo que se puede deshacer. */
private const val AVISO_MS = 10_000L

/**
 * El aviso de algo que se acaba de hacer a muchos movimientos a la vez (poner o borrar una etiqueta), con «Deshacer».
 * Va abajo, encima del contenido, y se va solo al cabo de unos segundos ([alCerrar]); los lectores de pantalla lo leen
 * en cuanto sale.
 */
@Composable
internal fun AvisoDeshacer(texto: String, alDeshacer: () -> Unit, alCerrar: () -> Unit, modifier: Modifier = Modifier) {
    val cerrar by rememberUpdatedState(alCerrar)
    LaunchedEffect(texto) {
        delay(AVISO_MS)
        cerrar()
    }
    Snackbar(
        modifier = modifier.padding(Espacio.l).semantics { liveRegion = LiveRegionMode.Polite },
        action = {
            TextButton(onClick = alDeshacer, colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)) {
                Text(stringResource(R.string.movimientos_deshacer))
            }
        },
    ) {
        Text(texto)
    }
}
