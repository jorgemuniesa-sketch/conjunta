package es.carteraconjunta.app.sincronizacion

import android.Manifest
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.alineadoConPrimeraLinea
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.TiempoDicho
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

/** Lo que falta para poder buscar el otro móvil por [via]. Si está vacío, se empieza. */
private fun permisosQueFaltan(context: Context, via: Via): List<String> {
    // Por la wifi no hacen falta ni el Bluetooth ni la ubicación: solo, desde Android 17, la red local.
    if (via == Via.WIFI) return permisosOpcionales(Build.VERSION.SDK_INT).filter { falta(context, it) }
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
private fun permisosAPedir(context: Context, via: Via): List<String> =
    (permisosQueFaltan(context, via) + permisosOpcionales(Build.VERSION.SDK_INT).filter { falta(context, it) }).distinct()

/** Lo que se ha tocado: qué hacer y por dónde. */
private data class Peticion(val modo: Modo, val via: Via)

/** `hace 5 minutos`, `ayer a las 20:10`, `el 3 de octubre` ([TiempoDicho]). */
internal fun cuandoDicho(ms: Long, ahora: Long): String = TiempoDicho.hace(Instant.ofEpochMilli(ms), Instant.ofEpochMilli(ahora))

/**
 * Ajustes > Sincronizar. Las dos formas de que los dos móviles se pasen los cambios, cada una en su tarjeta con su
 * estado y su acción: estando juntos (Bluetooth, «Sincronizar ahora») y en casa (la misma wifi, automática). Ninguna
 * pasa por internet. El emparejamiento va aparte, abajo; mientras el móvil no está emparejado va arriba del todo, con
 * los dos aros que se juntan, porque sin él no funciona ninguna. El título lo pone la pantalla interior de Ajustes.
 *
 * Con [soloEmparejar], solo lo de emparejar: es lo que se ve al estrenar un móvil trayéndoselo todo del otro.
 */
@Composable
internal fun PantallaSincronizacion(app: AppConjunta, soloEmparejar: Boolean = false) {
    val context = LocalContext.current
    val nearby = app.nearby
    val estadoNearby by nearby.estado.collectAsStateWithLifecycle()
    val ultima by app.sincronizador.ultima.collectAsStateWithLifecycle()
    val emparejamientos by app.sincronizador.emparejamientos.collectAsStateWithLifecycle()
    // Se vuelve a leer al cambiar el estado: tras emparejar o desemparejar, la pantalla lo refleja sin salir de Ajustes.
    val emparejado = remember(estadoNearby, emparejamientos) { app.emparejado() }
    val porVia = remember(ultima, emparejamientos) { EstadoSincronizacion(app).let { e -> Via.entries.associateWith(e::bienPor) } }
    val ahora by horaDeAhora()
    val otro = nombreDelOtro(app)
    val este = app.preferencias.yo?.let(app.preferencias::nombre) ?: stringResource(R.string.sinc_este_movil)

    var explicandoPara by remember { mutableStateOf<Peticion?>(null) }
    var pidiendoPara by remember { mutableStateOf<Peticion?>(null) }
    // Por dónde se quiso buscar sin tener los permisos; null si no faltan.
    var sinPermiso by remember { mutableStateOf<Via?>(null) }
    var confirmandoDesemparejar by remember { mutableStateOf(false) }
    var desemparejando by remember { mutableStateOf(false) }
    var noSePudoDesemparejar by remember { mutableStateOf(false) }
    // Si el móvil ya estaba emparejado al tocar Emparejar: un emparejamiento nuevo no cambia de sitio al salir bien.
    var emparejadoAlEmpezar by remember { mutableStateOf<Boolean?>(null) }
    val ambitoPantalla = rememberCoroutineScope()

    val pedirPermisos = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { resultado ->
        val (modo, via) = pidiendoPara ?: return@rememberLauncherForActivityResult
        pidiendoPara = null
        // Lo que decide es lo que hace falta para el Bluetooth, no que se concediera todo lo pedido (lo opcional puede
        // no darse).
        if (permisosQueFaltan(context, via).isEmpty()) nearby.empezar(modo, via) else sinPermiso = via
    }

    fun pulsar(modo: Modo, via: Via = Via.NEARBY) {
        sinPermiso = null
        if (modo == Modo.EMPAREJAR) emparejadoAlEmpezar = emparejado
        if (permisosQueFaltan(context, via).isEmpty()) nearby.empezar(modo, via) else explicandoPara = Peticion(modo, via)
    }

    // El progreso de Nearby sale junto al botón que lo empezó. Un primer emparejamiento se queda arriba hasta «Vale».
    val enCursoPara = nearby.modo.takeIf { estadoNearby != EstadoNearby.Inactivo }
    val emparejarArriba = !emparejado || enCursoPara == Modo.EMPAREJAR && emparejadoAlEmpezar == false
    val progreso: @Composable (Modo) -> Unit = { modo ->
        if (enCursoPara == modo) {
            ProgresoNearby(
                estadoNearby, modo, nearby::responder, nearby::cancelar, nearby::aceptarAviso,
                alReintentar = {
                    val via = (estadoNearby as? EstadoNearby.Fallo)?.via ?: Via.NEARBY
                    nearby.aceptarAviso()
                    pulsar(modo, via)
                },
                alEmparejar = { via ->
                    nearby.aceptarAviso()
                    pulsar(Modo.EMPAREJAR, via)
                },
            )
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
            sinPermiso = sinPermiso.takeIf { pidiendoPara == null },
            alEmparejar = { via -> pulsar(Modo.EMPAREJAR, via) },
            alDesemparejar = {
                noSePudoDesemparejar = false
                confirmandoDesemparejar = true
            },
            progreso = { progreso(Modo.EMPAREJAR) },
        )
    }

    if (soloEmparejar) {
        tarjetaEmparejar()
    } else if (emparejarArriba) {
        Text(stringResource(R.string.sinc_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        tarjetaEmparejar()
    } else {
        // Emparejados: lo primero, cómo vais; las dos formas, debajo.
        CabeceraEmparejados(otro, recordarSincronizacionBreve(app), ahora)
    }

    if (!soloEmparejar) TarjetaForma(R.drawable.ic_sinc_bluetooth, R.string.sinc_juntos_titulo, R.string.sinc_juntos_subtitulo) {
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
        sinPermiso?.let { via -> if (enCursoPara == null && !emparejarArriba) AvisoSinPermiso(via) }
    }

    if (!soloEmparejar) TarjetaForma(R.drawable.ic_sinc_wifi, R.string.sinc_casa_titulo, R.string.sinc_casa_subtitulo) {
        Texto(stringResource(R.string.sinc_casa_texto))
        UltimaVez(porVia.getValue(Via.WIFI), ahora, R.string.sinc_casa_nunca)
    }

    if (!emparejarArriba && !soloEmparejar) tarjetaEmparejar()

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

    explicandoPara?.let { peticion ->
        DialogoConfirmar(
            titulo = stringResource(R.string.sinc_permiso_titulo),
            texto = stringResource(if (peticion.via == Via.WIFI) R.string.sinc_permiso_texto_wifi else R.string.sinc_permiso_texto),
            confirmar = stringResource(R.string.sinc_permiso_continuar),
            alConfirmar = {
                explicandoPara = null
                pidiendoPara = peticion
                pedirPermisos.launch(permisosAPedir(context, peticion.via).toTypedArray())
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
 * ámbar, con qué hacer) o sin haberos pasado nada aún ([breve]; mientras se lee, nada).
 */
@Composable
private fun CabeceraEmparejados(otro: String, breve: SincronizacionBreve?, ahora: Long) {
    val (titulo, detalle, color) = when (breve) {
        null, SincronizacionBreve.Nada -> return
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
        verticalAlignment = Alignment.Top,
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
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    sinPermiso: Via?,
    alEmparejar: (Via) -> Unit,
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
                    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        Icon(
                            painterResource(R.drawable.ic_check_circulo),
                            contentDescription = null,
                            tint = Conjunta.colores.positivo,
                            modifier = Modifier.alineadoConPrimeraLinea(MaterialTheme.typography.bodyMedium, 16.dp).size(16.dp),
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
                    BotonContorno(onClick = { alEmparejar(Via.NEARBY) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sinc_volver_a_emparejar))
                    }
                    TextButton(onClick = { alEmparejar(Via.WIFI) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.sinc_emparejar_wifi))
                    }
                    TextButton(
                        onClick = alDesemparejar,
                        enabled = !desemparejando,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                    ) { Text(stringResource(if (desemparejando) R.string.sinc_desemparejando else R.string.sinc_desemparejar)) }
                }
            } else {
                Button(onClick = { alEmparejar(Via.NEARBY) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.sinc_emparejar))
                }
                TextButton(onClick = { alEmparejar(Via.WIFI) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.sinc_emparejar_wifi))
                }
            }
        }
        if (sinPermiso != null && !ocupado) AvisoSinPermiso(sinPermiso)
        if (noSePudoDesemparejar) AvisoError(stringResource(R.string.sinc_desemparejar_no_se_pudo))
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
