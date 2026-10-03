package es.carteraconjunta.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona

/**
 * Primera vez que se abre la app en un móvil: cómo se llama cada uno y de quién es este móvil. La persona 1 tiene que
 * ser la misma en los dos móviles (de eso depende de quién es cada cuenta y cada compra), y la pantalla lo dice.
 */
@Composable
fun PantallaPrimerArranque(alTerminar: (yo: Persona, nombreP1: String, nombreP2: String) -> Unit) {
    var nombreP1 by rememberSaveable { mutableStateOf("") }
    var nombreP2 by rememberSaveable { mutableStateOf("") }
    var yo by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            LogoConjunta(64.dp)
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    stringResource(R.string.inicio_bienvenida),
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.inicio_explicacion),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Tarjeta {
                CabeceraSeccion(
                    stringResource(R.string.inicio_nombres),
                    icono = R.drawable.ic_persona,
                    subtitulo = stringResource(R.string.inicio_nombres_ayuda),
                )
                OutlinedTextField(
                    value = nombreP1,
                    onValueChange = { nombreP1 = it.take(40) },
                    label = { Text(stringResource(R.string.inicio_nombre_p1)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nombreP2,
                    onValueChange = { nombreP2 = it.take(40) },
                    label = { Text(stringResource(R.string.inicio_nombre_p2)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Tarjeta(separacion = Espacio.xs) {
                CabeceraSeccion(stringResource(R.string.inicio_quien_eres), icono = R.drawable.ic_cat_telefono)
                Column(Modifier.selectableGroup()) {
                    Persona.entries.forEach { persona ->
                        val nombre = if (persona == Persona.P1) nombreP1 else nombreP2
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .selectable(selected = yo == persona.id, onClick = { yo = persona.id }, role = Role.RadioButton)
                                .heightIn(min = 48.dp)
                                .padding(vertical = Espacio.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = yo == persona.id, onClick = null)
                            Text(
                                nombre.ifBlank {
                                    stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)
                                },
                                modifier = Modifier.padding(start = Espacio.m),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { alTerminar(Persona.deId(yo!!), nombreP1, nombreP2) },
                enabled = yo != null && nombreP1.isNotBlank() && nombreP2.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.inicio_empezar)) }
            Text(
                stringResource(R.string.inicio_despues),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
