package es.carteraconjunta.app.ui.componentes

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento

/*
 * Lo que explica sin estorbar: la ayuda plegada detrás de una (i).
 */

/**
 * Un texto de ayuda fijo (cómo se cuenta algo, qué quiere decir una cifra) plegado detrás de una (i): se ve la (i) con
 * su [etiqueta] en tinta secundaria y, al tocarla, se despliega [texto] debajo. Así una tarjeta que se mira a diario no
 * repite cada día la misma explicación, y quien la quiere la tiene a un toque. Se anuncia como botón con su estado
 * («desplegada» o «plegada»); mide al menos 48 dp de alto. Sobre el panel de tinta, [color] es el blanco suave del panel.
 */
@Composable
fun AyudaPlegada(
    texto: String,
    modifier: Modifier = Modifier,
    etiqueta: String = stringResource(R.string.diseno_ayuda_como),
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    var abierta by rememberSaveable(texto) { mutableStateOf(false) }
    val estado = stringResource(if (abierta) R.string.diseno_ayuda_abierta else R.string.diseno_ayuda_cerrada)
    Column(modifier.animateContentSize(tween(Movimiento.MEDIO, easing = Movimiento.Estandar))) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { abierta = !abierta }
                .semantics { stateDescription = estado }
                .padding(end = Espacio.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp),
            )
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = color)
        }
        if (abierta) {
            Text(
                texto,
                style = MaterialTheme.typography.bodySmall,
                color = color,
                modifier = Modifier.padding(bottom = Espacio.xs),
            )
        }
    }
}
