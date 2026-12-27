package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio

/*
 * Encender y apagar algo (ver *Componentes* en docs/DISENO.md): el interruptor de Material con los colores de la marca
 * y una marca de verificación dentro cuando está encendido, para que no dependa solo del color; y la fila de ajustes que
 * es entera un interruptor.
 */

/**
 * El interruptor de la app: encendido, la pista en la tinta de la vista y el botón con una marca de verificación;
 * apagado, una pista neutra con borde y el botón en tinta secundaria. Sin [alCambiar] solo enseña el estado (lo cambia
 * quien lo contiene, como [FilaInterruptor]). Al cambiarlo, el móvil da un toque suave.
 */
@Composable
fun Interruptor(encendido: Boolean, alCambiar: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, activo: Boolean = true) {
    val haptico = LocalHapticFeedback.current
    val esquema = MaterialTheme.colorScheme
    Switch(
        checked = encendido,
        onCheckedChange = alCambiar?.let { cambiar ->
            { nuevo: Boolean ->
                haptico.performHapticFeedback(if (nuevo) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                cambiar(nuevo)
            }
        },
        modifier = modifier,
        enabled = activo,
        thumbContent = if (encendido) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = esquema.onPrimary,
            checkedTrackColor = esquema.primary,
            checkedBorderColor = esquema.primary,
            checkedIconColor = esquema.primary,
            uncheckedThumbColor = esquema.outline,
            uncheckedTrackColor = colorBaldosa(),
            uncheckedBorderColor = esquema.outline,
        ),
    )
}

/**
 * Una fila de ajustes que es entera un interruptor: se acierta mejor y el lector de pantalla la lee de una vez (nombre,
 * línea de ayuda y si está encendida). El [icono] ya no se pinta. Mide al menos 48 dp; el relleno lo pone quien la usa con [modifier].
 */
@Composable
fun FilaInterruptor(
    titulo: String,
    encendido: Boolean,
    alCambiar: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    ayuda: String? = null,
    @DrawableRes @Suppress("UNUSED_PARAMETER") icono: Int? = null,
) {
    val haptico = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = encendido, role = Role.Switch) { nuevo ->
                haptico.performHapticFeedback(if (nuevo) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                alCambiar(nuevo)
            }
            .then(modifier)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            if (ayuda != null) {
                Text(ayuda, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Interruptor(encendido, alCambiar = null)
    }
}

/** Un interruptor en una fila del libro: de borde a borde y con su línea debajo. Va dentro de una [Seccion]. */
@Composable
fun InterruptorDeLibro(titulo: String, encendido: Boolean, alCambiar: (Boolean) -> Unit, ayuda: String? = null) {
    FilaInterruptor(titulo, encendido, alCambiar, Modifier.lineaDeLibro(columna = false).padding(horizontal = Espacio.margen, vertical = 10.dp), ayuda)
}

/** El lado de la baldosa del icono de una [FilaInterruptor] o de una fila de menú pequeña. */
val TAMANO_ICONO_FILA = 36.dp
