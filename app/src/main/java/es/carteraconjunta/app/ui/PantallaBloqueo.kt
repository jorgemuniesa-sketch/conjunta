package es.carteraconjunta.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Tarjeta

@Composable
fun PantallaBloqueo(sinBloqueoEnElMovil: Boolean, alDesbloquear: () -> Unit, alAbrirSeguridad: () -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        Column(
            modifier = Modifier.fillMaxSize().padding(relleno).verticalScroll(rememberScrollState()).padding(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LogoConjunta(88.dp)
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.bloqueo_subtitulo),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (sinBloqueoEnElMovil) {
                Tarjeta {
                    Text(stringResource(R.string.bloqueo_sin_bloqueo), style = MaterialTheme.typography.bodyMedium)
                }
                Button(onClick = alAbrirSeguridad, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.bloqueo_abrir_seguridad))
                }
                OutlinedButton(onClick = alDesbloquear, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.bloqueo_reintentar))
                }
            } else {
                Button(onClick = alDesbloquear, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(painterResource(R.drawable.ic_candado), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.bloqueo_desbloquear), Modifier.padding(start = Espacio.s))
                }
            }
        }
    }
}
