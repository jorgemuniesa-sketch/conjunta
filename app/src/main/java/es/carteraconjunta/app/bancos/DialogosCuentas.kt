package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.core.Persona

/*
 * Los diálogos de las cuentas: conectar un banco, pegar la dirección de vuelta y cambiar el alias.
 */

/** Lo que el diálogo de conexión trae ya elegido (al reconectar una cuenta). */
internal class Conectar(val persona: Persona?, val banco: BancoConocido?)

@Composable
internal fun DialogoConectar(
    inicial: Conectar,
    conClave: List<Persona>,
    nombre: (Persona) -> String,
    alCancelar: () -> Unit,
    alConectar: (Persona, BancoConocido) -> Unit,
) {
    var persona by remember { mutableStateOf(inicial.persona?.takeIf { it in conClave } ?: conClave.singleOrNull()) }
    var banco by remember { mutableStateOf(inicial.banco) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.bancos_conectar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conClave.isEmpty()) {
                    Text(stringResource(R.string.bancos_sin_claves))
                    return@Column
                }
                Text(stringResource(R.string.bancos_conectar_quien), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.bancos_conectar_quien_ayuda), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Persona.entries.forEach { p ->
                        ChipOpcion(nombre(p), persona == p, { persona = p }, activa = p in conClave)
                    }
                }
                Persona.entries.filter { it !in conClave }.forEach { p ->
                    Text(stringResource(R.string.bancos_conectar_sin_clave, nombre(p)), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.bancos_conectar_banco), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BancoConocido.entries.forEach { b ->
                        ChipOpcion(b.nombre, banco == b, { banco = b })
                    }
                }
                Text(stringResource(R.string.bancos_conectar_ayuda), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            val p = persona
            val b = banco
            TextButton(onClick = { if (p != null && b != null) alConectar(p, b) }, enabled = p != null && b != null) {
                Text(stringResource(R.string.bancos_conectar_ir))
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Por si el navegador no vuelve solo a la app: se pega la dirección a la que volvió (con `code` y `state`). */
@Composable
internal fun DialogoPegarVuelta(alCancelar: () -> Unit, alAceptar: (String) -> Unit) {
    var texto by remember { mutableStateOf("") }
    val valida = texto.trim().let { it.contains("state=") && (it.contains("code=") || it.contains("error=")) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.bancos_pegar_vuelta)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.bancos_pegar_vuelta_ayuda), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(MAX_URL_VUELTA) },
                    label = { Text(stringResource(R.string.bancos_pegar_vuelta_campo)) },
                    isError = texto.isNotBlank() && !valida,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    minLines = 2,
                    maxLines = 5,
                )
            }
        },
        confirmButton = { TextButton(onClick = { alAceptar(texto) }, enabled = valida) { Text(stringResource(R.string.siguiente)) } },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

private const val MAX_URL_VUELTA = 4096

@Composable
internal fun DialogoAlias(inicial: String, alCancelar: () -> Unit, alGuardar: (String) -> Unit) {
    var alias by remember { mutableStateOf(inicial) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.bancos_cambiar_alias)) },
        text = {
            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it.take(RepositorioBancos.MAX_ALIAS) },
                label = { Text(stringResource(R.string.bancos_alias)) },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { alGuardar(alias) }) { Text(stringResource(R.string.guardar)) } },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}
