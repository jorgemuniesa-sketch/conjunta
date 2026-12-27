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
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.colorBaldosa

/**
 * Lo que se ve mientras se empareja o se sincroniza estando juntos: buscando, conectando, el código, el resultado. Si
 * algo falla, dice qué pasa con palabras, el código de Nearby cuando lo hay, el botón del ajuste que lo arregla y
 * «Volver a probar» ([alReintentar]). Mientras dura, la pantalla no se apaga: con ella apagada, muchos móviles dejan de
 * buscar por Bluetooth.
 *
 * Cada momento va en su panel dentro de la tarjeta: lo que está pasando, en una baldosa neutra con su indicador; lo que
 * ha salido bien, en verde suave; lo que ha fallado, en rojo suave. Los paneles se anuncian a los lectores de pantalla
 * sin interrumpir.
 */
@Composable
internal fun ProgresoNearby(
    estado: EstadoNearby,
    modo: Modo,
    alResponder: (Boolean) -> Unit,
    alCancelar: () -> Unit,
    alAceptar: () -> Unit,
    alReintentar: () -> Unit,
    alEmparejar: (Via) -> Unit = {},
) {
    val enMarcha = estado !is EstadoNearby.Inactivo && estado !is EstadoNearby.Hecho && estado !is EstadoNearby.Fallo
    if (enMarcha) PantallaEncendida()
    when (estado) {
        EstadoNearby.Inactivo -> Unit
        is EstadoNearby.Codigo -> CodigoAComparar(estado.codigo, alResponder)
        is EstadoNearby.Hecho -> Panel(Conjunta.colores.positivoSuave) {
            FilaPanel(R.drawable.ic_check_circulo, Conjunta.colores.positivo, textoHecho(estado), null)
            BotonesPanel { BotonTexto(onClick = alAceptar, modifier = ALTO) { Text(stringResource(R.string.sinc_vale)) } }
        }
        is EstadoNearby.Fallo -> AvisoFallo(estado, modo, alAceptar, alReintentar, alEmparejar)
        is EstadoNearby.Buscando -> Panel(colorBaldosa()) {
            FilaPanel(
                null,
                MaterialTheme.colorScheme.primary,
                stringResource(if (estado.via == Via.WIFI) R.string.sinc_buscando_wifi else R.string.sinc_buscando),
                stringResource(
                    when {
                        estado.via == Via.WIFI -> R.string.sinc_buscando_emparejar_wifi
                        estado.modo == Modo.EMPAREJAR -> R.string.sinc_buscando_emparejar
                        else -> R.string.sinc_buscando_sincronizar
                    },
                ) +
                    " " + stringResource(R.string.sinc_buscando_rato),
            )
            if (estado.ubicacionApagada) {
                FilaPanel(R.drawable.ic_info, Conjunta.colores.atencion, null, stringResource(R.string.sinc_buscando_sin_ubicacion))
            }
            BotonesPanel { BotonTexto(onClick = alCancelar, modifier = ALTO) { Text(stringResource(R.string.sinc_cancelar)) } }
        }
        else -> Panel(colorBaldosa()) {
            val (titulo, detalle) = when (estado) {
                EstadoNearby.EsperandoAlOtro -> R.string.sinc_esperando_otro to null
                EstadoNearby.Sincronizando -> R.string.sinc_sincronizando to null
                else -> R.string.sinc_conectando to R.string.sinc_conectando_detalle
            }
            FilaPanel(null, MaterialTheme.colorScheme.primary, stringResource(titulo), detalle?.let { stringResource(it) })
            BotonesPanel { BotonTexto(onClick = alCancelar, modifier = ALTO) { Text(stringResource(R.string.sinc_cancelar)) } }
        }
    }
}

/**
 * El código de seis cifras que tiene que salir igual en los dos móviles: cada cifra en su baldosa, grande y en la letra
 * de las cifras, en dos grupos de tres para leerlo de un vistazo. Los lectores de pantalla lo leen entero. Debajo, las
 * dos respuestas; «Coincide» da un toque de confirmación.
 */
@Composable
private fun CodigoAComparar(codigo: String, alResponder: (Boolean) -> Unit) {
    val haptico = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        Text(
            stringResource(R.string.sinc_codigo_titulo),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = codigo },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            codigo.forEachIndexed { i, cifra ->
                // Un hueco mayor en medio: dos grupos de tres se comparan mejor que seis cifras seguidas.
                if (i > 0 && i == codigo.length / 2 && codigo.length >= 6) Spacer(Modifier.width(Espacio.s))
                Box(
                    Modifier
                        .weight(1f, fill = false)
                        .size(width = 44.dp, height = 58.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        cifra.toString(),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BotonContorno(onClick = { alResponder(false) }, modifier = Modifier.weight(1f).then(ALTO)) {
                Text(stringResource(R.string.sinc_no_coincide))
            }
            Boton(
                onClick = {
                    haptico.performHapticFeedback(HapticFeedbackType.Confirm)
                    alResponder(true)
                },
                modifier = Modifier.weight(1f).then(ALTO),
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.sinc_coincide), Modifier.padding(start = Espacio.s))
            }
        }
    }
}

/** Donde empieza el texto de un panel: la columna del icono y su separación. */
private val SANGRIA_PANEL = 24.dp + Espacio.m

/** Todo lo que se toca en estos paneles mide al menos 48 dp. */
private val ALTO = Modifier.heightIn(min = 48.dp)

/**
 * Un recuadro dentro de la tarjeta: lo que pasa ahora, aparte de lo que explica la tarjeta. Con el radio de las
 * baldosas y su mismo relleno; se anuncia a los lectores de pantalla en cuanto cambia.
 */
@Composable
private fun Panel(fondo: Color, contenido: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(fondo)
            .padding(start = Espacio.l, end = Espacio.l, top = Espacio.l, bottom = Espacio.s)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
        content = contenido,
    )
}

/** Los botones de un panel, abajo a la derecha, sin que el último quede pegado al borde. */
@Composable
private fun BotonesPanel(sangria: Boolean = true, contenido: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = if (sangria) SANGRIA_PANEL else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(Espacio.s, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { contenido() }
}

/**
 * Una línea del panel: el icono (o un indicador de progreso si [icono] es null) en una columna estrecha y, al lado, el
 * título y el detalle, alineados entre líneas.
 */
@Composable
private fun FilaPanel(@DrawableRes icono: Int?, color: Color, titulo: String?, detalle: String?, tituloEnColor: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (icono == null) {
                CircularProgressIndicator(Modifier.size(20.dp), color = color, strokeWidth = 2.dp, trackColor = color.copy(alpha = 0.16f))
            } else {
                Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            if (titulo != null) {
                Text(
                    titulo,
                    style = MaterialTheme.typography.titleSmall,
                    // Lo que ha salido bien o mal lleva el título en su color y en seminegrita, como un aviso.
                    fontWeight = if (tituloEnColor) FontWeight.SemiBold else null,
                    color = if (tituloEnColor) color else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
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
private fun AvisoFallo(
    estado: EstadoNearby.Fallo,
    modo: Modo,
    alAceptar: () -> Unit,
    alReintentar: () -> Unit,
    alEmparejar: (Via) -> Unit,
) {
    val context = LocalContext.current
    // Al activar el Bluetooth desde el aviso de Android, se vuelve a probar sola.
    val activarBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) alReintentar()
    }
    Panel(Conjunta.colores.negativoSuave) {
        FilaPanel(R.drawable.ic_error_circulo, Conjunta.colores.negativo, stringResource(tituloFallo(estado.motivo)), textoFallo(estado, modo), tituloEnColor = true)
        if (estado.ubicacionApagada && estado.motivo in setOf(MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA)) {
            FilaPanel(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant, null, stringResource(R.string.sinc_fallo_ubicacion_apagada))
        }
        if (estado.codigo != null) {
            // El código exacto de Nearby: con él se sabe qué ha fallado si hay que preguntar.
            Text(
                stringResource(R.string.sinc_fallo_codigo, estado.codigo),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = SANGRIA_PANEL),
            )
        }
        val otroCamino = otroCamino(estado, modo)
        if (otroCamino == OtroCamino.VOLVER_A_EMPAREJAR) {
            FilaPanel(R.drawable.ic_info, MaterialTheme.colorScheme.onSurfaceVariant, null, stringResource(R.string.sinc_fallo_movil_nuevo))
        }
        // Lo que lo arregla, ancho y primero; debajo, «Vale» y volver a probar (destacado si no hay nada que arreglar).
        val arreglo = arreglo(estado)
        Column(Modifier.fillMaxWidth().padding(start = SANGRIA_PANEL), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            arreglo?.let { arreglo ->
                Boton(
                    onClick = {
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
                    },
                    modifier = Modifier.fillMaxWidth().then(ALTO),
                ) { Text(stringResource(arreglo.texto)) }
            }
            otroCamino?.let { camino ->
                BotonContorno(onClick = { alEmparejar(camino.via) }, modifier = Modifier.fillMaxWidth().then(ALTO)) {
                    Text(stringResource(camino.texto))
                }
            }
            BotonesPanel(sangria = false) {
                BotonTexto(onClick = alAceptar, modifier = ALTO) { Text(stringResource(R.string.sinc_vale)) }
                if (estado.motivo != MotivoFallo.VERSION) {
                    if (arreglo != null) {
                        BotonContorno(onClick = alReintentar, modifier = ALTO) { Text(stringResource(R.string.sinc_volver_a_probar)) }
                    } else {
                        Boton(onClick = alReintentar, modifier = ALTO) { Text(stringResource(R.string.sinc_volver_a_probar)) }
                    }
                }
            }
        }
    }
}

/** Lo que queda por hacer cuando ningún ajuste lo arregla: emparejar otra vez, o hacerlo por la wifi de casa. */
internal enum class OtroCamino(@StringRes val texto: Int, val via: Via) {
    VOLVER_A_EMPAREJAR(R.string.sinc_volver_a_emparejar, Via.NEARBY),
    POR_WIFI(R.string.sinc_emparejar_wifi, Via.WIFI),
}

/**
 * Qué otro camino se ofrece tras [estado]. Al sincronizar sin dar con el otro móvil, volver a emparejar: es lo que pasa
 * cuando uno de los dos ha cambiado de móvil, que el nuevo no es el que este conoce. Al emparejar por Bluetooth sin que
 * salga, hacerlo por la wifi.
 */
internal fun otroCamino(estado: EstadoNearby.Fallo, modo: Modo): OtroCamino? = when {
    modo == Modo.SINCRONIZAR && estado.motivo in SIN_DAR_CON_EL_OTRO -> OtroCamino.VOLVER_A_EMPAREJAR
    modo == Modo.EMPAREJAR && estado.via == Via.NEARBY && estado.motivo in FALLA_EL_BLUETOOTH -> OtroCamino.POR_WIFI
    else -> null
}

private val SIN_DAR_CON_EL_OTRO =
    setOf(MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA, MotivoFallo.NO_EMPAREJADO, MotivoFallo.FALLO_GOOGLE, MotivoFallo.NEARBY)
private val FALLA_EL_BLUETOOTH = setOf(
    MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA, MotivoFallo.NEARBY, MotivoFallo.FALLO_GOOGLE,
    MotivoFallo.GOOGLE_PLAY, MotivoFallo.BLUETOOTH_ERROR, MotivoFallo.OTRA_APP,
)

/** Android no ha dado los permisos para buscar el otro móvil por [via]: qué falta y el botón que lleva a darlos. */
@Composable
internal fun AvisoSinPermiso(via: Via = Via.NEARBY) {
    val context = LocalContext.current
    Panel(Conjunta.colores.negativoSuave) {
        FilaPanel(
            R.drawable.ic_error_circulo,
            Conjunta.colores.negativo,
            stringResource(R.string.sinc_fallo_permiso_titulo),
            stringResource(if (via == Via.WIFI) R.string.sinc_permiso_denegado_wifi else R.string.sinc_permiso_denegado),
            tituloEnColor = true,
        )
        Boton(
            onClick = { abrir(context, Arreglo.PERMISOS) },
            modifier = Modifier.fillMaxWidth().padding(start = SANGRIA_PANEL, bottom = Espacio.s).then(ALTO),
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
    WIFI(R.string.sinc_abrir_wifi),
}

/** El ajuste que arregla [estado], o null si no hay uno (entonces basta con volver a probar). */
internal fun arreglo(estado: EstadoNearby.Fallo): Arreglo? = when (estado.motivo) {
    MotivoFallo.BLUETOOTH_APAGADO -> Arreglo.ACTIVAR_BLUETOOTH
    MotivoFallo.BLUETOOTH_ERROR -> Arreglo.ABRIR_BLUETOOTH
    MotivoFallo.UBICACION_APAGADA -> Arreglo.UBICACION
    MotivoFallo.SIN_PERMISO, MotivoFallo.NEARBY -> Arreglo.PERMISOS
    MotivoFallo.GOOGLE_PLAY -> Arreglo.GOOGLE_PLAY
    MotivoFallo.SIN_WIFI -> Arreglo.WIFI
    MotivoFallo.NO_ENCONTRADO, MotivoFallo.NO_CONECTA -> if (estado.ubicacionApagada) Arreglo.UBICACION else null
    else -> null
}

/** Abre el ajuste de Android de [arreglo]; si ese móvil no lo tiene, los ajustes generales. */
internal fun abrir(context: Context, arreglo: Arreglo) {
    val intent = when (arreglo) {
        Arreglo.ACTIVAR_BLUETOOTH, Arreglo.ABRIR_BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        Arreglo.UBICACION -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        Arreglo.PERMISOS -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        Arreglo.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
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
    MotivoFallo.FALLO_GOOGLE -> R.string.sinc_fallo_google_titulo
    MotivoFallo.SIN_WIFI -> R.string.sinc_fallo_sin_wifi_titulo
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
    MotivoFallo.RELOJ -> R.string.sinc_fallo_reloj_titulo
    MotivoFallo.OCUPADO -> R.string.sinc_fallo_ocupado_titulo
    MotivoFallo.CONEXION -> R.string.sinc_fallo_conexion_titulo
}

/** El detalle de un fallo: qué hacer. */
@Composable
internal fun textoFallo(e: EstadoNearby.Fallo, modo: Modo): String = when (e.motivo) {
    MotivoFallo.NO_ENCONTRADO -> stringResource(
        if (e.via == Via.WIFI) R.string.sinc_fallo_no_encontrado_wifi else R.string.sinc_fallo_no_encontrado,
        stringResource(
            when {
                e.via == Via.WIFI -> R.string.sinc_emparejar_wifi
                modo == Modo.EMPAREJAR -> R.string.sinc_emparejar
                else -> R.string.sinc_ahora
            },
        ),
    )
    else -> stringResource(
        when (e.motivo) {
            MotivoFallo.NO_CONECTA -> if (e.via == Via.WIFI) R.string.sinc_fallo_no_conecta_wifi else R.string.sinc_fallo_no_conecta
            MotivoFallo.NEARBY -> R.string.sinc_fallo_nearby
            MotivoFallo.FALLO_GOOGLE -> R.string.sinc_fallo_google
            MotivoFallo.SIN_WIFI -> R.string.sinc_fallo_sin_wifi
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
            MotivoFallo.RELOJ -> R.string.sinc_fallo_reloj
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
