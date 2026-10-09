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
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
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
        is EstadoNearby.Hecho -> Panel(Conjunta.colores.positivoSuave) {
            FilaPanel(R.drawable.ic_check_circulo, Conjunta.colores.positivo, textoHecho(estado), null)
            TextButton(onClick = alAceptar, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.sinc_vale)) }
        }
        is EstadoNearby.Fallo -> AvisoFallo(estado, modo, alAceptar, alReintentar)
        is EstadoNearby.Buscando -> Panel(MaterialTheme.colorScheme.surfaceVariant) {
            FilaPanel(
                null,
                MaterialTheme.colorScheme.primary,
                stringResource(R.string.sinc_buscando),
                stringResource(if (estado.modo == Modo.EMPAREJAR) R.string.sinc_buscando_emparejar else R.string.sinc_buscando_sincronizar) +
                    " " + stringResource(R.string.sinc_buscando_rato),
            )
            if (estado.ubicacionApagada) {
                FilaPanel(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant, null, stringResource(R.string.sinc_buscando_sin_ubicacion))
            }
            TextButton(onClick = alCancelar, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.sinc_cancelar)) }
        }
        else -> Panel(MaterialTheme.colorScheme.surfaceVariant) {
            val (titulo, detalle) = when (estado) {
                EstadoNearby.EsperandoAlOtro -> R.string.sinc_esperando_otro to null
                EstadoNearby.Sincronizando -> R.string.sinc_sincronizando to null
                else -> R.string.sinc_conectando to R.string.sinc_conectando_detalle
            }
            FilaPanel(null, MaterialTheme.colorScheme.primary, stringResource(titulo), detalle?.let { stringResource(it) })
            TextButton(onClick = alCancelar, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.sinc_cancelar)) }
        }
    }
}

/** Un recuadro de color suave dentro de la tarjeta: lo que pasa ahora, aparte de lo que explica la tarjeta. */
@Composable
private fun Panel(fondo: Color, contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(fondo)
            .padding(start = Espacio.m, end = Espacio.s, top = Espacio.m, bottom = Espacio.xs),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
        content = contenido,
    )
}

/**
 * Una línea del panel: el icono (o un indicador de progreso si [icono] es null) en una columna estrecha y, al lado, el
 * título y el detalle, alineados entre líneas.
 */
@Composable
private fun FilaPanel(@DrawableRes icono: Int?, color: Color, titulo: String?, detalle: String?) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m), modifier = Modifier.padding(end = Espacio.s)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (icono == null) {
                CircularProgressIndicator(Modifier.size(20.dp), color = color, strokeWidth = 2.dp)
            } else {
                Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (titulo != null) {
                Text(titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            }
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
    Panel(Conjunta.colores.negativoSuave) {
        FilaPanel(R.drawable.ic_error_circulo, MaterialTheme.colorScheme.error, stringResource(tituloFallo(estado.motivo)), textoFallo(estado, modo))
        if (estado.ubicacionApagada && estado.motivo in setOf(MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA)) {
            FilaPanel(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant, null, stringResource(R.string.sinc_fallo_ubicacion_apagada))
        }
        if (estado.codigo != null) {
            // El código exacto de Nearby: con él se sabe qué ha fallado si hay que preguntar.
            Text(
                stringResource(R.string.sinc_fallo_codigo, estado.codigo),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp + Espacio.m),
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
        ) {
            if (estado.motivo != MotivoFallo.VERSION) {
                Button(onClick = alReintentar) { Text(stringResource(R.string.sinc_volver_a_probar)) }
            }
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
            TextButton(onClick = alAceptar) { Text(stringResource(R.string.sinc_vale)) }
        }
    }
}

/** Android no ha dado los permisos para buscar el otro móvil: qué falta y el botón que lleva a darlos. */
@Composable
internal fun AvisoSinPermiso() {
    val context = LocalContext.current
    Panel(Conjunta.colores.negativoSuave) {
        FilaPanel(
            R.drawable.ic_error_circulo,
            MaterialTheme.colorScheme.error,
            stringResource(R.string.sinc_fallo_permiso_titulo),
            stringResource(R.string.sinc_permiso_denegado),
        )
        OutlinedButton(
            onClick = { abrir(context, Arreglo.PERMISOS) },
            modifier = Modifier.padding(bottom = Espacio.s),
        ) { Text(stringResource(Arreglo.PERMISOS.texto)) }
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
        Arreglo.GOOGLE_PLAY -> Intent(Intent.ACTION_VIEW, "market://details?id=$SERVICIOS_GOOGLE".toUri())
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

/** El título corto de un fallo: qué ha pasado. */
@StringRes
internal fun tituloFallo(motivo: MotivoFallo): Int = when (motivo) {
    MotivoFallo.NO_ENCONTRADO -> R.string.sinc_fallo_no_encontrado_titulo
    MotivoFallo.NO_CONECTA -> R.string.sinc_fallo_no_conecta_titulo
    MotivoFallo.NEARBY -> R.string.sinc_fallo_nearby_titulo
    MotivoFallo.BLUETOOTH_APAGADO -> R.string.sinc_fallo_bluetooth_titulo
    MotivoFallo.BLUETOOTH_ERROR -> R.string.sinc_fallo_bluetooth_error_titulo
    MotivoFallo.UBICACION_APAGADA -> R.string.sinc_fallo_ubicacion_titulo
    MotivoFallo.SIN_PERMISO -> R.string.sinc_fallo_permiso_titulo
    MotivoFallo.GOOGLE_PLAY -> R.string.sinc_fallo_google_play_titulo
    MotivoFallo.OTRA_APP -> R.string.sinc_fallo_otra_app_titulo
    MotivoFallo.NO_COINCIDE -> R.string.sinc_fallo_no_coincide_titulo
    MotivoFallo.CANCELADO_OTRO -> R.string.sinc_fallo_cancelado_otro_titulo
    MotivoFallo.NO_EMPAREJADO -> R.string.sinc_fallo_no_emparejado_titulo
    MotivoFallo.VERSION -> R.string.sinc_fallo_version_titulo
    MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado_titulo
    MotivoFallo.CONEXION -> R.string.sinc_fallo_conexion_titulo
}

/** El detalle de un fallo: qué hacer. */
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
