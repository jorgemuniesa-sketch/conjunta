package es.carteraconjunta.app.avisos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta

/**
 * Ajustes > Avisos: activar los avisos (permiso de Android 13 o posterior), un aviso de prueba y si los avisos enseñan
 * su detalle con el móvil bloqueado. El título y la frase que dice de qué se avisa los pone la pantalla interior de
 * Ajustes.
 */
@Composable
internal fun PantallaAvisos(app: AppConjunta) {
    val context = LocalContext.current
    val notificador = remember { Notificador(app) }
    // Se vuelve a mirar al volver a la app: el usuario pudo cambiar los avisos en los ajustes del móvil.
    var version by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        version++
        onPauseOrDispose { }
    }
    val activados = remember(version) { notificador.puedeAvisar() }
    val sinOptimizar = remember(version) { sinOptimizacionBateria(context) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var conDetalle by remember { mutableStateOf(app.preferencias.avisosConDetalle) }

    val textoDenegado = stringResource(R.string.avisos_denegado)
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        version++
        if (!concedido) mensaje = textoDenegado
    }

    Tarjeta(separacion = 8.dp) {
        // La campana dice cómo están: en verde si la app puede avisar.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(
                R.drawable.ic_avisos,
                if (activados) Conjunta.colores.positivo else MaterialTheme.colorScheme.outline,
                tamano = 36.dp,
            )
            val estado = if (activados) R.string.avisos_activados else R.string.avisos_desactivados
            Text(stringResource(estado), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
        mensaje?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!activados) {
                Button(onClick = {
                    mensaje = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificador.permisoConcedido()) {
                        pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        // Permiso concedido (o Android 12) pero avisos apagados en los ajustes del móvil.
                        abrirAjustesAvisos(context)
                    }
                }) { Text(stringResource(R.string.avisos_activar)) }
            } else {
                OutlinedButton(onClick = {
                    mensaje = if (notificador.prueba()) null else textoDenegado
                }) { Text(stringResource(R.string.avisos_probar)) }
            }
        }
        if (mensaje != null) {
            TextButton(onClick = { abrirAjustesAvisos(context) }) { Text(stringResource(R.string.avisos_abrir_ajustes)) }
        }
        FilaDetalleBloqueado(conDetalle) { encendido ->
            conDetalle = encendido
            app.preferencias.avisosConDetalle = encendido
            // El canal del modo elegido se crea ya; al apagar, se va el otro con los avisos que tuviera a la vista.
            notificador.crearCanal()
            version++
        }
        if (!sinOptimizar) {
            Text(stringResource(R.string.avisos_bateria), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { abrirAjustesBateria(context) }) { Text(stringResource(R.string.avisos_bateria_abrir)) }
        }
    }
}

/** Interruptor del detalle con el móvil bloqueado. Apagado, en la pantalla de bloqueo solo se ve que hay un aviso. */
@Composable
private fun FilaDetalleBloqueado(encendido: Boolean, alCambiar: (Boolean) -> Unit) {
    val nombre = stringResource(R.string.avisos_detalle_bloqueado)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(nombre, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.avisos_detalle_bloqueado_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = encendido,
            onCheckedChange = alCambiar,
            modifier = Modifier.semantics { contentDescription = nombre },
        )
    }
}

private fun sinOptimizacionBateria(context: Context): Boolean {
    val energia = context.getSystemService(PowerManager::class.java) ?: return true
    return energia.isIgnoringBatteryOptimizations(context.packageName)
}

private fun abrirAjustesAvisos(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

/** Lista de apps sin optimización de batería: el usuario elige; la app no pide el permiso de saltársela. */
private fun abrirAjustesBateria(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}
