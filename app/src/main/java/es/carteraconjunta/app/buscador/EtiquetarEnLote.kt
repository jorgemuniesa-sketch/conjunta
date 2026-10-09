package es.carteraconjunta.app.buscador

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas

/**
 * Poner una etiqueta a los [cantidad] movimientos de unos resultados a la vez: se escribe o se elige entre las usadas
 * más recientemente, y el diálogo dice cuántos ya la llevan antes de confirmar. [yaLaLlevan] cuenta, para una clave,
 * los resultados que ya la tienen.
 */
@Composable
internal fun DialogoEtiquetarLote(
    cantidad: Int,
    anotaciones: Anotaciones,
    yaLaLlevan: (String) -> Int,
    alCerrar: () -> Unit,
    alEtiquetar: (String) -> Unit,
) {
    var texto by rememberSaveable { mutableStateOf("") }
    val forma = anotaciones.comoSeGuarda(texto)
    val llevan = forma?.let { yaLaLlevan(Etiquetas.clave(it)) } ?: 0
    val faltan = cantidad - llevan
    val vale = forma != null && faltan > 0
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(pluralStringResource(R.plurals.buscador_etiquetar_titulo, cantidad, cantidad)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                OutlinedTextField(
                    value = texto,
                    onValueChange = { if (Etiquetas.largo(it.trimStart().trimStart('#')) <= Etiquetas.LARGO_MAXIMO) texto = it },
                    label = { Text(stringResource(R.string.buscador_etiqueta)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null) },
                    singleLine = true,
                    supportingText = {
                        Text(
                            when {
                                forma == null -> stringResource(R.string.buscador_etiquetar_ayuda)
                                llevan == 0 -> pluralStringResource(R.plurals.buscador_etiquetar_todos, cantidad, cantidad)
                                faltan == 0 -> stringResource(R.string.buscador_etiquetar_ya_todos)
                                else -> pluralStringResource(R.plurals.buscador_etiquetar_ya_llevan, llevan, llevan, faltan)
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (vale) forma?.let(alEtiquetar) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                val sugerencias = anotaciones.sugerencias(texto).filter { Etiquetas.clave(it.etiqueta) != forma?.let(Etiquetas::clave) }
                if (sugerencias.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        sugerencias.forEach { usada ->
                            AssistChip(
                                onClick = { texto = usada.etiqueta },
                                label = { Text("#" + usada.etiqueta, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(
                                        painterResource(R.drawable.ic_anadir),
                                        contentDescription = null,
                                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                                    )
                                },
                                shape = CircleShape,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { forma?.let(alEtiquetar) }, enabled = vale) {
                Text(stringResource(R.string.buscador_etiquetar_confirmar))
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.buscador_cancelar)) } },
    )
}
