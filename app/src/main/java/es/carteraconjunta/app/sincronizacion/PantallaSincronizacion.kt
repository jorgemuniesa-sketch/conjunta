package es.carteraconjunta.app.sincronizacion

import android.Manifest
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.colorBaldosa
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
 * arriba del todo, con los dos aros que se juntan, porque sin él no funciona ninguna. El título lo pone la pantalla
 * interior de Ajustes.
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
    val este = app.preferencias.yo?.let(app.preferencias::nombre) ?: stringResource(R.string.sinc_este_movil)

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
        if (enCursoPara == modo) {
            ProgresoNearby(estadoNearby, modo, nearby::responder, nearby::cancelar, nearby::aceptarAviso) {
                nearby.aceptarAviso()
                pulsar(modo)
            }
        }
    }
    val tarjetaEmparejar: @Composable () -> Unit = {
        TarjetaEmparejamiento(
            emparejado = emparejado,
            este = este,
            otro = otro,
            estado = estadoNearby.takeIf { enCursoPara == Modo.EMPAREJAR } ?: EstadoNearby.Inactivo,
            // Mientras se empareja cuenta cómo estaba al empezar: el emparejamiento nuevo se guarda antes de acabar.
            volviendo = if (enCursoPara == Modo.EMPAREJAR) emparejadoAlEmpezar == true else emparejado,
            ocupado = enCursoPara != null,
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

    if (emparejarArriba) {
        Text(stringResource(R.string.sinc_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tarjetaEmparejar()
    } else {
        // Emparejados: lo primero, cómo vais; las tres formas, debajo.
        CabeceraEmparejados(otro, recordarSincronizacionBreve(app), ahora)
    }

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
            Button(
                onClick = { pulsar(Modo.SINCRONIZAR) },
                enabled = emparejado && enCursoPara == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(painterResource(R.drawable.ic_sinc_bluetooth), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.sinc_ahora), Modifier.padding(start = Espacio.s))
            }
            // Un botón apagado dice por qué.
            if (!emparejado) {
                Text(
                    stringResource(R.string.sinc_ahora_sin_emparejar),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (sinPermiso && enCursoPara == null && !emparejarArriba) AvisoSinPermiso()
    }

    TarjetaForma(R.drawable.ic_sinc_wifi, R.string.sinc_casa_titulo, R.string.sinc_casa_subtitulo) {
        Texto(stringResource(R.string.sinc_casa_texto))
        UltimaVez(porVia.getValue(Via.WIFI), ahora, R.string.sinc_casa_nunca)
    }

    if (!emparejarArriba) tarjetaEmparejar()

    if (editandoDireccion) DialogoDireccionBuzon(app, inicial = direccion.orEmpty(), alCerrar = { editandoDireccion = false })

    if (confirmandoQuitar) {
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_quitar_titulo),
            texto = stringResource(R.string.sinc_quitar_texto),
            confirmar = stringResource(R.string.sinc_internet_quitar),
            alConfirmar = {
                confirmandoQuitar = false
                // En el ámbito de la app: la última pasada por el buzón que se quita termina aunque se salga.
                app.ambito.launch { app.buzon.cambiar(null) }
            },
            cancelar = stringResource(R.string.sinc_cancelar),
            alCancelar = { confirmandoQuitar = false },
            destructivo = true,
        )
    }

    if (confirmandoDesemparejar) {
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_desemparejar_titulo),
            texto = stringResource(R.string.sinc_desemparejar_texto),
            confirmar = stringResource(R.string.sinc_desemparejar_confirmar),
            alConfirmar = {
                confirmandoDesemparejar = false
                desemparejando = true
                ambitoPantalla.launch {
                    // El trabajo va en el ámbito de la app: termina aunque se salga de Ajustes a medias.
                    noSePudoDesemparejar = !app.ambito.async { desemparejar(app) }.await()
                    desemparejando = false
                }
            },
            cancelar = stringResource(R.string.sinc_cancelar),
            alCancelar = { confirmandoDesemparejar = false },
            destructivo = true,
        )
    }

    explicandoPara?.let { modo ->
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_permiso_titulo),
            texto = stringResource(R.string.sinc_permiso_texto),
            confirmar = stringResource(R.string.sinc_permiso_continuar),
            alConfirmar = {
                explicandoPara = null
                pidiendoPara = modo
                pedirPermisos.launch(permisosAPedir(context).toTypedArray())
            },
            cancelar = stringResource(R.string.sinc_cancelar),
            alCancelar = { explicandoPara = null },
        )
    }
}

/** El nombre de la otra persona, para decir «el móvil de Luis»; «tu pareja» si este móvil aún no sabe de quién es. */
@Composable
private fun nombreDelOtro(app: AppConjunta): String {
    val otra = app.preferencias.yo?.let { yo -> Persona.entries.firstOrNull { it != yo } }
    return otra?.let(app.preferencias::nombre) ?: stringResource(R.string.sinc_tu_pareja)
}

/**
 * Una de las formas de sincronizar: su tarjeta, con su icono en su baldosa, el título y la línea que dice cómo es, y
 * debajo lo suyo.
 */
@Composable
private fun TarjetaForma(@DrawableRes icono: Int, @StringRes titulo: Int, @StringRes subtitulo: Int, contenido: @Composable ColumnScope.() -> Unit) {
    Tarjeta(separacion = Espacio.l) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(icono, MaterialTheme.colorScheme.primary, tamano = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(titulo),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(subtitulo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
                // Sin emparejar, lo primero es emparejar: este botón no compite con el de arriba.
                if (emparejado) {
                    Button(onClick = alAnadir, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sinc_internet_anadir))
                    }
                } else {
                    OutlinedButton(onClick = alAnadir, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sinc_internet_anadir))
                    }
                }
                ComoSeActiva()
            }
            else -> {
                Column(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                    verticalArrangement = Arrangement.spacedBy(Espacio.m),
                ) {
                    EstadoInternet(estado, emparejado, ahora)
                    if (emparejado && estado.fallo == null && !estado.enCurso) LineaDelOtro(estado, otro)
                }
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
                val alto = Modifier.heightIn(min = 48.dp)
                // Una sola acción con borde (la de cada día); cambiar y quitar, de texto y abajo, con quitar en rojo.
                if (emparejado) {
                    OutlinedButton(onClick = { comprobarBuzon(app) }, enabled = !estado.enCurso, modifier = alto.fillMaxWidth()) {
                        Icon(painterResource(R.drawable.ic_refrescar), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.sinc_internet_comprobar), Modifier.padding(start = Espacio.s))
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = if (emparejado) 0.dp else Espacio.xs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    // Los textos de los botones, a ras del texto de la tarjeta (el botón de texto trae 12 dp de relleno).
                    TextButton(onClick = alAnadir, modifier = alto.offset(x = -Espacio.m)) { Text(stringResource(R.string.sinc_internet_cambiar)) }
                    TextButton(
                        onClick = alQuitar,
                        modifier = alto.offset(x = Espacio.m),
                        colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                    ) { Text(stringResource(R.string.sinc_internet_quitar)) }
                }
            }
        }
    }
}

/** Cómo va el buzón: al día, comprobando, sin usar o con un fallo y por qué, con la hora de la última pasada. */
@Composable
private fun EstadoInternet(estado: EstadoPasadaBuzon, emparejado: Boolean, ahora: Long) {
    when {
        !emparejado -> FilaEstado(
            R.drawable.ic_info,
            MaterialTheme.colorScheme.onSurfaceVariant,
            stringResource(R.string.sinc_internet_sin_emparejar),
            stringResource(R.string.sinc_internet_sin_emparejar_detalle),
        )
        estado.enCurso -> FilaEstado(null, MaterialTheme.colorScheme.primary, stringResource(R.string.sinc_internet_comprobando), null)
        estado.fallo != null -> FilaEstado(
            R.drawable.ic_error_circulo,
            Conjunta.colores.negativo,
            stringResource(R.string.sinc_internet_con_fallo),
            stringResource(textoFalloBuzon(estado.fallo)) +
                (estado.ultimoIntento.takeIf { it > 0 }?.let { " " + stringResource(R.string.sinc_internet_intento, cuandoDicho(it, ahora)) } ?: ""),
            colorTitulo = Conjunta.colores.negativo,
        )
        estado.ultimaBien > 0 -> FilaEstado(
            R.drawable.ic_check_circulo,
            Conjunta.colores.positivo,
            stringResource(R.string.sinc_internet_al_dia),
            stringResource(R.string.sinc_internet_ultima, cuandoDicho(estado.ultimaBien, ahora)),
        )
        else -> FilaEstado(
            R.drawable.ic_sincronizar,
            MaterialTheme.colorScheme.onSurfaceVariant,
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
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_pareja),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            texto,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(top = Espacio.s),
        )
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
    val giro by animateFloatAsState(if (abierto) 90f else 0f, tween(Movimiento.MEDIO, easing = Movimiento.Estandar), label = "giro")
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
        AnimatedVisibility(
            abierto,
            enter = expandVertically(tween(Movimiento.MEDIO, easing = Movimiento.Llegada)) + fadeIn(tween(Movimiento.MEDIO)),
            exit = shrinkVertically(tween(Movimiento.MEDIO, easing = Movimiento.Salida)) + fadeOut(tween(Movimiento.CORTO)),
        ) {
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

/** Un paso numerado: el número en su pastilla y el texto al lado. */
@Composable
private fun Paso(numero: Int, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Box(
            Modifier
                .alineadoConPrimeraLinea(MaterialTheme.typography.bodyMedium, 24.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(numero.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

/**
 * Los tres pasos de emparejar, numerados en una baldosa (juntad los móviles, tocad Emparejar, comprobad el código), y
 * debajo por qué hace falta. Se ve antes de empezar.
 */
@Composable
private fun PasosEmparejar() {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.l),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        listOf(R.string.sinc_emparejar_paso_1, R.string.sinc_emparejar_paso_2, R.string.sinc_emparejar_paso_3)
            .forEachIndexed { i, paso -> Paso(i + 1, stringResource(paso)) }
    }
    Text(
        stringResource(R.string.sinc_emparejar_nota),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** En qué etapa del emparejamiento va [estado]: 0 buscar, 1 el código, 3 hecho; null si no hay etapa (inactivo o fallo). */
internal fun etapa(estado: EstadoNearby): Int? = when (estado) {
    is EstadoNearby.Buscando, EstadoNearby.Conectando -> 0
    is EstadoNearby.Codigo, EstadoNearby.EsperandoAlOtro, EstadoNearby.Sincronizando -> 1
    is EstadoNearby.Hecho -> ETAPAS.size
    else -> null
}

private val ETAPAS = listOf(R.string.sinc_etapa_buscar, R.string.sinc_etapa_codigo, R.string.sinc_etapa_listo)

/**
 * Las tres etapas del emparejamiento (buscar, código, listo) en una línea: las hechas con su marca, la de ahora en el
 * verde de la marca y las que faltan en hueco, unidas por una línea que se va llenando. Se lee «Paso 2 de 3: Código».
 */
@Composable
private fun EtapasEmparejar(actual: Int) {
    val marca = MaterialTheme.colorScheme.primary
    val trazo = Conjunta.colores.trazo
    val descripcion = stringResource(
        R.string.sinc_etapas_descripcion,
        (actual + 1).coerceAtMost(ETAPAS.size),
        stringResource(ETAPAS[actual.coerceAtMost(ETAPAS.lastIndex)]),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = descripcion }
            .drawBehind {
                // La línea va de centro a centro de los círculos de los extremos; hasta el de ahora, en el verde.
                val y = CIRCULO_ETAPA.toPx() / 2
                val paso = size.width / ETAPAS.size
                val desde = paso / 2
                val hasta = size.width - paso / 2
                val grosor = 2.dp.toPx()
                drawLine(trazo, Offset(desde, y), Offset(hasta, y), grosor)
                val lleno = desde + paso * actual.coerceAtMost(ETAPAS.lastIndex)
                if (lleno > desde) drawLine(marca, Offset(desde, y), Offset(lleno, y), grosor)
            },
    ) {
        ETAPAS.forEachIndexed { i, texto ->
            val hecha = i < actual
            val ahora = i == actual
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Box(
                    Modifier
                        .size(CIRCULO_ETAPA)
                        .clip(CircleShape)
                        .background(if (hecha || ahora) marca else colorTarjeta())
                        .border(2.dp, if (hecha || ahora) marca else trazo, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (hecha) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                    } else {
                        Text(
                            (i + 1).toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ahora) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    stringResource(texto),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (ahora) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private val CIRCULO_ETAPA = 24.dp

/**
 * Lo primero de Ajustes > Sincronizar con los móviles emparejados, sobre el lienzo: los aros cruzados y cómo vais con
 * [otro]: al día (con la marca de hecho y por dónde fue la última vez), sin sincronizar desde hace más de un día (en
 * ámbar, con qué hacer), sin haberos pasado nada aún o sincronizando ahora ([breve]; mientras se lee, nada).
 */
@Composable
private fun CabeceraEmparejados(otro: String, breve: SincronizacionBreve?, ahora: Long) {
    val (titulo, detalle, color) = when (breve) {
        null, SincronizacionBreve.Nada -> return
        SincronizacionBreve.Sincronizando -> Triple(stringResource(R.string.sinc_cabecera_sincronizando, otro), null, null)
        SincronizacionBreve.Nunca -> Triple(stringResource(R.string.sinc_cabecera_nunca, otro), stringResource(R.string.sinc_cabecera_nunca_detalle), null)
        is SincronizacionBreve.Atrasada -> Triple(
            stringResource(R.string.sinc_cabecera_atrasada, otro),
            stringResource(R.string.sinc_cabecera_atrasada_detalle, cuandoDicho(breve.desde, ahora)),
            Conjunta.colores.atencion,
        )
        is SincronizacionBreve.AlDia -> Triple(
            stringResource(R.string.sinc_cabecera_al_dia, otro),
            stringResource(
                when (breve.via) {
                    Via.BUZON -> R.string.sinc_breve_internet
                    Via.NEARBY -> R.string.sinc_breve_juntos
                    Via.WIFI -> R.string.sinc_breve_casa
                },
                cuandoDicho(breve.cuando, ahora),
            ) + ".",
            Conjunta.colores.positivo,
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = Espacio.s).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        ArosEmparejados(tamano = 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                // El estado lo dicen la palabra y el icono, no solo el color.
                if (color != null) {
                    Icon(
                        painterResource(if (breve is SincronizacionBreve.AlDia) R.drawable.ic_check_circulo else R.drawable.ic_info),
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.headlineSmall, 20.dp).size(20.dp),
                    )
                }
                Text(
                    titulo,
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (breve is SincronizacionBreve.Atrasada) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
            }
            if (detalle != null) {
                Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * El emparejamiento. Sin emparejar (o mientras se empareja), los dos aros, uno por móvil, que se van juntando con cada
 * paso de Nearby ([cercania]) hasta cruzarse, lo que hay que hacer y el botón ancho de emparejar. Emparejado, en
 * pequeño: los aros ya cruzados, con quién, volver a emparejar y desemparejar. [progreso] pinta lo que pasa mientras se
 * empareja; [estado] es el de Nearby si lo que está en marcha es emparejar, y [volviendo], si el móvil ya estaba
 * emparejado antes (entonces se dice «Volver a emparejar»). Al terminar, el título son los dos nombres: ya son uno.
 */
@Composable
internal fun TarjetaEmparejamiento(
    emparejado: Boolean,
    este: String,
    otro: String,
    estado: EstadoNearby,
    volviendo: Boolean,
    ocupado: Boolean,
    desemparejando: Boolean,
    noSePudoDesemparejar: Boolean,
    sinPermiso: Boolean,
    alEmparejar: () -> Unit,
    alDesemparejar: () -> Unit,
    progreso: @Composable () -> Unit,
) {
    val emparejando = estado != EstadoNearby.Inactivo
    Tarjeta(separacion = Espacio.l) {
        if (emparejado && !emparejando) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                ArosEmparejados(tamano = 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(R.string.sinc_emparejamiento),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.xs), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_check_circulo),
                            contentDescription = null,
                            tint = Conjunta.colores.positivo,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            stringResource(R.string.sinc_emparejado_con, otro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Conjunta.colores.positivo,
                        )
                    }
                }
            }
            Texto(stringResource(R.string.sinc_emparejamiento_texto))
        } else {
            // Este móvil a la izquierda y el del otro a la derecha; con cada paso, más cerca.
            // Debajo de cada aro va un nombre: «tu pareja», si aún no se sabe, también con mayúscula.
            ArosEmparejar(cercania(estado, emparejado = false), este, otro.replaceFirstChar { it.uppercase() }, Modifier.padding(top = Espacio.xs))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    when {
                        estado is EstadoNearby.Hecho -> stringResource(R.string.sinc_los_dos, este, otro)
                        emparejando && estado !is EstadoNearby.Fallo -> stringResource(R.string.sinc_emparejando)
                        volviendo -> stringResource(R.string.sinc_volver_a_emparejar)
                        else -> stringResource(R.string.sinc_emparejar_titulo)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().semantics { heading() },
                )
            }
            // Antes de empezar, los tres pasos; mientras se empareja, en cuál va.
            if (!emparejando) PasosEmparejar() else etapa(estado)?.let { EtapasEmparejar(it) }
        }
        progreso()
        if (!ocupado) {
            if (emparejado) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(onClick = alEmparejar, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sinc_volver_a_emparejar))
                    }
                    TextButton(
                        onClick = alDesemparejar,
                        enabled = !desemparejando,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                    ) { Text(stringResource(if (desemparejando) R.string.sinc_desemparejando else R.string.sinc_desemparejar)) }
                }
            } else {
                Button(onClick = alEmparejar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.sinc_emparejar))
                }
            }
        }
        if (sinPermiso && !ocupado) AvisoSinPermiso()
        if (noSePudoDesemparejar) AvisoError(stringResource(R.string.sinc_desemparejar_no_se_pudo))
    }
}

/**
 * Una línea de estado: su icono en su baldosa del color que toca (o un indicador de progreso si [icono] es null), y al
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
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        if (icono == null) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = color, strokeWidth = 2.5.dp, trackColor = color.copy(alpha = 0.16f))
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

/** Cuándo fue la última vez por esta forma, o [nunca] si aún no ha habido ninguna, con el icono de sincronizar delante. */
@Composable
private fun UltimaVez(cuando: Long, ahora: Long, @StringRes nunca: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(if (cuando > 0) R.drawable.ic_check_circulo else R.drawable.ic_sincronizar),
            contentDescription = null,
            tint = if (cuando > 0) Conjunta.colores.positivo else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Text(
            if (cuando > 0) stringResource(R.string.sinc_ultima_vez, cuandoDicho(cuando, ahora)) else stringResource(nunca),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Texto(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AvisoError(texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = Conjunta.colores.negativo,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = Conjunta.colores.negativo)
    }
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
