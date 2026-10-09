package es.carteraconjunta.app.sincronizacion

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio

/**
 * Lo que se ve mientras se empareja o se sincroniza estando juntos: buscando, conectando, el código, el resultado. Si
 * algo falla, dice qué pasa con palabras, el código de Nearby cuando lo hay, el botón del ajuste que lo arregla y
 * «Volver a probar» ([alReintentar]). Mientras dura, la pantalla no se apaga: con ella apagada, muchos móviles dejan de
 * buscar por Bluetooth.
 */
@Composable
internal fun ProgresoNearby(
    estado: EstadoNearby,
    modo: Modo,
    alResponder: (Boolean) -> Unit,
    alCancelar: () -> Unit,
    alAceptar: () -> Unit,
    alReintentar: () -> Unit,
) {
    val enMarcha = estado !is EstadoNearby.Inactivo && estado !is EstadoNearby.Hecho && estado !is EstadoNearby.Fallo
    if (enMarcha) PantallaEncendida()
    when (estado) {
        EstadoNearby.Inactivo -> Unit
        is EstadoNearby.Codigo -> {
            Text(stringResource(R.string.sinc_codigo_titulo), style = MaterialTheme.typography.bodyMedium)
            // El código grande y espaciado, en su recuadro, para compararlo de un vistazo con el del otro móvil.
            Text(
                estado.codigo.toList().joinToString(" "),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(vertical = Espacio.l)
                    .semantics { contentDescription = estado.codigo },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Button(onClick = { alResponder(true) }) { Text(stringResource(R.string.sinc_coincide)) }
                OutlinedButton(onClick = { alResponder(false) }) { Text(stringResource(R.string.sinc_no_coincide)) }
            }
        }
        is EstadoNearby.Hecho -> {
            FilaEstado(R.drawable.ic_check_circulo, Conjunta.colores.positivo, textoHecho(estado), null)
            TextButton(onClick = alAceptar) { Text(stringResource(R.string.sinc_vale)) }
        }
        is EstadoNearby.Fallo -> AvisoFallo(estado, modo, alAceptar, alReintentar)
        is EstadoNearby.Buscando -> {
            FilaEstado(
                null,
                MaterialTheme.colorScheme.primary,
                stringResource(R.string.sinc_buscando),
                stringResource(if (estado.modo == Modo.EMPAREJAR) R.string.sinc_buscando_emparejar else R.string.sinc_buscando_sincronizar) +
                    " " + stringResource(R.string.sinc_buscando_rato),
            )
            if (estado.ubicacionApagada) {
                Text(
                    stringResource(R.string.sinc_buscando_sin_ubicacion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = alCancelar) { Text(stringResource(R.string.sinc_cancelar)) }
        }
        else -> {
            val (titulo, detalle) = when (estado) {
                EstadoNearby.EsperandoAlOtro -> R.string.sinc_esperando_otro to null
                EstadoNearby.Sincronizando -> R.string.sinc_sincronizando to null
                else -> R.string.sinc_conectando to R.string.sinc_conectando_detalle
            }
            FilaEstado(null, MaterialTheme.colorScheme.primary, stringResource(titulo), detalle?.let { stringResource(it) })
            TextButton(onClick = alCancelar) { Text(stringResource(R.string.sinc_cancelar)) }
        }
    }
}

/** Mantiene la pantalla encendida mientras está en la composición. */
@Composable
private fun PantallaEncendida() {
    val vista = LocalView.current
    DisposableEffect(vista) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }
}

/** Un fallo de Nearby: qué ha pasado, qué se puede hacer y los botones para hacerlo. */
@Composable
private fun AvisoFallo(estado: EstadoNearby.Fallo, modo: Modo, alAceptar: () -> Unit, alReintentar: () -> Unit) {
    val context = LocalContext.current
    // Al activar el Bluetooth desde el aviso de Android, se vuelve a probar sola.
    val activarBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) alReintentar()
    }
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        AvisoError(textoFallo(estado, modo))
        if (estado.ubicacionApagada && estado.motivo in setOf(MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA)) {
            Text(stringResource(R.string.sinc_fallo_ubicacion_apagada), style = MaterialTheme.typography.bodyMedium)
        }
        if (estado.codigo != null) {
            // El código exacto de Nearby: con él se sabe qué ha fallado si hay que preguntar.
            Text(
                stringResource(R.string.sinc_fallo_codigo, estado.codigo),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        arreglo(estado)?.let { arreglo ->
            OutlinedButton(onClick = {
                if (arreglo == Arreglo.ACTIVAR_BLUETOOTH) {
                    try {
                        activarBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    } catch (e: RuntimeException) {
                        // Sin el aviso de Android (o sin permiso para pedirlo), a los ajustes del Bluetooth.
                        abrir(context, Arreglo.ABRIR_BLUETOOTH)
                    }
                } else {
                    abrir(context, arreglo)
                }
            }) { Text(stringResource(arreglo.texto)) }
        }
        if (estado.motivo != MotivoFallo.VERSION) {
            Button(onClick = alReintentar) { Text(stringResource(R.string.sinc_volver_a_probar)) }
        }
        TextButton(onClick = alAceptar) { Text(stringResource(R.string.sinc_vale)) }
    }
}

/** Un ajuste de Android que arregla un fallo, con el texto de su botón. */
internal enum class Arreglo(@StringRes val texto: Int) {
    ACTIVAR_BLUETOOTH(R.string.sinc_activar_bluetooth),
    ABRIR_BLUETOOTH(R.string.sinc_abrir_bluetooth),
    UBICACION(R.string.sinc_abrir_ubicacion),
    PERMISOS(R.string.sinc_abrir_permisos),
    GOOGLE_PLAY(R.string.sinc_abrir_google_play),
}

/** El ajuste que arregla [estado], o null si no hay uno (entonces basta con volver a probar). */
internal fun arreglo(estado: EstadoNearby.Fallo): Arreglo? = when (estado.motivo) {
    MotivoFallo.BLUETOOTH_APAGADO -> Arreglo.ACTIVAR_BLUETOOTH
    MotivoFallo.BLUETOOTH_ERROR -> Arreglo.ABRIR_BLUETOOTH
    MotivoFallo.UBICACION_APAGADA -> Arreglo.UBICACION
    MotivoFallo.SIN_PERMISO, MotivoFallo.NEARBY -> Arreglo.PERMISOS
    MotivoFallo.GOOGLE_PLAY -> Arreglo.GOOGLE_PLAY
    MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA -> if (estado.ubicacionApagada) Arreglo.UBICACION else null
    else -> null
}

/** Abre el ajuste de Android de [arreglo]; si ese móvil no lo tiene, los ajustes generales. */
internal fun abrir(context: Context, arreglo: Arreglo) {
    val intent = when (arreglo) {
        Arreglo.ACTIVAR_BLUETOOTH, Arreglo.ABRIR_BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        Arreglo.UBICACION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        Arreglo.PERMISOS -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        Arreglo.GOOGLE_PLAY -> Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SERVICIOS_GOOGLE"))
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        val ajustes = if (arreglo == Arreglo.GOOGLE_PLAY) {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", SERVICIOS_GOOGLE, null))
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
        try {
            context.startActivity(ajustes.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            // Un móvil sin ajustes que abrir: el texto ya dice qué hacer.
        }
    }
}

private const val SERVICIOS_GOOGLE = "com.google.android.gms"

/** El texto de un fallo: qué ha pasado y qué hacer. */
@Composable
internal fun textoFallo(e: EstadoNearby.Fallo, modo: Modo): String = when (e.motivo) {
    MotivoFallo.NO_ENCONTRADO -> stringResource(
        R.string.sinc_fallo_no_encontrado,
        stringResource(if (modo == Modo.EMPAREJAR) R.string.sinc_emparejar else R.string.sinc_ahora),
    )
    else -> stringResource(
        when (e.motivo) {
            MotivoFallo.NO_CONECTA -> R.string.sinc_fallo_no_conecta
            MotivoFallo.NEARBY -> R.string.sinc_fallo_nearby
            MotivoFallo.BLUETOOTH_APAGADO -> R.string.sinc_fallo_bluetooth
            MotivoFallo.BLUETOOTH_ERROR -> R.string.sinc_fallo_bluetooth_error
            MotivoFallo.UBICACION_APAGADA -> R.string.sinc_fallo_ubicacion
            MotivoFallo.SIN_PERMISO -> R.string.sinc_fallo_permiso
            MotivoFallo.GOOGLE_PLAY -> R.string.sinc_fallo_google_play
            MotivoFallo.OTRA_APP -> R.string.sinc_fallo_otra_app
            MotivoFallo.NO_COINCIDE -> R.string.sinc_fallo_no_coincide
            MotivoFallo.CANCELADO_OTRO -> R.string.sinc_fallo_cancelado_otro
            MotivoFallo.NO_EMPAREJADO -> R.string.sinc_fallo_no_emparejado
            MotivoFallo.VERSION -> R.string.sinc_fallo_version
            MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado
            MotivoFallo.CONEXION, MotivoFallo.NO_ENCONTRADO -> R.string.sinc_fallo_conexion
        },
    )
}

@Composable
private fun textoHecho(e: EstadoNearby.Hecho): String = stringResource(
    if (e.modo == Modo.EMPAREJAR) R.string.sinc_hecho_emparejar else R.string.sinc_hecho_sincronizar,
    e.enviados,
    e.recibidos,
)
