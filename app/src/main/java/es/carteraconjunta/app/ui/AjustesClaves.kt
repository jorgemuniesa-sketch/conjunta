package es.carteraconjunta.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClaveNoValida
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.seguridad.EstadoClave
import es.carteraconjunta.core.seguridad.Secretos

/*
 * Ajustes > Claves de los bancos y Ajustes > Precios de los ETF: lo único de la app donde entran claves. Una clave
 * guardada no se vuelve a enseñar: solo si está y desde cuándo. La pestaña entera va con FLAG_SECURE (ver PantallaAjustes).
 */

private const val TAMANO_MAXIMO_PEM = 64 * 1024

/** Datos de una importación a medias: falta el ID de la aplicación o confirmar. Nunca se guarda en el estado guardable. */
private class Importacion(val persona: Persona, val clave: ClavePrivada, val appId: String)

/** Las claves de Enable Banking de cada uno: importar el `.pem` desde un archivo o pegado, y borrarla. */
@Composable
internal fun PantallaClaves(app: AppConjunta, secretos: Secretos, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferencias = app.preferencias

    var version by remember { mutableIntStateOf(0) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var importacion by remember { mutableStateOf<Importacion?>(null) }
    var pegandoPara by remember { mutableStateOf<Persona?>(null) }
    var archivoPara by remember { mutableStateOf<Persona?>(null) }
    var borrando by remember { mutableStateOf<Persona?>(null) }
    val claves = remember(version) { ClavesGuardadas.leer(secretos) }

    val textoNoValida = stringResource(R.string.ajustes_archivo_no_legible)
    val elegirArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val persona = archivoPara ?: return@rememberLauncherForActivityResult
        archivoPara = null
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val texto = leerTexto(context, uri) ?: throw ClaveNoValida(textoNoValida)
            val clave = ClavePrivada.dePem(texto)
            importacion = Importacion(persona, clave, ClavePrivada.appIdDeNombreArchivo(nombreArchivo(context, uri)).orEmpty())
        } catch (e: ClaveNoValida) {
            mensaje = e.message
        }
    }

    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.ajustes_bancos),
        descripcion = stringResource(R.string.ajustes_bancos_ayuda),
    ) {
        if (claves == null) {
            AvisoClavesIlegibles(alBorrar = { secretos.borrarTodo(); version++ })
        } else {
            Persona.entries.forEach { persona ->
                TarjetaClave(
                    titulo = stringResource(R.string.ajustes_clave_de, preferencias.nombre(persona)),
                    estado = claves.bancos.getValue(persona),
                    alImportar = { archivoPara = persona; elegirArchivo.launch(arrayOf("*/*")) },
                    alPegar = { pegandoPara = persona },
                    alBorrar = { borrando = persona },
                )
            }
        }
    }

    pegandoPara?.let { persona ->
        DialogoPegar(
            alCancelar = { pegandoPara = null },
            alAceptar = { texto ->
                try {
                    importacion = Importacion(persona, ClavePrivada.dePem(texto), "")
                    pegandoPara = null
                    // La clave no se queda en el portapapeles, donde otras apps o el teclado podrían leerla.
                    limpiarPortapapeles(context)
                    null
                } catch (e: ClaveNoValida) {
                    e.message
                }
            },
        )
    }

    importacion?.let { imp ->
        DialogoAppId(
            nombre = preferencias.nombre(imp.persona),
            appIdInicial = imp.appId,
            alCancelar = { importacion = null },
            alAceptar = { appId ->
                secretos.guardarClaveBanco(imp.persona, appId.trim().lowercase(), imp.clave)
                importacion = null
                version++
            },
        )
    }

    borrando?.let { persona ->
        DialogoBorrarClave(
            alCancelar = { borrando = null },
            alBorrar = {
                secretos.borrarClaveBanco(persona)
                borrando = null
                version++
            },
        )
    }

    mensaje?.let {
        AlertDialog(
            onDismissRequest = { mensaje = null },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { mensaje = null }) { Text(stringResource(R.string.aceptar)) } },
        )
    }
}

/** La clave de EODHD, de la que salen los precios de cierre de los ETF: guardarla y borrarla. */
@Composable
internal fun PantallaPrecios(secretos: Secretos, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    var version by remember { mutableIntStateOf(0) }
    var borrando by remember { mutableStateOf(false) }
    val claves = remember(version) { ClavesGuardadas.leer(secretos) }

    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.ajustes_precios),
        descripcion = stringResource(R.string.ajustes_precios_ayuda),
    ) {
        if (claves == null) {
            AvisoClavesIlegibles(alBorrar = { secretos.borrarTodo(); version++ })
        } else {
            Tarjeta {
                CampoEodhd(
                    claves.eodhd,
                    alGuardar = { token ->
                        try {
                            secretos.guardarTokenEodhd(token)
                            version++
                            null
                        } catch (e: IllegalArgumentException) {
                            e.message
                        }
                    },
                    alBorrar = { borrando = true },
                )
            }
        }
    }

    if (borrando) {
        DialogoBorrarClave(
            alCancelar = { borrando = false },
            alBorrar = {
                secretos.borrarTokenEodhd()
                borrando = false
                version++
            },
        )
    }
}

/**
 * La clave de una persona: si está y desde cuándo, y sus acciones. Sin clave, importarla es lo que toca y va destacado;
 * con ella, cambiarla es raro, así que los botones bajan de peso y borrar va en rojo.
 */
@Composable
private fun TarjetaClave(titulo: String, estado: EstadoClave, alImportar: () -> Unit, alPegar: () -> Unit, alBorrar: () -> Unit) {
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(
                if (estado.presente) R.drawable.ic_check_circulo else R.drawable.ic_llave,
                if (estado.presente) Conjunta.colores.positivo else MaterialTheme.colorScheme.outline,
            )
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium)
                Text(textoEstado(estado), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), itemVerticalAlignment = Alignment.CenterVertically) {
            if (estado.presente) {
                OutlinedButton(onClick = alImportar) { Text(stringResource(R.string.ajustes_importar)) }
            } else {
                Button(onClick = alImportar) { Text(stringResource(R.string.ajustes_importar)) }
            }
            OutlinedButton(onClick = alPegar) { Text(stringResource(R.string.ajustes_pegar)) }
            if (estado.presente) BotonBorrar(alBorrar)
        }
    }
}

/** Borrar una clave: de texto y en rojo, para que no se confunda con las acciones de cada día. */
@Composable
private fun BotonBorrar(alBorrar: () -> Unit) {
    TextButton(onClick = alBorrar, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Text(stringResource(R.string.borrar))
    }
}

@Composable
private fun textoEstado(estado: EstadoClave): String = when {
    !estado.presente -> stringResource(R.string.ajustes_sin_clave)
    estado.appId != null -> stringResource(
        R.string.ajustes_clave_importada_app,
        estado.desde?.let(Fechas::corta).orEmpty(),
        estado.appId!!.take(8),
    )
    else -> stringResource(R.string.ajustes_clave_importada, estado.desde?.let(Fechas::corta).orEmpty())
}

@Composable
private fun CampoEodhd(estado: EstadoClave, alGuardar: (String) -> String?, alBorrar: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(
            if (estado.presente) R.drawable.ic_check_circulo else R.drawable.ic_llave,
            if (estado.presente) Conjunta.colores.positivo else MaterialTheme.colorScheme.outline,
        )
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ajustes_clave_eodhd), style = MaterialTheme.typography.titleMedium)
            Text(textoEstado(estado), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    OutlinedTextField(
        value = token,
        onValueChange = { token = it; error = null },
        label = { Text(stringResource(R.string.ajustes_token_eodhd)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = { error = alGuardar(token); if (error == null) token = "" }, enabled = token.isNotBlank()) {
            Text(stringResource(R.string.guardar))
        }
        if (estado.presente) BotonBorrar(alBorrar)
    }
}

@Composable
private fun DialogoBorrarClave(alCancelar: () -> Unit, alBorrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.ajustes_borrar_titulo)) },
        text = { Text(stringResource(R.string.ajustes_borrar_texto)) },
        confirmButton = {
            TextButton(onClick = alBorrar, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(stringResource(R.string.borrar))
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoPegar(alCancelar: () -> Unit, alAceptar: (String) -> String?) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.ajustes_pegar_titulo)) },
        text = {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it.take(TAMANO_MAXIMO_PEM); error = null },
                label = { Text(stringResource(R.string.ajustes_pegar_campo)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                minLines = 3,
                maxLines = 6,
            )
        },
        confirmButton = { TextButton(onClick = { error = alAceptar(texto) }) { Text(stringResource(R.string.siguiente)) } },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

@Composable
private fun DialogoAppId(nombre: String, appIdInicial: String, alCancelar: () -> Unit, alAceptar: (String) -> Unit) {
    var appId by remember { mutableStateOf(appIdInicial) }
    val valido = ClavePrivada.esAppIdValido(appId)
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(stringResource(R.string.ajustes_app_id_titulo, nombre)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ajustes_app_id_ayuda))
                OutlinedTextField(
                    value = appId,
                    onValueChange = { appId = it.trim().take(36) },
                    label = { Text(stringResource(R.string.ajustes_app_id)) },
                    singleLine = true,
                    isError = appId.isNotEmpty() && !valido,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
            }
        },
        confirmButton = { TextButton(onClick = { alAceptar(appId) }, enabled = valido) { Text(stringResource(R.string.guardar)) } },
        dismissButton = { TextButton(onClick = alCancelar) { Text(stringResource(R.string.cancelar)) } },
    )
}

private fun leerTexto(context: Context, uri: Uri): String? =
    context.contentResolver.openInputStream(uri)?.use { entrada ->
        // Lee como mucho TAMANO_MAXIMO_PEM + 1 bytes: un archivo mayor no es un .pem.
        val buffer = ByteArray(TAMANO_MAXIMO_PEM + 1)
        var leidos = 0
        while (leidos < buffer.size) {
            val n = entrada.read(buffer, leidos, buffer.size - leidos)
            if (n < 0) break
            leidos += n
        }
        if (leidos > TAMANO_MAXIMO_PEM) null else buffer.decodeToString(0, leidos)
    }

/** Vacía el portapapeles (API 28+; la app pide 30 como mínimo). Si el sistema no deja, no pasa nada. */
private fun limpiarPortapapeles(context: Context) {
    try {
        context.getSystemService(ClipboardManager::class.java)?.clearPrimaryClip()
    } catch (e: SecurityException) {
        // Sin foco o sin permiso para tocar el portapapeles: se queda como estaba.
    }
}

private fun nombreArchivo(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
