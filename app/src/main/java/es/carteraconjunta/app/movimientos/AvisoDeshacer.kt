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
import androidx.compose.ui.res.pluralStringResource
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
 * El aviso de lo que se acaba de hacer con una etiqueta en muchos movimientos a la vez (ponerla, quitarla, borrarla o
 * renombrarla), con «Deshacer» si cambió algo. Va abajo, encima del contenido, y se va solo al cabo de unos segundos
 * ([alCerrar]); los lectores de pantalla lo leen en cuanto sale.
 */
@Composable
internal fun AvisoLote(lote: Lote, alDeshacer: () -> Unit, alCerrar: () -> Unit, modifier: Modifier = Modifier) {
    val cerrar by rememberUpdatedState(alCerrar)
    LaunchedEffect(lote) {
        delay(AVISO_MS)
        cerrar()
    }
    val n = lote.cambios.size
    val etiqueta = conAlmohadilla(lote.etiqueta)
    val texto = when {
        n == 0 && lote.operacion == Operacion.PUESTA -> stringResource(R.string.movimientos_lote_ya_la_llevaban, etiqueta)
        n == 0 -> stringResource(R.string.movimientos_lote_ninguno, etiqueta)
        else -> when (lote.operacion) {
            Operacion.PUESTA -> pluralStringResource(R.plurals.movimientos_lote_puesta, n, etiqueta, n)
            Operacion.QUITADA -> pluralStringResource(R.plurals.movimientos_lote_quitada, n, etiqueta, n)
            Operacion.BORRADA -> stringResource(R.string.movimientos_etiqueta_borrada, etiqueta)
            Operacion.RENOMBRADA -> stringResource(R.string.movimientos_etiqueta_renombrada, conAlmohadilla(lote.anterior.orEmpty()), etiqueta)
        }
    }
    Snackbar(
        modifier = modifier.padding(Espacio.l).semantics { liveRegion = LiveRegionMode.Polite },
        action = if (n == 0) {
            null
        } else {
            {
                TextButton(onClick = alDeshacer, colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)) {
                    Text(stringResource(R.string.movimientos_deshacer))
                }
            }
        },
    ) {
        Text(texto)
    }
}
