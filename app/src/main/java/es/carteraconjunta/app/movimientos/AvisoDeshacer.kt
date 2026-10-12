package es.carteraconjunta.app.movimientos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.componentes.animacionesReducidas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.AvisoBreve
import kotlinx.coroutines.delay

/** Lo que dura a la vista el aviso de algo que se puede deshacer. */
private const val AVISO_MS = 10_000L

/**
 * El aviso de lo que se acaba de hacer con una etiqueta en muchos movimientos a la vez (ponerla, quitarla, borrarla o
 * renombrarla), con «Deshacer» si cambió algo, en el [AvisoBreve] de la app. Va abajo, encima del contenido, y se va solo
 * al cabo de unos segundos ([alCerrar]); los lectores de pantalla lo leen en cuanto sale.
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
    // Sube desde abajo mientras aparece, con la curva de lo que llega; con las animaciones quitadas, sale ya puesto.
    val quieto = animacionesReducidas()
    val estado = remember(lote) { MutableTransitionState(quieto).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = estado,
        modifier = modifier,
        enter = slideInVertically(tween(Animacion.MEDIO, easing = Animacion.Llegada)) { it / 2 } + fadeIn(tween(Animacion.MEDIO)),
    ) {
        AvisoBreve(
            texto = texto,
            accion = if (n == 0) null else stringResource(R.string.movimientos_deshacer) to alDeshacer,
        )
    }
}
