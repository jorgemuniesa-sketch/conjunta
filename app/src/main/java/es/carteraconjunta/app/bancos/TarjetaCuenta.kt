package es.carteraconjunta.app.bancos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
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
    val esBroker = cuenta.bank.contains("Trade Republic", ignoreCase = true)
    Tarjeta(separacion = Espacio.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            // Iconos genéricos: un edificio para los bancos y una gráfica para el bróker, sin logos de marcas.
            IconoCirculo(
                if (esBroker) R.drawable.ic_cat_inversion else R.drawable.ic_cuentas,
                if (esBroker) Conjunta.colores.serie(1) else MaterialTheme.colorScheme.primary,
                tamano = 44.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(cuenta.alias ?: cuenta.name, style = MaterialTheme.typography.titleMedium)
                val banco = cuenta.ibanLast4?.let { stringResource(R.string.bancos_iban, cuenta.bank, it) } ?: cuenta.bank
                Text(
                    stringResource(R.string.bancos_conectada_por, banco, conectadaPor),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (cuenta.balanceCents != null) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(Dinero(cuenta.balanceCents).formatear(), style = MaterialTheme.typography.headlineSmall)
                Text(
                    cuenta.balanceDate?.let(Fechas::corta).orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
        } else {
            Text(stringResource(R.string.bancos_sin_saldo), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(stringResource(R.string.bancos_titular), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Titular.entries.forEach { t ->
                FilterChip(
                    selected = cuenta.owner == t.id,
                    onClick = { alCambiarTitular(t) },
                    label = { Text(nombreTitular(t, nombre)) },
                )
            }
        }
        val textoPermiso = when {
            caducada -> stringResource(R.string.bancos_permiso_caducado)
            cuenta.consentUntil != null && dias != null ->
                pluralStringResource(R.plurals.bancos_permiso_hasta, dias, FormatoCuentas.fecha(cuenta.consentUntil), dias)
            else -> stringResource(R.string.bancos_permiso_sin_fecha)
        }
        EstadoPermiso(textoPermiso, renovar)
        if (cuenta.status == EstadoCuenta.ERROR.id) {
            Text(stringResource(R.string.bancos_estado_error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            cuenta.lastSync?.let { stringResource(R.string.bancos_ultima_lectura, FormatoCuentas.fechaHora(it)) }
                ?: stringResource(R.string.bancos_nunca_leida),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            TextButton(onClick = alEditarAlias) {
                Icon(painterResource(R.drawable.ic_editar), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.bancos_cambiar_alias), Modifier.padding(start = Espacio.s))
            }
            if (renovar) {
                FilledTonalButton(onClick = alReconectar) {
                    Icon(painterResource(R.drawable.ic_refrescar), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.bancos_reconectar), Modifier.padding(start = Espacio.s))
                }
            }
        }
    }
}

/** El plazo del permiso del banco, con un icono: en rojo si hay que renovarlo. */
@Composable
private fun EstadoPermiso(texto: String, renovar: Boolean) {
    val color = if (renovar) MaterialTheme.colorScheme.error else Conjunta.colores.positivo
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(color.copy(alpha = 0.10f))
            .padding(horizontal = Espacio.m, vertical = Espacio.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Icon(
            painterResource(if (renovar) R.drawable.ic_error_circulo else R.drawable.ic_check_circulo),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = if (renovar) color else MaterialTheme.colorScheme.onSurface)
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
