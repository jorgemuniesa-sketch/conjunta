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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R

/** Ajustes > Avisos: qué se avisa, activar los avisos (permiso de Android 13 o posterior) y un aviso de prueba. */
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

    val textoDenegado = stringResource(R.string.avisos_denegado)
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        version++
        if (!concedido) mensaje = textoDenegado
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TituloSeccion(stringResource(R.string.avisos_seccion))
        Text(stringResource(R.string.avisos_explicacion), style = MaterialTheme.typography.bodyMedium)
        val estado = if (activados) R.string.avisos_activados else R.string.avisos_desactivados
        Text(stringResource(estado), style = MaterialTheme.typography.bodyMedium)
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
        if (!sinOptimizar) {
            Text(stringResource(R.string.avisos_bateria), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { abrirAjustesBateria(context) }) { Text(stringResource(R.string.avisos_bateria_abrir)) }
        }
    }
}

/** Título de las secciones del módulo, como los del resto de Ajustes. */
@Composable
internal fun TituloSeccion(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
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
