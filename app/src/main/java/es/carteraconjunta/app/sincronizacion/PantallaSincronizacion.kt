package es.carteraconjunta.app.sincronizacion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.TiempoDicho
import es.carteraconjunta.core.sincronizacion.DireccionBuzon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.Instant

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

/** `hace 5 minutos`, `ayer a las 20:10`, `el 3 de octubre` ([TiempoDicho]). */
internal fun cuandoDicho(ms: Long, ahora: Long): String = TiempoDicho.hace(Instant.ofEpochMilli(ms), Instant.ofEpochMilli(ahora))

/**
 * Ajustes > Sincronizar. Las tres formas de que los dos móviles se pasen los cambios, cada una en su tarjeta con su
 * estado y su acción: por internet (el buzón cifrado, automática), estando juntos (Bluetooth, «Sincronizar ahora») y
 * en casa (la misma wifi, automática). El emparejamiento va aparte, abajo; mientras el móvil no está emparejado va
 * arriba del todo, porque sin él no funciona ninguna. El título lo pone la pantalla interior de Ajustes.
 */
@Composable
internal fun PantallaSincronizacion(app: AppConjunta) {
    val context = LocalContext.current
    val nearby = app.nearby
    val estadoNearby by nearby.estado.collectAsStateWithLifecycle()
    val ultima by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val buzon by app.sincronizador.buzon.collectAsStateWithLifecycle()
    val direccion by app.buzon.direccion.collectAsStateWithLifecycle()
    val leida by app.buzon.leida.collectAsStateWithLifecycle()
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    // Se vuelve a leer al cambiar el estado: tras emparejar o desemparejar, la pantalla lo refleja sin salir de Ajustes.
    val emparejado = remember(estadoNearby, emparejamientos) { app.emparejado() }
    val porVia = remember(ultima, emparejamientos) { EstadoSincronizacion(app).let { e -> Via.entries.associateWith(e::bienPor) } }
    val ahora by horaDeAhora()
    val otro = nombreDelOtro(app)

    var explicandoPara by remember { mutableStateOf<Modo?>(null) }
    var pidiendoPara by remember { mutableStateOf<Modo?>(null) }
    var sinPermiso by remember { mutableStateOf(false) }
    var confirmandoDesemparejar by remember { mutableStateOf(false) }
    var desemparejando by remember { mutableStateOf(false) }
    var noSePudoDesemparejar by remember { mutableStateOf(false) }
    var editandoDireccion by rememberSaveable { mutableStateOf(false) }
    var confirmandoQuitar by remember { mutableStateOf(false) }
    // Si el móvil ya estaba emparejado al tocar Emparejar: un emparejamiento nuevo no cambia de sitio al salir bien.
    var emparejadoAlEmpezar by remember { mutableStateOf<Boolean?>(null) }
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
        if (modo == Modo.EMPAREJAR) emparejadoAlEmpezar = emparejado
        if (permisosQueFaltan(context).isEmpty()) nearby.empezar(modo) else explicandoPara = modo
    }

    // El progreso de Nearby sale junto al botón que lo empezó. Un primer emparejamiento se queda arriba hasta «Vale».
    val enCursoPara = nearby.modo.takeIf { estadoNearby != EstadoNearby.Inactivo }
    val emparejarArriba = !emparejado || enCursoPara == Modo.EMPAREJAR && emparejadoAlEmpezar == false
    val progreso: @Composable (Modo) -> Unit = { modo ->
        if (enCursoPara == modo) ProgresoNearby(estadoNearby, nearby::responder, nearby::cancelar, nearby::aceptarAviso)
    }
    val tarjetaEmparejar: @Composable () -> Unit = {
        TarjetaEmparejamiento(
            emparejado = emparejado,
            otro = otro,
            enCurso = enCursoPara != null,
            desemparejando = desemparejando,
            noSePudoDesemparejar = noSePudoDesemparejar,
            sinPermiso = sinPermiso && pidiendoPara == null,
            alEmparejar = { pulsar(Modo.EMPAREJAR) },
            alDesemparejar = {
                noSePudoDesemparejar = false
                confirmandoDesemparejar = true
            },
            progreso = { progreso(Modo.EMPAREJAR) },
        )
    }

    Text(stringResource(R.string.sinc_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (emparejarArriba) tarjetaEmparejar()

    TarjetaInternet(
        app = app,
        leida = leida,
        direccion = direccion,
        estado = buzon,
        emparejado = emparejado,
        otro = otro,
        ahora = ahora,
        alAnadir = { editandoDireccion = true },
        alQuitar = { confirmandoQuitar = true },
    )

    TarjetaForma(R.drawable.ic_sinc_bluetooth, R.string.sinc_juntos_titulo, R.string.sinc_juntos_subtitulo) {
        Texto(stringResource(R.string.sinc_juntos_texto))
        UltimaVez(porVia.getValue(Via.NEARBY), ahora, R.string.sinc_juntos_nunca)
        if (enCursoPara == Modo.SINCRONIZAR) {
            progreso(Modo.SINCRONIZAR)
        } else {
            Button(onClick = { pulsar(Modo.SINCRONIZAR) }, enabled = emparejado && enCursoPara == null) {
                Icon(painterResource(R.drawable.ic_sinc_bluetooth), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.sinc_ahora), Modifier.padding(start = Espacio.s))
            }
        }
        if (sinPermiso && enCursoPara == null && !emparejarArriba) AvisoError(stringResource(R.string.sinc_permiso_denegado))
    }

    TarjetaForma(R.drawable.ic_sinc_wifi, R.string.sinc_casa_titulo, R.string.sinc_casa_subtitulo) {
        Texto(stringResource(R.string.sinc_casa_texto))
        UltimaVez(porVia.getValue(Via.WIFI), ahora, R.string.sinc_casa_nunca)
    }

    if (!emparejarArriba) tarjetaEmparejar()

    if (editandoDireccion) DialogoDireccionBuzon(app, inicial = direccion.orEmpty(), alCerrar = { editandoDireccion = false })

    if (confirmandoQuitar) {
        AlertDialog(
            onDismissRequest = { confirmandoQuitar = false },
            title = { Text(stringResource(R.string.sinc_quitar_titulo)) },
            text = { Text(stringResource(R.string.sinc_quitar_texto)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmandoQuitar = false
                        // En el ámbito de la app: la última pasada por el buzón que se quita termina aunque se salga.
                        app.ambito.launch { app.buzon.cambiar(null) }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.sinc_internet_quitar)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoQuitar = false }) { Text(stringResource(R.string.sinc_cancelar)) }
            },
        )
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

/** El nombre de la otra persona, para decir «el móvil de Luis»; «tu pareja» si este móvil aún no sabe de quién es. */
@Composable
private fun nombreDelOtro(app: AppConjunta): String {
    val otra = app.preferencias.yo?.let { yo -> Persona.entries.firstOrNull { it != yo } }
    return otra?.let(app.preferencias::nombre) ?: stringResource(R.string.sinc_tu_pareja)
}

/** Una de las formas de sincronizar: su tarjeta, con icono, título y la línea que dice cómo es. */
@Composable
private fun TarjetaForma(@DrawableRes icono: Int, @StringRes titulo: Int, @StringRes subtitulo: Int, contenido: @Composable ColumnScope.() -> Unit) {
    Tarjeta {
        CabeceraSeccion(stringResource(titulo), icono = icono, subtitulo = stringResource(subtitulo))
        contenido()
    }
}

/** Por internet: el buzón cifrado. Sin dirección, qué es y cómo se activa; con ella, cómo va y qué se puede hacer. */
@Composable
private fun TarjetaInternet(
    app: AppConjunta,
    leida: Boolean,
    direccion: String?,
    estado: EstadoPasadaBuzon,
    emparejado: Boolean,
    otro: String,
    ahora: Long,
    alAnadir: () -> Unit,
    alQuitar: () -> Unit,
) {
    TarjetaForma(R.drawable.ic_sinc_nube, R.string.sinc_internet_titulo, R.string.sinc_internet_subtitulo) {
        when {
            !leida -> Cargando(compacto = true)
            direccion == null -> {
                Texto(stringResource(R.string.sinc_internet_que_es))
                Button(onClick = alAnadir) { Text(stringResource(R.string.sinc_internet_anadir)) }
                ComoSeActiva()
            }
            else -> {
                EstadoInternet(estado, emparejado, ahora)
                if (emparejado && estado.fallo == null && !estado.enCurso) LineaDelOtro(estado, otro)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Icon(
                        painterResource(R.drawable.ic_enlace),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        DireccionBuzon.sinEsquema(direccion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    if (emparejado) {
                        FilledTonalButton(onClick = { comprobarBuzon(app) }, enabled = !estado.enCurso) {
                            Text(stringResource(R.string.sinc_internet_comprobar))
                        }
                    }
                    OutlinedButton(onClick = alAnadir) { Text(stringResource(R.string.sinc_internet_cambiar)) }
                    TextButton(
                        onClick = alQuitar,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(R.string.sinc_internet_quitar)) }
                }
            }
        }
    }
}

/** Cómo va el buzón: al día, comprobando, sin usar o con un fallo y por qué, con la hora de la última pasada. */
@Composable
private fun EstadoInternet(estado: EstadoPasadaBuzon, emparejado: Boolean, ahora: Long) {
    val positivo = Conjunta.colores.positivo
    when {
        !emparejado -> FilaEstado(
            R.drawable.ic_info,
            MaterialTheme.colorScheme.outline,
            stringResource(R.string.sinc_internet_sin_emparejar),
            stringResource(R.string.sinc_internet_sin_emparejar_detalle),
        )
        estado.enCurso -> FilaEstado(null, MaterialTheme.colorScheme.primary, stringResource(R.string.sinc_internet_comprobando), null)
        estado.fallo != null -> FilaEstado(
            R.drawable.ic_error_circulo,
            MaterialTheme.colorScheme.error,
            stringResource(R.string.sinc_internet_con_fallo),
            stringResource(textoFalloBuzon(estado.fallo)) +
                (estado.ultimoIntento.takeIf { it > 0 }?.let { " " + stringResource(R.string.sinc_internet_intento, cuandoDicho(it, ahora)) } ?: ""),
            colorTitulo = MaterialTheme.colorScheme.error,
        )
        estado.ultimaBien > 0 -> FilaEstado(
            R.drawable.ic_check_circulo,
            positivo,
            stringResource(R.string.sinc_internet_al_dia),
            stringResource(R.string.sinc_internet_ultima, cuandoDicho(estado.ultimaBien, ahora)),
        )
        else -> FilaEstado(
            R.drawable.ic_sincronizar,
            MaterialTheme.colorScheme.outline,
            stringResource(R.string.sinc_internet_sin_usar),
            stringResource(R.string.sinc_internet_sin_usar_detalle),
        )
    }
}

/** Lo que se vio del otro móvil en la última pasada: si también pasa por el buzón y si le falta algo de este. */
@Composable
private fun LineaDelOtro(estado: EstadoPasadaBuzon, otro: String) {
    val texto = when (estado.otroEnElBuzon) {
        true -> if (estado.alOtroLeFaltan == 0) {
            stringResource(R.string.sinc_internet_otro_al_dia, otro)
        } else {
            pluralStringResource(R.plurals.sinc_internet_otro_le_faltan, estado.alOtroLeFaltan, estado.alOtroLeFaltan, otro)
        }
        false -> stringResource(R.string.sinc_internet_otro_no_esta, otro)
        null -> return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(R.drawable.ic_pareja),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}

/** El tipo de fallo de la última pasada, dicho para quien no es informático. */
@StringRes
internal fun textoFalloBuzon(fallo: String): Int = when (fallo) {
    "Red", "red" -> R.string.sinc_buzon_fallo_red
    "Servicio", "NoAutorizado" -> R.string.sinc_buzon_fallo_direccion
    "VersionDistinta", "EsquemaDistinto" -> R.string.sinc_buzon_fallo_version
    "Lleno", "DemasiadoGrande" -> R.string.sinc_buzon_fallo_sitio
    else -> R.string.sinc_buzon_fallo_otro
}

/** «Cómo se activa»: los pasos para poner el buzón en Cloudflare, plegados hasta que se piden. */
@Composable
private fun ComoSeActiva() {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val giro by animateFloatAsState(if (abierto) 90f else 0f, label = "giro")
    val estado = stringResource(if (abierto) R.string.sinc_abierto else R.string.sinc_cerrado)
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button) { abierto = !abierto }
                .heightIn(min = 48.dp)
                .semantics { stateDescription = estado },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sinc_internet_como),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp).rotate(giro),
            )
        }
        AnimatedVisibility(abierto) {
            Column(Modifier.padding(top = Espacio.xs), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                listOf(
                    R.string.sinc_paso_1, R.string.sinc_paso_2, R.string.sinc_paso_3,
                    R.string.sinc_paso_4, R.string.sinc_paso_5, R.string.sinc_paso_6,
                ).forEachIndexed { i, paso -> Paso(i + 1, stringResource(paso)) }
                Texto(stringResource(R.string.sinc_pasos_nota))
            }
        }
    }
}

/** Un paso numerado: el número en su círculo y el texto al lado. */
@Composable
private fun Paso(numero: Int, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(numero.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(texto, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/**
 * El emparejamiento: sin emparejar, lo primero que hay que hacer; emparejado, con quién, volver a emparejar y
 * desemparejar. [progreso] pinta lo que pasa mientras se empareja.
 */
@Composable
private fun TarjetaEmparejamiento(
    emparejado: Boolean,
    otro: String,
    enCurso: Boolean,
    desemparejando: Boolean,
    noSePudoDesemparejar: Boolean,
    sinPermiso: Boolean,
    alEmparejar: () -> Unit,
    alDesemparejar: () -> Unit,
    progreso: @Composable () -> Unit,
) {
    Tarjeta {
        if (emparejado) {
            CabeceraSeccion(stringResource(R.string.sinc_emparejamiento), icono = R.drawable.ic_enlace)
            FilaEstado(R.drawable.ic_check_circulo, Conjunta.colores.positivo, stringResource(R.string.sinc_emparejado_con, otro), null)
            Texto(stringResource(R.string.sinc_emparejamiento_texto))
        } else {
            CabeceraSeccion(stringResource(R.string.sinc_emparejar_titulo), icono = R.drawable.ic_enlace)
            Texto(stringResource(R.string.sinc_emparejar_texto))
        }
        progreso()
        if (!enCurso) {
            if (emparejado) {
                OutlinedButton(onClick = alEmparejar) { Text(stringResource(R.string.sinc_volver_a_emparejar)) }
                TextButton(
                    onClick = alDesemparejar,
                    enabled = !desemparejando,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(if (desemparejando) R.string.sinc_desemparejando else R.string.sinc_desemparejar)) }
            } else {
                Button(onClick = alEmparejar) { Text(stringResource(R.string.sinc_emparejar)) }
            }
        }
        if (sinPermiso && !enCurso) AvisoError(stringResource(R.string.sinc_permiso_denegado))
        if (noSePudoDesemparejar) AvisoError(stringResource(R.string.sinc_desemparejar_no_se_pudo))
    }
}

/** Lo que se ve mientras se empareja o se sincroniza estando juntos: buscando, el código, el resultado. */
@Composable
private fun ProgresoNearby(estado: EstadoNearby, alResponder: (Boolean) -> Unit, alCancelar: () -> Unit, alAceptar: () -> Unit) {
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
            FilaEstado(R.drawable.ic_check_circulo, Conjunta.colores.positivo, textoFinal(estado), null)
            TextButton(onClick = alAceptar) { Text(stringResource(R.string.sinc_vale)) }
        }
        is EstadoNearby.Fallo -> {
            val context = LocalContext.current
            AvisoError(textoFinal(estado))
            if (estado.codigo != null) {
                // El código exacto de Nearby: con él se sabe qué ha fallado si hay que preguntar.
                Text(
                    stringResource(R.string.sinc_fallo_codigo, estado.codigo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                ajustesParaArreglar(estado.motivo)?.let { (texto, accion) ->
                    OutlinedButton(onClick = { abrirAjustes(context, accion) }) { Text(stringResource(texto)) }
                }
                TextButton(onClick = alAceptar) { Text(stringResource(R.string.sinc_vale)) }
            }
        }
        else -> {
            FilaEstado(null, MaterialTheme.colorScheme.primary, textoEnCurso(estado), null)
            TextButton(onClick = alCancelar) { Text(stringResource(R.string.sinc_cancelar)) }
        }
    }
}

/**
 * Una línea de estado: su icono en un círculo del color que toca (o un indicador de progreso si [icono] es null), y al
 * lado lo que pasa y, debajo, el detalle.
 */
@Composable
private fun FilaEstado(
    @DrawableRes icono: Int?,
    color: Color,
    titulo: String,
    detalle: String?,
    colorTitulo: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        if (icono == null) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = color, strokeWidth = 2.5.dp)
            }
        } else {
            IconoCirculo(icono, color, tamano = 36.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, color = colorTitulo)
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Cuándo fue la última vez por esta forma, o [nunca] si aún no ha habido ninguna. */
@Composable
private fun UltimaVez(cuando: Long, ahora: Long, @StringRes nunca: Int) {
    Text(
        if (cuando > 0) stringResource(R.string.sinc_ultima_vez, cuandoDicho(cuando, ahora)) else stringResource(nunca),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Texto(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AvisoError(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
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
            app.buzon.pasada(BuzonApp.ESPERA_OCUPADO_MS)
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
