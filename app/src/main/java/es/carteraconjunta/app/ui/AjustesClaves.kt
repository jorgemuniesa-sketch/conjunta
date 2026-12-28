package es.carteraconjunta.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.bancos.ConexionBancos
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.DialogoFormulario
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.lineaDeLibro
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.ClaveNoValida
import es.carteraconjunta.core.banco.ClavePrivada
import es.carteraconjunta.core.seguridad.EstadoClave
import es.carteraconjunta.core.seguridad.Secretos

/*
 * Ajustes > Claves (las de los bancos de cada uno y la de los precios de los ETF): lo único de la app donde entran claves. Una clave
 * guardada no se vuelve a enseñar: solo si está y desde cuándo. La pestaña entera va con FLAG_SECURE (ver PantallaAjustes).
 */

private const val TAMANO_MAXIMO_PEM = 64 * 1024

/** Datos de una importación a medias: falta el ID de la aplicación o confirmar. Nunca se guarda en el estado guardable. */
private class Importacion(val persona: Persona, val clave: ClavePrivada, val appId: String)

/** Un archivo que no se pudo importar: de quién era la clave y por qué. Se dice en la tarjeta de esa persona. */
private class FalloArchivo(val persona: Persona, val texto: String)

/** Las claves de Enable Banking de cada uno (importar el `.pem` desde un archivo o pegado, y borrarla) y la de EODHD. */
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
    var borrandoEodhd by remember { mutableStateOf(false) }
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
        titulo = stringResource(R.string.ajustes_claves),
        descripcion = stringResource(R.string.ajustes_claves_ayuda),
        separacion = Espacio.xxl,
    ) {
        if (claves == null) {
            AvisoClavesIlegibles(alBorrar = { secretos.borrarTodo(); version++ })
        } else {
            Seccion(stringResource(R.string.ajustes_bancos), subtitulo = stringResource(R.string.ajustes_bancos_ayuda)) {
                Persona.entries.forEach { persona ->
                    FilaClave(
                        titulo = stringResource(R.string.ajustes_clave_de, preferencias.nombre(persona)),
                        estado = claves.bancos.getValue(persona),
                        // Aquí toca poner la de quien usa este móvil; la del otro llega sola desde el suyo.
                        esLaMia = persona == preferencias.yo,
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
                AyudaPlegada(
                    stringResource(R.string.ajustes_bancos_como, ConexionBancos.URL_VUELTA),
                    Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.xs),
                    etiqueta = stringResource(R.string.ajustes_bancos_como_titulo),
                )
            }
            Seccion(stringResource(R.string.ajustes_precios), subtitulo = stringResource(R.string.ajustes_precios_ayuda)) {
                FilaEodhd(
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
                    alBorrar = { borrandoEodhd = true },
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

    if (borrandoEodhd) {
        DialogoBorrarClave(
            alCancelar = { borrandoEodhd = false },
            alBorrar = {
                secretos.borrarTokenEodhd()
                borrandoEodhd = false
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

/**
 * Una clave en su fila: de quién es, si está guardada y, debajo, [acciones]. Si falta y hay que ponerla aquí ([haceFalta]) va
 * en ciruela, y lo dice el texto.
 */
@Composable
private fun FilaDeClave(titulo: String, estado: EstadoClave, haceFalta: Boolean, acciones: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().lineaDeLibro(columna = false).padding(horizontal = Espacio.margen).padding(top = 14.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            Text(
                textoEstado(estado),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (haceFalta) FontWeight.SemiBold else null,
                color = if (haceFalta) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        acciones()
    }
}

/**
 * La clave de una persona. Sin clave, importar la de quien usa el móvil ([esLaMia]) es lo que toca y va destacado; la del otro
 * se puede traer también aquí, pero lo normal es que llegue de su móvil. Con ella, cambiarla es raro, así que los botones bajan
 * de peso y borrar va en rojo. Si el último archivo no se pudo leer, lo dice aquí mismo ([fallo]).
 */
@Composable
private fun FilaClave(
    titulo: String,
    estado: EstadoClave,
    esLaMia: Boolean,
    fallo: String?,
    alImportar: () -> Unit,
    alPegar: () -> Unit,
    alBorrar: () -> Unit,
) {
    FilaDeClave(titulo, estado, haceFalta = !estado.presente && esLaMia) {
        if (fallo != null) LineaFallo(fallo)
        if (estado.presente) {
            FlowRow(Modifier.sinSangria(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                val alto = Modifier.heightIn(min = 48.dp)
                BotonTexto(onClick = alImportar, modifier = alto) { Text(stringResource(R.string.ajustes_cambiar_clave)) }
                BotonTexto(onClick = alPegar, modifier = alto) { Text(stringResource(R.string.ajustes_pegar_otra)) }
                BotonBorrar(alBorrar)
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                val importar: @Composable RowScope.() -> Unit = { Text(stringResource(R.string.ajustes_importar)) }
                if (esLaMia) Boton(onClick = alImportar, content = importar) else BotonContorno(onClick = alImportar, content = importar)
                BotonContorno(onClick = alPegar) { Text(stringResource(R.string.ajustes_pegar)) }
            }
            // Sin clave, la otra forma de tenerla: que llegue del otro móvil.
            Text(
                stringResource(if (esLaMia) R.string.pasos_clave_detalle else R.string.ajustes_clave_del_otro),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Los botones de texto llevan su relleno: así su primera letra cae en el margen, con el resto de la fila. */
private fun Modifier.sinSangria() = offset(x = (-8).dp)

/** Lo que salió mal, en la fila afectada: en rojo, y anunciado sin interrumpir. */
@Composable
private fun LineaFallo(texto: String) {
    Text(
        texto,
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = Conjunta.colores.negativo,
    )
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

/** La clave de EODHD, de la que salen los precios de cierre: el campo para guardarla y, si ya está, borrarla. */
@Composable
private fun FilaEodhd(estado: EstadoClave, alGuardar: (String) -> String?, alBorrar: () -> Unit) {
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Con la clave ya guardada, el campo solo estorba: sale al querer cambiarla.
    var cambiando by remember { mutableStateOf(false) }
    FilaDeClave(stringResource(R.string.ajustes_clave_eodhd), estado, haceFalta = !estado.presente) {
        if (estado.presente && !cambiando) {
            FlowRow(Modifier.sinSangria(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                BotonTexto(onClick = { cambiando = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.ajustes_cambiar_clave)) }
                BotonBorrar(alBorrar)
            }
            return@FilaDeClave
        }
        OutlinedTextField(
            value = token,
            onValueChange = { token = it; error = null },
            label = { Text(stringResource(R.string.ajustes_token_eodhd)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            isError = error != null,
            supportingText = { Text(error ?: stringResource(R.string.ajustes_token_eodhd_ayuda)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Boton(
            onClick = {
                error = alGuardar(token)
                if (error == null) {
                    token = ""
                    cambiando = false
                }
            },
            enabled = token.isNotBlank(),
        ) {
            Text(stringResource(R.string.guardar))
        }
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
            supportingText = { if (appId.isNotEmpty() && !valido) Text(stringResource(R.string.ajustes_app_id_no_valido)) },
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
