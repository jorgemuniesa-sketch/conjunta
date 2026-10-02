package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Dónde hacen las pantallas sus cálculos sobre listas enteras (totales del mes, valoración, rentabilidad, búsquedas):
 * fuera del hilo que pinta, para que la pantalla no vaya a tirones con muchos movimientos. Una prueba de pantalla puede
 * poner otro con `CompositionLocalProvider(LocalCalculo provides …)`.
 */
val LocalCalculo = staticCompositionLocalOf<CoroutineDispatcher> { Dispatchers.Default }

/**
 * Lo que se ve mientras llega el primer cálculo. No es lo mismo que «no hay datos»: eso solo se dice cuando ya se sabe.
 */
@Composable
fun Cargando(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(Espacio.xl),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(
            stringResource(R.string.diseno_cargando),
            Modifier.padding(start = Espacio.m),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
