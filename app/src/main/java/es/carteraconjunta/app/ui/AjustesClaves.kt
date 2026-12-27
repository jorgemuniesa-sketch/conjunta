package es.carteraconjunta.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.DialogoFormulario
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

/** Un archivo que no se pudo importar: de quién era la clave y por qué. Se dice en la tarjeta de esa persona. */
private class FalloArchivo(val persona: Persona, val texto: String)

/** Las claves de Enable Banking de cada uno: importar el `.pem` desde un archivo o pegado, y borrarla. */
@Composable
internal fun PantallaClaves(app: AppConjunta, secretos: Secretos, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferencias = app.preferencias

    var version by remember { mutableIntStateOf(0) }
    var fallo by remember { mutableStateOf<FalloArchivo?>(null) }
    var importacion by remember { mutableStateOf<Importacion?>(null) }
    var pegandoPara by remember { mutableStateOf<Persona?>(null) }
    var archivoPara by remember { mutableStateOf<Persona?>(null) }
    var borrando by remember { mutableStateOf<Persona?>(null) }
    val claves = remember(version) { ClavesGuardadas.leer(secretos) }
    val textoNoSeGuarda = stringResource(R.string.ajustes_no_se_guarda)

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
            fallo = FalloArchivo(persona, e.message ?: textoNoValida)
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
                    fallo = fallo?.takeIf { it.persona == persona }?.texto,
                    alImportar = {
                        fallo = null
                        archivoPara = persona
                        elegirArchivo.launch(arrayOf("*/*"))
                    },
                    alPegar = {
                        fallo = null
                        pegandoPara = persona
                    },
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
                if (guardado { secretos.guardarClaveBanco(imp.persona, appId.trim().lowercase(), imp.clave) }) {
                    version++
                } else {
                    fallo = FalloArchivo(imp.persona, textoNoSeGuarda)
                }
                importacion = null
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
}

/**
 * true si [guardar] ha podido guardar. El Keystore del móvil puede fallar, y eso no puede cerrar la app. Sin el mensaje
 * original, que no dice nada a quien lo lee.
 */
private fun guardado(guardar: () -> Unit): Boolean = try {
    guardar()
    true
} catch (e: Exception) {
    false
}

/** La clave de EODHD, de la que salen los precios de cierre de los ETF: guardarla y borrarla. */
@Composable
internal fun PantallaPrecios(secretos: Secretos, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    var version by remember { mutableIntStateOf(0) }
    var borrando by remember { mutableStateOf(false) }
    val claves = remember(version) { ClavesGuardadas.leer(secretos) }
    val textoNoSeGuarda = stringResource(R.string.ajustes_no_se_guarda)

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
            Tarjeta(separacion = Espacio.l) {
                CampoEodhd(
                    claves.eodhd,
                    alGuardar = { token ->
                        try {
                            secretos.guardarTokenEodhd(token)
                            version++
                            null
                        } catch (e: IllegalArgumentException) {
                            e.message
                        } catch (e: Exception) {
                            textoNoSeGuarda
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
 * La cabecera de una clave: un candado abierto o una marca de hecho en su baldosa, de quién es y si está guardada. Sin
 * clave pide atención (en ámbar, y lo dice el texto); guardada, en verde.
 */
@Composable
private fun CabeceraClave(titulo: String, estado: EstadoClave) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(
            if (estado.presente) R.drawable.ic_check_circulo else R.drawable.ic_llave,
            if (estado.presente) Conjunta.colores.positivo else Conjunta.colores.atencion,
            tamano = 44.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                textoEstado(estado),
                style = MaterialTheme.typography.bodySmall,
                color = if (estado.presente) MaterialTheme.colorScheme.onSurfaceVariant else Conjunta.colores.atencion,
            )
        }
    }
}

/**
 * La clave de una persona: si está y desde cuándo, y sus acciones. Sin clave, importarla es lo que toca y va destacado;
 * con ella, cambiarla es raro, así que los botones bajan de peso y borrar va en rojo. Si el último archivo no se pudo
 * leer, lo dice aquí mismo ([fallo]).
 */
@Composable
private fun TarjetaClave(
    titulo: String,
    estado: EstadoClave,
    fallo: String?,
    alImportar: () -> Unit,
    alPegar: () -> Unit,
    alBorrar: () -> Unit,
) {
    Tarjeta(separacion = Espacio.l) {
        CabeceraClave(titulo, estado)
        if (fallo != null) LineaFallo(fallo)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val alto = Modifier.heightIn(min = 48.dp)
            if (estado.presente) {
                BotonContorno(onClick = alImportar, modifier = alto) { Text(stringResource(R.string.ajustes_importar)) }
            } else {
                Boton(onClick = alImportar, modifier = alto) {
                    Icon(painterResource(R.drawable.ic_archivo), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.ajustes_importar), Modifier.padding(start = Espacio.s))
                }
            }
            BotonContorno(onClick = alPegar, modifier = alto) { Text(stringResource(R.string.ajustes_pegar)) }
            if (estado.presente) BotonBorrar(alBorrar)
        }
        // Sin clave, la otra forma de tenerla: que llegue del otro móvil.
        if (!estado.presente) {
            Text(
                stringResource(R.string.pasos_clave_detalle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Lo que salió mal, en la tarjeta afectada: en rojo, con su icono, y anunciado sin interrumpir. */
@Composable
private fun LineaFallo(texto: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(Conjunta.colores.negativoSuave)
            .padding(horizontal = Espacio.m, vertical = Espacio.m)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Icon(
            painterResource(R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = Conjunta.colores.negativo,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

/** Borrar una clave: de texto y en rojo, para que no se confunda con las acciones de cada día. */
@Composable
private fun BotonBorrar(alBorrar: () -> Unit) {
    BotonTexto(
        onClick = alBorrar,
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
    ) {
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
    CabeceraClave(stringResource(R.string.ajustes_clave_eodhd), estado)
    OutlinedTextField(
        value = token,
        onValueChange = { token = it; error = null },
        label = { Text(stringResource(R.string.ajustes_token_eodhd)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_llave), contentDescription = null, modifier = Modifier.size(20.dp)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalAlignment = Alignment.CenterVertically) {
        Boton(
            onClick = { error = alGuardar(token); if (error == null) token = "" },
            enabled = token.isNotBlank(),
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.guardar))
        }
        if (estado.presente) BotonBorrar(alBorrar)
    }
}

@Composable
private fun DialogoBorrarClave(alCancelar: () -> Unit, alBorrar: () -> Unit) {
    DialogoConfirmar(
        titulo = stringResource(R.string.ajustes_borrar_titulo),
        texto = stringResource(R.string.ajustes_borrar_texto),
        confirmar = stringResource(R.string.borrar),
        alConfirmar = alBorrar,
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCancelar,
        destructivo = true,
    )
}

@Composable
private fun DialogoPegar(alCancelar: () -> Unit, alAceptar: (String) -> String?) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    DialogoFormulario(
        titulo = stringResource(R.string.ajustes_pegar_titulo),
        confirmar = stringResource(R.string.siguiente),
        alConfirmar = { error = alAceptar(texto) },
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCancelar,
        activo = texto.isNotBlank(),
    ) {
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
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DialogoAppId(nombre: String, appIdInicial: String, alCancelar: () -> Unit, alAceptar: (String) -> Unit) {
    var appId by remember { mutableStateOf(appIdInicial) }
    val valido = ClavePrivada.esAppIdValido(appId)
    DialogoFormulario(
        titulo = stringResource(R.string.ajustes_app_id_titulo, nombre),
        confirmar = stringResource(R.string.guardar),
        alConfirmar = { alAceptar(appId) },
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCancelar,
        activo = valido,
    ) {
        Text(
            stringResource(R.string.ajustes_app_id_ayuda),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = appId,
            onValueChange = { appId = it.trim().take(36) },
            label = { Text(stringResource(R.string.ajustes_app_id)) },
            singleLine = true,
            isError = appId.isNotEmpty() && !valido,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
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
