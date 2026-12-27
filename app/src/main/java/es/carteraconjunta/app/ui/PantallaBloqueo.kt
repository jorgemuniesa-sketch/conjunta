package es.carteraconjunta.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.LogoConjunta

/**
 * Lo que se ve con la app bloqueada: los dos círculos de tinta, enormes, que llegan cada uno desde su lado y se pisan; el
 * nombre de la app y, abajo, a mano del pulgar, el botón de desbloquear. Si el móvil no tiene bloqueo de pantalla
 * ([sinBloqueoEnElMovil]) la app no se abre: explica por qué y lleva a los ajustes de seguridad del móvil. Con la app recién
 * instalada ([estrenando]) aún no hay cuentas que ver: se desbloquea para empezar.
 */
@Composable
fun PantallaBloqueo(sinBloqueoEnElMovil: Boolean, alDesbloquear: () -> Unit, alAbrirSeguridad: () -> Unit, estrenando: Boolean = false) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Los círculos, de borde a borde y algo más: se salen un poco por los lados, como una mancha de imprenta.
        val alto = minOf(maxWidth / 1.4f, maxHeight * 0.42f)
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight - 64.dp)
                .padding(horizontal = Espacio.margen, vertical = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Spacer(Modifier.weight(0.6f))
            LogoConjunta(alto, Modifier.align(Alignment.CenterHorizontally).padding(bottom = Espacio.xl), animado = true)
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayMedium, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(
                    when {
                        sinBloqueoEnElMovil -> R.string.bloqueo_sin_bloqueo_titulo
                        estrenando -> R.string.bloqueo_subtitulo_nuevo
                        else -> R.string.bloqueo_subtitulo
                    },
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (sinBloqueoEnElMovil) Text(stringResource(R.string.bloqueo_sin_bloqueo), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            if (sinBloqueoEnElMovil) {
                Boton(alAbrirSeguridad, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.bloqueo_abrir_seguridad)) }
                BotonContorno(alDesbloquear, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.bloqueo_reintentar)) }
            } else {
                Boton(alDesbloquear, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.bloqueo_desbloquear)) }
            }
        }
    }
}
