package es.carteraconjunta.app.ui

import android.app.Activity
import android.content.ClipboardManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.BuildInfo
import es.carteraconjunta.app.R
import es.carteraconjunta.app.avisos.SeccionAvisos
import es.carteraconjunta.app.avisos.SeccionCopias
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.bancos.PantallaCuentasInterior
import es.carteraconjunta.app.presupuestos.PantallaPresupuestos
import es.carteraconjunta.app.sincronizacion.SeccionSincronizacion
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClaveNoValida
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.seguridad.EstadoClave
import es.carteraconjunta.core.seguridad.SecretosIlegibles

private const val TAMANO_MAXIMO_PEM = 64 * 1024

/** Datos de una importación a medias: falta el ID de la aplicación o confirmar. Nunca se guarda en el estado guardable. */
private class Importacion(val persona: Persona, val clave: ClavePrivada, val appId: String)

@Composable
fun PantallaAjustes(app: AppConjunta, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferencias = app.preferencias
    val secretos = app.secretos

    // Nada de capturas de pantalla ni miniaturas en la lista de apps recientes mientras se ven las claves.
    DisposableEffect(Unit) {
        val ventana = (context as Activity).window
        ventana.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // En Android 11 y 12 la ventana va protegida siempre (ver MainActivity): ahí no se quita al salir.
        onDispose { if (Build.VERSION.SDK_INT >= 33) ventana.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    var version by remember { mutableIntStateOf(0) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var importacion by remember { mutableStateOf<Importacion?>(null) }
    var pegandoPara by remember { mutableStateOf<Persona?>(null) }
    var archivoPara by remember { mutableStateOf<Persona?>(null) }
    var borrando by remember { mutableStateOf<(() -> Unit)?>(null) }
    // El editor de presupuestos se abre como pantalla interior; al volver, Ajustes sigue donde estaba.
    var enPresupuestos by rememberSaveable { mutableStateOf(false) }
    var enCuentas by rememberSaveable { mutableStateOf(false) }
    val desplazamiento = rememberScrollState()

    val estados = remember(version) {
        try {
            Estados(
                Persona.entries.associateWith(secretos::estadoClaveBanco),
                secretos.estadoEodhd(),
            )
        } catch (e: SecretosIlegibles) {
            null
        }
    }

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

    if (enPresupuestos) {
        PantallaPresupuestos(app, stringResource(R.string.ajustes), alVolver = { enPresupuestos = false }, modifier = modifier)
    } else if (enCuentas) {
        PantallaCuentasInterior(app, stringResource(R.string.ajustes), alVolver = { enCuentas = false }, modifier = modifier)
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(desplazamiento)
                .padding(horizontal = Espacio.l, vertical = Espacio.m),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            if (estados == null) {
                Seccion(stringResource(R.string.ajustes_ilegibles_titulo), R.drawable.ic_error_circulo) {
                    Text(stringResource(R.string.ajustes_ilegibles_texto))
                    Button(onClick = { secretos.borrarTodo(); version++ }) {
                        Text(stringResource(R.string.ajustes_ilegibles_borrar))
                    }
                }
                return@Column
            }

            Seccion(stringResource(R.string.ajustes_personas), R.drawable.ic_persona) {
                Text(stringResource(R.string.ajustes_este_movil, preferencias.yo?.let(preferencias::nombre).orEmpty()))
                Persona.entries.forEach { p -> CampoNombre(preferencias, p, app::guardarNombre) }
            }

            Seccion(stringResource(R.string.cuentas), R.drawable.ic_cuentas) {
                Text(
                    stringResource(R.string.ajustes_cuentas_ayuda),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { enCuentas = true }) {
                    Text(stringResource(R.string.ajustes_cuentas_gestionar))
                }
            }

            Seccion(stringResource(R.string.presupuestos_titulo), R.drawable.ic_calendario) {
                Text(
                    stringResource(R.string.ajustes_presupuestos_ayuda),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = { enPresupuestos = true }) {
                    Text(stringResource(R.string.ajustes_presupuestos_editar))
                }
            }

            SeccionSincronizacion(app)

            SeccionAvisos(app)

            SeccionCopias(app)

            Seccion(stringResource(R.string.ajustes_bancos), R.drawable.ic_llave) {
                Text(
                    stringResource(R.string.ajustes_bancos_ayuda),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Persona.entries.forEach { persona ->
                    TarjetaClave(
                        titulo = stringResource(R.string.ajustes_clave_de, preferencias.nombre(persona)),
                        estado = estados.bancos.getValue(persona),
                        alImportar = { archivoPara = persona; elegirArchivo.launch(arrayOf("*/*")) },
                        alPegar = { pegandoPara = persona },
                        alBorrar = { borrando = { secretos.borrarClaveBanco(persona); version++ } },
                    )
                }
            }

            Seccion(stringResource(R.string.ajustes_precios), R.drawable.ic_grafico) {
                CampoEodhd(estados.eodhd, alGuardar = { token ->
                    try {
                        secretos.guardarTokenEodhd(token); version++; null
                    } catch (e: IllegalArgumentException) {
                        e.message
                    }
                }, alBorrar = { borrando = { secretos.borrarTokenEodhd(); version++ } })
            }

            Seccion(stringResource(R.string.ajustes_acerca), R.drawable.ic_info) {
                Text(stringResource(R.string.inicio_version, BuildInfo.versionName(context)))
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

    borrando?.let { accion ->
        AlertDialog(
            onDismissRequest = { borrando = null },
            title = { Text(stringResource(R.string.ajustes_borrar_titulo)) },
            text = { Text(stringResource(R.string.ajustes_borrar_texto)) },
            confirmButton = { TextButton(onClick = { accion(); borrando = null }) { Text(stringResource(R.string.borrar)) } },
            dismissButton = { TextButton(onClick = { borrando = null }) { Text(stringResource(R.string.cancelar)) } },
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

private class Estados(val bancos: Map<Persona, EstadoClave>, val eodhd: EstadoClave)

@Composable
private fun Seccion(titulo: String, @DrawableRes icono: Int, contenido: @Composable () -> Unit) {
    Tarjeta {
        CabeceraSeccion(titulo, icono = icono)
        contenido()
    }
}

@Composable
private fun CampoNombre(preferencias: Preferencias, persona: Persona, alGuardar: (Persona, String) -> Unit) {
    var nombre by remember { mutableStateOf(preferencias.nombre(persona)) }
    OutlinedTextField(
        value = nombre,
        onValueChange = {
            nombre = it.take(40)
            if (nombre.isNotBlank()) alGuardar(persona, nombre)
        },
        label = { Text(stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TarjetaClave(titulo: String, estado: EstadoClave, alImportar: () -> Unit, alPegar: () -> Unit, alBorrar: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f))
            .padding(Espacio.m),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(
                if (estado.presente) R.drawable.ic_check_circulo else R.drawable.ic_llave,
                if (estado.presente) Conjunta.colores.positivo else MaterialTheme.colorScheme.outline,
                tamano = 36.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleSmall)
                Text(textoEstado(estado), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Button(onClick = alImportar) { Text(stringResource(R.string.ajustes_importar)) }
            OutlinedButton(onClick = alPegar) { Text(stringResource(R.string.ajustes_pegar)) }
            if (estado.presente) TextButton(onClick = alBorrar) { Text(stringResource(R.string.borrar)) }
        }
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
    Text(textoEstado(estado), style = MaterialTheme.typography.bodyMedium)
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { error = alGuardar(token); if (error == null) token = "" }, enabled = token.isNotBlank()) {
            Text(stringResource(R.string.guardar))
        }
        if (estado.presente) TextButton(onClick = alBorrar) { Text(stringResource(R.string.borrar)) }
    }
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

private fun leerTexto(context: android.content.Context, uri: Uri): String? =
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
private fun limpiarPortapapeles(context: android.content.Context) {
    try {
        context.getSystemService(ClipboardManager::class.java)?.clearPrimaryClip()
    } catch (e: SecurityException) {
        // Sin foco o sin permiso para tocar el portapapeles: se queda como estaba.
    }
}

private fun nombreArchivo(context: android.content.Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
