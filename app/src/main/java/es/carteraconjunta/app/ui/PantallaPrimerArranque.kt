package es.carteraconjunta.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Persona

/** Primera vez que se abre la app en un móvil: de quién es y cómo se llama cada uno. */
@Composable
fun PantallaPrimerArranque(alTerminar: (yo: Persona, nombreP1: String, nombreP2: String) -> Unit) {
    var nombreP1 by rememberSaveable { mutableStateOf("") }
    var nombreP2 by rememberSaveable { mutableStateOf("") }
    var yo by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.inicio_bienvenida), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.inicio_explicacion), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = nombreP1,
                onValueChange = { nombreP1 = it.take(40) },
                label = { Text(stringResource(R.string.inicio_nombre_p1)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = nombreP2,
                onValueChange = { nombreP2 = it.take(40) },
                label = { Text(stringResource(R.string.inicio_nombre_p2)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.inicio_quien_eres), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.selectableGroup()) {
                Persona.entries.forEach { persona ->
                    val nombre = if (persona == Persona.P1) nombreP1 else nombreP2
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = yo == persona.id, onClick = { yo = persona.id }, role = Role.RadioButton)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = yo == persona.id, onClick = null)
                        Text(
                            nombre.ifBlank {
                                stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)
                            },
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
            Button(
                onClick = { alTerminar(Persona.deId(yo!!), nombreP1, nombreP2) },
                enabled = yo != null && nombreP1.isNotBlank() && nombreP2.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.inicio_empezar)) }
        }
    }
}
