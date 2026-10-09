package es.carteraconjunta.app.sincronizacion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Permisos que Nearby Connections pide en tiempo de ejecución en cada versión de Android (ver el manifiesto). */
fun permisosNearby(sdk: Int): List<String> = buildList {
    // La ubicación, en todas las versiones: los servicios de Google la exigen para buscar por Bluetooth también en
    // Android 13 o posterior (sin ella, Nearby no empieza: 8034). Desde Android 12 la aproximada va con la precisa.
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (sdk >= 31) {
        add("android.permission.BLUETOOTH_SCAN")
        add("android.permission.BLUETOOTH_ADVERTISE")
        add("android.permission.BLUETOOTH_CONNECT")
    }
    if (sdk >= 33) add("android.permission.NEARBY_WIFI_DEVICES")
}

/**
 * Permisos que se piden a la vez que los de [permisosNearby] pero sin los que se empareja igual: desde Android 17, la
 * red local, que solo hace falta para la sincronización automática en la wifi de casa. Si el móvil no la da, emparejar
 * y sincronizar por Bluetooth siguen funcionando.
 */
fun permisosOpcionales(sdk: Int): List<String> = if (sdk >= 37) listOf(SincronizacionWifi.PERMISO_RED_LOCAL) else emptyList()

/**
 * Si [permiso] es uno que este móvil concede en tiempo de ejecución a esta app: que la app lo declara para esta versión
 * de Android y que Android lo conoce como peligroso. Uno que no cumple eso no se puede conceder nunca (Android ni
 * siquiera lo pregunta), así que pedirlo dejaría a la persona en un bucle de «falta el permiso» con todo concedido.
 */
private fun seConcedeEnEsteMovil(context: Context, permiso: String): Boolean = try {
    val pm = context.packageManager
    val declarados = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
    permiso in declarados &&
        pm.getPermissionInfo(permiso, 0).protection == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS
} catch (e: PackageManager.NameNotFoundException) {
    false
} catch (e: RuntimeException) {
    false
}

private fun falta(context: Context, permiso: String): Boolean =
    seConcedeEnEsteMovil(context, permiso) &&
        ContextCompat.checkSelfPermission(context, permiso) != PackageManager.PERMISSION_GRANTED

/** Lo que falta para poder buscar el otro móvil por Bluetooth. Si está vacío, se empieza. */
private fun permisosQueFaltan(context: Context): List<String> {
    val faltan = permisosNearby(Build.VERSION.SDK_INT).filter { falta(context, it) }
    return sinPrecisaSiHayAproximada(faltan)
}

/**
 * Si la persona eligió «ubicación aproximada», Android no vuelve a ofrecer la precisa al pedirla: exigirla dejaría un
 * bucle de «falta el permiso». Con la aproximada concedida, la precisa no se cuenta como que falta.
 */
internal fun sinPrecisaSiHayAproximada(faltan: List<String>): List<String> =
    if (Manifest.permission.ACCESS_COARSE_LOCATION !in faltan) faltan - Manifest.permission.ACCESS_FINE_LOCATION else faltan

/** Lo que se pide al tocar Continuar: lo que falta y, ya puestos, lo opcional que tampoco está. */
private fun permisosAPedir(context: Context): List<String> =
    permisosQueFaltan(context) + permisosOpcionales(Build.VERSION.SDK_INT).filter { falta(context, it) }

private val FORMATO_FECHA = DateTimeFormatter.ofPattern("d 'de' MMMM, HH:mm", Locale.forLanguageTag("es-ES"))
    .withZone(AppConjunta.MADRID)

/**
 * Ajustes > Sincronizar: con quién está emparejado este móvil, cómo fue la última sincronización y el buzón, y los
 * botones de emparejar, sincronizar ahora y desemparejar. El título lo pone la pantalla interior de Ajustes.
 */
@Composable
internal fun PantallaSincronizacion(app: AppConjunta) {
    val context = LocalContext.current
    val nearby = app.nearby
    val estado by nearby.estado.collectAsStateWithLifecycle()
    val ultima by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val buzon by app.sincronizador.buzon.collectAsStateWithLifecycle()
    val hayBuzon = remember { app.buzon.configurado }
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    // Se vuelve a leer al cambiar el estado: tras emparejar o desemparejar, la sección lo refleja sin salir de Ajustes.
    val emparejado = remember(estado, emparejamientos) { app.emparejado() }
    var explicandoPara by remember { mutableStateOf<Modo?>(null) }
    var pidiendoPara by remember { mutableStateOf<Modo?>(null) }
    var sinPermiso by remember { mutableStateOf(false) }
    var confirmandoDesemparejar by remember { mutableStateOf(false) }
    var desemparejando by remember { mutableStateOf(false) }
    var noSePudoDesemparejar by remember { mutableStateOf(false) }
    val ambitoPantalla = rememberCoroutineScope()

    val pedirPermisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resultado ->
        val modo = pidiendoPara ?: return@rememberLauncherForActivityResult
        pidiendoPara = null
        // Lo que decide es lo que hace falta para el Bluetooth, no que se concediera todo lo pedido (lo opcional puede
        // no darse).
        if (permisosQueFaltan(context).isEmpty()) nearby.empezar(modo) else sinPermiso = true
    }

    fun pulsar(modo: Modo) {
        sinPermiso = false
        if (permisosQueFaltan(context).isEmpty()) nearby.empezar(modo) else explicandoPara = modo
    }

    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(
                if (emparejado) R.drawable.ic_check_circulo else R.drawable.ic_info,
                if (emparejado) Conjunta.colores.positivo else MaterialTheme.colorScheme.outline,
                tamano = 36.dp,
            )
            Text(textoEmparejado(app, emparejado), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(if (hayBuzon) R.string.sinc_automatica else R.string.sinc_automatica_sin_buzon), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(textoUltima(ultima), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (emparejado) {
            Text(
                textoBuzon(hayBuzon, buzon),
                style = MaterialTheme.typography.bodySmall,
                color = if (hayBuzon && buzon.fallo != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        when (val e = estado) {
            EstadoNearby.Inactivo -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pulsar(Modo.EMPAREJAR) }) {
                    Text(stringResource(if (emparejado) R.string.sinc_volver_a_emparejar else R.string.sinc_emparejar))
                }
                Button(onClick = { pulsar(Modo.SINCRONIZAR) }, enabled = emparejado) {
                    Text(stringResource(R.string.sinc_ahora))
                }
                if (hayBuzon && emparejado) {
                    // Por internet y sin el otro móvil: lo mismo que la app hace sola al abrirse y tras cada cambio.
                    TextButton(onClick = { comprobarBuzon(app) }, enabled = !buzon.enCurso) {
                        Text(stringResource(R.string.sinc_buzon_comprobar))
                    }
                }
            }
            is EstadoNearby.Codigo -> {
                Text(stringResource(R.string.sinc_codigo_titulo))
                // El código grande y espaciado, en su recuadro, para compararlo de un vistazo con el del otro móvil.
                Text(
                    e.codigo.toList().joinToString(" "),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(vertical = Espacio.l)
                        .semantics { contentDescription = e.codigo },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { nearby.responder(true) }) { Text(stringResource(R.string.sinc_coincide)) }
                    OutlinedButton(onClick = { nearby.responder(false) }) { Text(stringResource(R.string.sinc_no_coincide)) }
                }
            }
            is EstadoNearby.Hecho, is EstadoNearby.Fallo -> {
                Text(textoFinal(e), style = MaterialTheme.typography.bodyMedium)
                if (e is EstadoNearby.Fallo && e.codigo != null) {
                    // El código exacto de Nearby: con él se sabe qué ha fallado si hay que preguntar.
                    Text(
                        stringResource(R.string.sinc_fallo_codigo, e.codigo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ajustesParaArreglar((e as? EstadoNearby.Fallo)?.motivo)?.let { (texto, accion) ->
                        OutlinedButton(onClick = { abrirAjustes(context, accion) }) { Text(stringResource(texto)) }
                    }
                    TextButton(onClick = nearby::aceptarAviso) { Text(stringResource(R.string.sinc_vale)) }
                }
            }
            else -> {
                Text(textoEnCurso(e))
                TextButton(onClick = nearby::cancelar) { Text(stringResource(R.string.sinc_cancelar)) }
            }
        }
        if (sinPermiso) Text(stringResource(R.string.sinc_permiso_denegado), color = MaterialTheme.colorScheme.error)
        if (emparejado && estado == EstadoNearby.Inactivo) {
            // Aparte de los botones de cada día: no se toca por error, y antes de hacer nada pide confirmación.
            TextButton(
                onClick = {
                    noSePudoDesemparejar = false
                    confirmandoDesemparejar = true
                },
                enabled = !desemparejando,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(if (desemparejando) R.string.sinc_desemparejando else R.string.sinc_desemparejar))
            }
        }
        if (noSePudoDesemparejar) {
            Text(stringResource(R.string.sinc_desemparejar_no_se_pudo), color = MaterialTheme.colorScheme.error)
        }
    }

    if (confirmandoDesemparejar) {
        AlertDialog(
            onDismissRequest = { confirmandoDesemparejar = false },
            title = { Text(stringResource(R.string.sinc_desemparejar_titulo)) },
            text = { Text(stringResource(R.string.sinc_desemparejar_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmandoDesemparejar = false
                    desemparejando = true
                    ambitoPantalla.launch {
                        // El trabajo va en el ámbito de la app: termina aunque se salga de Ajustes a medias.
                        noSePudoDesemparejar = !app.ambito.async { desemparejar(app) }.await()
                        desemparejando = false
                    }
                }) { Text(stringResource(R.string.sinc_desemparejar_confirmar)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoDesemparejar = false }) { Text(stringResource(R.string.sinc_cancelar)) }
            },
        )
    }

    explicandoPara?.let { modo ->
        AlertDialog(
            onDismissRequest = { explicandoPara = null },
            title = { Text(stringResource(R.string.sinc_permiso_titulo)) },
            text = { Text(stringResource(R.string.sinc_permiso_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    explicandoPara = null
                    pidiendoPara = modo
                    pedirPermisos.launch(permisosAPedir(context).toTypedArray())
                }) { Text(stringResource(R.string.sinc_permiso_continuar)) }
            },
            dismissButton = {
                TextButton(onClick = { explicandoPara = null }) { Text(stringResource(R.string.sinc_cancelar)) }
            },
        )
    }
}

@Composable
private fun textoEmparejado(app: AppConjunta, emparejado: Boolean): String {
    if (!emparejado) return stringResource(R.string.sinc_sin_emparejar)
    val otra = app.preferencias.yo?.let { yo -> Persona.entries.firstOrNull { it != yo } }
    return if (otra != null) {
        stringResource(R.string.sinc_emparejado_con, app.preferencias.nombre(otra))
    } else {
        stringResource(R.string.sinc_emparejado_otro)
    }
}

@Composable
private fun textoUltima(u: UltimaSincronizacion?): String {
    if (u == null) return stringResource(R.string.sinc_nunca)
    val cuando = FORMATO_FECHA.format(Instant.ofEpochMilli(u.cuando))
    val via = stringResource(
        when (u.via) {
            Via.NEARBY -> R.string.sinc_via_nearby
            Via.WIFI -> R.string.sinc_via_wifi
            Via.BUZON -> R.string.sinc_via_buzon
        },
    )
    return if (u.ok) {
        stringResource(R.string.sinc_ultima_bien, cuando, via, u.enviados, u.recibidos)
    } else {
        stringResource(R.string.sinc_ultima_mal, cuando, via)
    }
}

@Composable
private fun textoBuzon(hayBuzon: Boolean, b: EstadoPasadaBuzon): String = when {
    !hayBuzon -> stringResource(R.string.sinc_buzon_sin_configurar)
    b.enCurso -> stringResource(R.string.sinc_buzon_en_curso)
    b.fallo != null -> stringResource(
        when (b.fallo) {
            "Red" -> R.string.sinc_buzon_fallo_red
            "VersionDistinta", "EsquemaDistinto" -> R.string.sinc_buzon_fallo_version
            "Lleno", "DemasiadoGrande" -> R.string.sinc_buzon_fallo_sitio
            else -> R.string.sinc_buzon_fallo_otro
        },
    )
    b.ultimaBien > 0 -> stringResource(R.string.sinc_buzon_al_dia, FORMATO_FECHA.format(Instant.ofEpochMilli(b.ultimaBien)))
    else -> stringResource(R.string.sinc_buzon_nunca)
}

/**
 * Desempareja este móvil y cancela sus tareas de sincronización. Bloquea: desde un hilo de fondo. Devuelve false si no
 * se pudo (casi siempre, una sincronización en marcha que no terminó a tiempo); entonces no ha cambiado nada.
 */
private fun desemparejar(app: AppConjunta): Boolean = try {
    ProgramacionSincronizacion.desemparejar(app)
    true
} catch (e: Exception) {
    false
}

/** Una pasada por el buzón pedida desde Ajustes. El resultado se ve en el estado del buzón, vaya bien o mal. */
private fun comprobarBuzon(app: AppConjunta) {
    app.ambito.launch {
        try {
            app.buzon.pasada()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Ya ha quedado en el estado del buzón, que es lo que enseña la pantalla.
        }
    }
}

/** El ajuste de Android que arregla [motivo], con el texto de su botón; null si no hay uno. */
private fun ajustesParaArreglar(motivo: MotivoFallo?): Pair<Int, String>? = when (motivo) {
    MotivoFallo.BLUETOOTH_APAGADO -> R.string.sinc_abrir_bluetooth to android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
    MotivoFallo.UBICACION_APAGADA -> R.string.sinc_abrir_ubicacion to android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
    MotivoFallo.SIN_PERMISO, MotivoFallo.NEARBY -> R.string.sinc_abrir_permisos to android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
    else -> null
}

private fun abrirAjustes(context: Context, accion: String) {
    val intent = android.content.Intent(accion).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    if (accion == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
        intent.data = android.net.Uri.fromParts("package", context.packageName, null)
    }
    try {
        context.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun textoEnCurso(e: EstadoNearby): String = stringResource(
    when (e) {
        is EstadoNearby.Buscando -> if (e.modo == Modo.EMPAREJAR) R.string.sinc_buscando_emparejar else R.string.sinc_buscando_sincronizar
        EstadoNearby.EsperandoAlOtro -> R.string.sinc_esperando_otro
        EstadoNearby.Sincronizando -> R.string.sinc_sincronizando
        else -> R.string.sinc_conectando
    },
)

@Composable
private fun textoFinal(e: EstadoNearby): String = when (e) {
    is EstadoNearby.Hecho -> stringResource(
        if (e.modo == Modo.EMPAREJAR) R.string.sinc_hecho_emparejar else R.string.sinc_hecho_sincronizar,
        e.enviados,
        e.recibidos,
    )
    is EstadoNearby.Fallo -> stringResource(
        when (e.motivo) {
            MotivoFallo.NO_ENCONTRADO -> R.string.sinc_fallo_no_encontrado
            MotivoFallo.NEARBY -> R.string.sinc_fallo_nearby
            MotivoFallo.BLUETOOTH_APAGADO -> R.string.sinc_fallo_bluetooth
            MotivoFallo.UBICACION_APAGADA -> R.string.sinc_fallo_ubicacion
            MotivoFallo.SIN_PERMISO -> R.string.sinc_fallo_permiso
            MotivoFallo.NO_COINCIDE -> R.string.sinc_fallo_no_coincide
            MotivoFallo.CANCELADO_OTRO -> R.string.sinc_fallo_cancelado_otro
            MotivoFallo.NO_EMPAREJADO -> R.string.sinc_fallo_no_emparejado
            MotivoFallo.VERSION -> R.string.sinc_fallo_version
            MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado
            MotivoFallo.CONEXION -> R.string.sinc_fallo_conexion
        },
    )
    else -> ""
}
