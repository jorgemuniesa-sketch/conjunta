package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Titular
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Fechas y plazos que se enseñan en la pestaña Cuentas, en hora de Madrid. */
internal object FormatoCuentas {
    private val FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private const val DIA_MS = 24L * 60 * 60 * 1000

    fun fechaHora(ms: Long): String = Instant.ofEpochMilli(ms).atZone(AppConjunta.MADRID).format(FECHA_HORA)

    fun fecha(ms: Long): String = Fechas.corta(Instant.ofEpochMilli(ms).atZone(AppConjunta.MADRID).toLocalDate())

    /** Días que le quedan al permiso, redondeando hacia arriba; 0 si ya caducó. */
    fun diasRestantes(hasta: Long, ahora: Long): Int =
        if (hasta <= ahora) 0 else ((hasta - ahora + DIA_MS - 1) / DIA_MS).toInt()

    /** A partir de cuántos días se avisa de renovar (el aviso de la fase 11 salta a los 14). */
    const val DIAS_AVISO = 14
}

@Composable
internal fun TarjetaCuenta(
    cuenta: CuentaE,
    ahora: Long,
    nombre: (Persona) -> String,
    alCambiarTitular: (Titular) -> Unit,
    alEditarAlias: () -> Unit,
    alReconectar: () -> Unit,
) {
    val caducada = cuenta.status == EstadoCuenta.CADUCADA.id
    val dias = cuenta.consentUntil?.let { FormatoCuentas.diasRestantes(it, ahora) }
    val renovar = caducada || cuenta.status == EstadoCuenta.ERROR.id || (dias != null && dias <= FormatoCuentas.DIAS_AVISO)
    val conectadaPor = runCatching { nombre(Persona.deId(cuenta.connectedBy)) }.getOrDefault(cuenta.connectedBy)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(cuenta.alias ?: cuenta.name, style = MaterialTheme.typography.titleMedium)
            val banco = cuenta.ibanLast4?.let { stringResource(R.string.bancos_iban, cuenta.bank, it) } ?: cuenta.bank
            Text(stringResource(R.string.bancos_conectada_por, banco, conectadaPor), style = MaterialTheme.typography.bodySmall)
            Text(
                if (cuenta.balanceCents != null) {
                    stringResource(
                        R.string.bancos_saldo,
                        Dinero(cuenta.balanceCents).formatear(),
                        cuenta.balanceDate?.let(Fechas::corta).orEmpty(),
                    )
                } else {
                    stringResource(R.string.bancos_sin_saldo)
                },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(stringResource(R.string.bancos_titular), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Titular.entries.forEach { t ->
                    FilterChip(
                        selected = cuenta.owner == t.id,
                        onClick = { alCambiarTitular(t) },
                        label = { Text(nombreTitular(t, nombre)) },
                    )
                }
            }
            val colorPermiso = if (renovar) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            when {
                caducada -> Text(stringResource(R.string.bancos_permiso_caducado), color = colorPermiso)
                cuenta.consentUntil != null && dias != null -> Text(
                    pluralStringResource(R.plurals.bancos_permiso_hasta, dias, FormatoCuentas.fecha(cuenta.consentUntil), dias),
                    color = colorPermiso,
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> Text(stringResource(R.string.bancos_permiso_sin_fecha), style = MaterialTheme.typography.bodyMedium)
            }
            if (cuenta.status == EstadoCuenta.ERROR.id) {
                Text(stringResource(R.string.bancos_estado_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                cuenta.lastSync?.let { stringResource(R.string.bancos_ultima_lectura, FormatoCuentas.fechaHora(it)) }
                    ?: stringResource(R.string.bancos_nunca_leida),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = alEditarAlias) { Text(stringResource(R.string.bancos_cambiar_alias)) }
                if (renovar) TextButton(onClick = alReconectar) { Text(stringResource(R.string.bancos_reconectar)) }
            }
        }
    }
}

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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Persona.entries.forEach { p ->
                        FilterChip(
                            selected = persona == p,
                            onClick = { persona = p },
                            enabled = p in conClave,
                            label = { Text(nombre(p)) },
                        )
                    }
                }
                Persona.entries.filter { it !in conClave }.forEach { p ->
                    Text(stringResource(R.string.bancos_conectar_sin_clave, nombre(p)), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.bancos_conectar_banco), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BancoConocido.entries.forEach { b ->
                        FilterChip(selected = banco == b, onClick = { banco = b }, label = { Text(b.nombre) })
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
