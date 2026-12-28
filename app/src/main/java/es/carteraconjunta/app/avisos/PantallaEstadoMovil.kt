package es.carteraconjunta.app.avisos

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.notificaciones.EscuchaNotificaciones
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.Entrar
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.lineaDeLibro
import es.carteraconjunta.core.avisos.NivelUso
import es.carteraconjunta.core.avisos.ReglasEstado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * El estado de este móvil, leído de nuevo cada vez que se vuelve a la app (el permiso y la batería se cambian fuera) o
 * cambia [clave], y cuando el servicio de las notificaciones se engancha o se suelta. null mientras se lee.
 */
@Composable
fun recordarEstadoMovil(app: AppConjunta, clave: Any? = null): EstadoMovil? {
    var vueltas by remember { mutableIntStateOf(0) }
    AlVolverALaPantalla { vueltas++ }
    val enMarcha by EscuchaNotificaciones.enMarcha.collectAsStateWithLifecycle()
    val estado by produceState<EstadoMovil?>(null, vueltas, enMarcha, clave) {
        value = withContext(Dispatchers.IO) { runCatching { leerEstadoMovil(app) }.getOrNull() }
    }
    // Recién arrancada la app, el servicio aún no ha tenido tiempo de engancharse: se vuelve a mirar al acabar el margen.
    val arrancando = estado?.takeIf { it.lectorArrancando }
    LaunchedEffect(arrancando) {
        if (arrancando != null) {
            delay(EstadoMovil.MARGEN_LECTOR_MS - arrancando.enMarchaDesdeMs + 500)
            vueltas++
        }
    }
    return estado
}

/**
 * La línea de la fila «Estado de este móvil» del menú de Ajustes y si pide atención: «Todo en orden» o lo más grave
 * que haya. Lo de las notificaciones de Trade Republic no: lo dice su propia fila ([estadoLectorEnAjustes]).
 */
@Composable
fun resumenEstadoMovil(estado: EstadoMovil?): Pair<String, Boolean> {
    if (estado == null) return " " to false
    val problema = estado.problemas.firstOrNull { !it.deOtraFila } ?: return stringResource(R.string.estado_todo_bien) to false
    val texto = when (problema) {
        Problema.VERSION -> estado.otro?.let { stringResource(R.string.estado_resumen_version, it) } ?: stringResource(R.string.estado_resumen_version_sin_nombre)
        Problema.VPN -> stringResource(R.string.estado_resumen_vpn)
        Problema.RESTRINGIDA, Problema.BATERIA -> stringResource(R.string.estado_resumen_bateria)
        Problema.LECTURA_PARADA, Problema.LECTURA_TARDE -> stringResource(R.string.estado_resumen_lectura)
        Problema.TURNO_TARDE -> stringResource(R.string.estado_resumen_turno)
        Problema.LECTOR_PARADO, Problema.LECTOR_CALLADO -> stringResource(R.string.estado_resumen_lector)
    }
    return texto to true
}

/** La línea de la fila de las notificaciones de Trade Republic si no llegan; null si no pasa nada (dice lo suyo). */
@Composable
fun estadoLectorEnAjustes(estado: EstadoMovil?): String? = when {
    estado == null -> null
    Problema.LECTOR_PARADO in estado.problemas -> stringResource(R.string.estado_lector_parado_breve)
    Problema.LECTOR_CALLADO in estado.problemas -> stringResource(R.string.estado_lector_callado_breve)
    else -> null
}

/**
 * Ajustes → *Estado de este móvil*: lo que Android deja hacer a la app en segundo plano y cómo van de verdad sus tareas,
 * una fila por cosa con lo que se sabe y, si algo falla, el botón que lo arregla. El título y la frase de qué es los
 * pone la pantalla interior de Ajustes.
 */
@Composable
internal fun PantallaEstadoMovil(app: AppConjunta) {
    val context = LocalContext.current
    var pedidas by remember { mutableIntStateOf(0) }
    val estado = recordarEstadoMovil(app, pedidas) ?: return
    val arreglarBateria = stringResource(R.string.estado_bateria_arreglar) to { Notificaciones.abrirInformacionDeLaApp(context); Unit }
    val filas = ArrayList<@Composable () -> Unit>()

    filas += { FilaBateria(estado, arreglarBateria) }
    if (estado.conCuentas) filas += { FilaLectura(estado) }
    if (estado.emparejado) filas += { FilaWifi(estado) }
    if (estado.conTradeRepublic || estado.permisoLector) filas += { FilaLector(estado) { pedidas++ } }
    filas += { FilaVersion(estado) }

    val porMirar = estado.problemas.size
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Frase(if (porMirar == 0) stringResource(R.string.ajustes_todo_bien) else pluralStringResource(R.plurals.ajustes_por_mirar, porMirar, porMirar))
        Text(stringResource(R.string.estado_descripcion), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Seccion(stringResource(R.string.estado_seccion)) { filas.forEach { it() } }
    // Para que nadie se asuste con «Restringida» o «Optimizada»: qué es cada cosa, plegado.
    AyudaPlegada(stringResource(R.string.estado_ayuda), etiqueta = stringResource(R.string.estado_ayuda_etiqueta))
}

private enum class Como { BIEN, ATENCION, NADA }

/**
 * Una fila: el nombre de la cosa y, debajo, lo que se sabe de ella, como las del menú de Ajustes; lo que pide atención, en
 * ciruela y en negrita. Si algo lo arregla, la fila se toca y dice a dónde lleva. Para quien no ve el color, el estado se dice.
 */
@Composable
private fun FilaEstado(
    como: Como,
    titulo: String,
    texto: String,
    accion: Pair<String, () -> Unit>? = null,
    detalle: String? = null,
) {
    val dicho = stringResource(
        when (como) {
            Como.BIEN -> R.string.estado_bien
            Como.ATENCION -> R.string.estado_atencion
            Como.NADA -> R.string.estado_info
        },
    )
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .lineaDeLibro(columna = false)
            .then(if (accion != null) Modifier.clickable(onClickLabel = accion.first, role = Role.Button, onClick = accion.second) else Modifier)
            .semantics(mergeDescendants = true) { stateDescription = dicho }
            .padding(horizontal = Espacio.margen, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(
                texto,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (como == Como.ATENCION) FontWeight.SemiBold else null,
                color = if (como == Como.ATENCION) Conjunta.colores.atencion else gris,
            )
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = gris)
            if (accion != null) Text(accion.first, Modifier.padding(top = Espacio.xs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
        if (accion != null) Entrar()
    }
}

@Composable
private fun FilaBateria(e: EstadoMovil, arreglar: Pair<String, () -> Unit>) {
    val titulo = stringResource(R.string.estado_bateria)
    when {
        e.fondoRestringido -> FilaEstado(Como.ATENCION, titulo, stringResource(R.string.estado_bateria_restringida), arreglar, stringResource(R.string.estado_bateria_como))
        e.sinOptimizar -> FilaEstado(Como.BIEN, titulo, stringResource(R.string.estado_bateria_libre))
        else -> {
            val nivel = e.nivel?.let { stringResource(R.string.estado_bateria_nivel, stringResource(textoNivel(it))) }
            val texto = stringResource(if (e.bateriaRetrasa) R.string.estado_bateria_optimizada_retrasa else R.string.estado_bateria_optimizada)
            FilaEstado(
                if (e.bateriaRetrasa) Como.ATENCION else Como.NADA,
                titulo,
                listOfNotNull(texto, nivel).joinToString(" "),
                arreglar,
                stringResource(R.string.estado_bateria_como),
            )
        }
    }
}

private fun textoNivel(n: NivelUso): Int = when (n) {
    NivelUso.ACTIVA, NivelUso.DIARIA -> R.string.estado_nivel_diaria
    NivelUso.FRECUENTE -> R.string.estado_nivel_frecuente
    NivelUso.OCASIONAL -> R.string.estado_nivel_ocasional
    NivelUso.RESTRINGIDA -> R.string.estado_nivel_restringida
}

@Composable
private fun FilaLectura(e: EstadoMovil) {
    val titulo = stringResource(R.string.estado_lectura)
    val lectura = e.lectura
    if (lectura == null) {
        FilaEstado(Como.NADA, titulo, stringResource(R.string.estado_lectura_nunca))
        return
    }
    val cuando = ReglasEstado.cuando(lectura, e.ahora, AppConjunta.MADRID)
    val tocaba = e.horaLectura?.let { "${it.hour}:${it.minute.toString().padStart(2, '0')}" }.orEmpty()
    // Sin botón: si es cosa de la batería, su fila (la primera) ya pide atención y lleva el suyo.
    when {
        e.lecturaParada -> FilaEstado(Como.ATENCION, titulo, stringResource(R.string.estado_lectura_parada, cuando))
        e.lecturaTarde -> FilaEstado(
            Como.ATENCION,
            titulo,
            stringResource(R.string.estado_lectura_tarde, cuando, ReglasEstado.retrasoDicho(e.retrasoLectura ?: java.time.Duration.ZERO), tocaba),
        )
        else -> FilaEstado(Como.BIEN, titulo, stringResource(R.string.estado_lectura_bien, cuando))
    }
}

@Composable
private fun FilaWifi(e: EstadoMovil) {
    val context = LocalContext.current
    val titulo = stringResource(R.string.estado_wifi)
    val casa = if (e.enCasa > 0) {
        stringResource(R.string.estado_wifi_casa, ReglasEstado.cuando(e.enCasa, e.ahora, AppConjunta.MADRID))
    } else {
        stringResource(R.string.estado_wifi_casa_nunca)
    }
    if (e.vpnEstorba) {
        FilaEstado(
            Como.ATENCION,
            titulo,
            stringResource(R.string.estado_wifi_vpn),
            stringResource(R.string.estado_wifi_vpn_abrir) to { abrir(context, Intent(Settings.ACTION_VPN_SETTINGS)) },
            casa,
        )
        return
    }
    val turno = e.turno
    when {
        turno == null -> FilaEstado(Como.NADA, titulo, stringResource(R.string.estado_wifi_turno_nunca), detalle = casa)
        turno.aTiempo -> FilaEstado(Como.BIEN, titulo, stringResource(R.string.estado_wifi_turno_bien, ReglasEstado.cuando(turno.cuando, e.ahora, AppConjunta.MADRID)), detalle = casa)
        else -> FilaEstado(
            Como.ATENCION,
            titulo,
            stringResource(R.string.estado_wifi_turno_tarde, ReglasEstado.cuando(turno.cuando, e.ahora, AppConjunta.MADRID)),
            detalle = casa,
        )
    }
}

@Composable
private fun FilaLector(e: EstadoMovil, alReenganchar: () -> Unit) {
    val context = LocalContext.current
    val titulo = stringResource(R.string.notificaciones_titulo)
    val abrirPermiso = stringResource(R.string.estado_lector_abrir) to { Notificaciones.abrirAjusteDelSistema(context); Unit }
    val callado = e.lectorCallado
    when {
        !e.permisoLector -> FilaEstado(Como.NADA, titulo, stringResource(R.string.estado_lector_sin_permiso), stringResource(R.string.estado_lector_dar) to abrirPermiso.second)
        e.lectorArrancando -> FilaEstado(Como.NADA, titulo, stringResource(R.string.estado_lector_arrancando))
        !e.lectorEnMarcha -> FilaEstado(
            Como.ATENCION,
            titulo,
            stringResource(R.string.estado_lector_parado),
            if (Notificaciones.sePuedeReenganchar()) {
                stringResource(R.string.estado_lector_reenganchar) to {
                    Notificaciones.reenganchar(context)
                    alReenganchar()
                }
            } else {
                abrirPermiso
            },
            stringResource(if (Notificaciones.sePuedeReenganchar()) R.string.estado_lector_si_no_vuelve else R.string.estado_lector_como),
        )
        callado != null -> FilaEstado(Como.ATENCION, titulo, textoCallado(callado.dias, callado.sinConcepto), abrirPermiso, stringResource(R.string.estado_lector_como))
        else -> {
            val ultima = e.ultimaNotificacion
            FilaEstado(
                Como.BIEN,
                titulo,
                if (ultima == null) {
                    stringResource(R.string.estado_lector_bien_ninguna)
                } else {
                    stringResource(R.string.estado_lector_bien, ReglasEstado.cuando(ultima, e.ahora, AppConjunta.MADRID))
                },
            )
        }
    }
}

@Composable
private fun textoCallado(dias: Int, sinConcepto: Int): String = stringResource(
    R.string.estado_lector_callado,
    pluralStringResource(R.plurals.avisos_dias, dias, dias),
    pluralStringResource(R.plurals.avisos_movimientos_sin_concepto, sinConcepto, sinConcepto),
)

@Composable
private fun FilaVersion(e: EstadoMovil) {
    val titulo = stringResource(R.string.estado_version)
    val otro = e.otro ?: stringResource(R.string.avisos_el_otro)
    val suVersion = e.versionOtro
    when {
        e.versionDistinta && suVersion != null ->
            FilaEstado(Como.ATENCION, titulo, stringResource(R.string.estado_version_distinta, e.versionEste, otro, suVersion))
        e.versionDistinta -> FilaEstado(Como.ATENCION, titulo, stringResource(R.string.estado_version_distinta_sin_saber, e.versionEste, otro))
        suVersion != null -> FilaEstado(Como.BIEN, titulo, stringResource(R.string.estado_version_igual, e.versionEste, otro))
        else -> FilaEstado(Como.NADA, titulo, stringResource(R.string.estado_version_este, e.versionEste))
    }
}

/**
 * En la pantalla de las notificaciones de Trade Republic, si no llegan: qué pasa y el paso que lo arregla, en ciruela. Si
 * no pasa nada, nada.
 */
@Composable
fun AvisoLectorParado(app: AppConjunta) {
    val context = LocalContext.current
    var pedidas by remember { mutableIntStateOf(0) }
    val estado = recordarEstadoMovil(app, pedidas) ?: return
    val callado = estado.lectorCallado
    when {
        Problema.LECTOR_PARADO in estado.problemas -> BandaAviso(
            stringResource(R.string.estado_lector_parado) + " " +
                stringResource(if (Notificaciones.sePuedeReenganchar()) R.string.estado_lector_si_no_vuelve else R.string.estado_lector_como),
            accion = if (Notificaciones.sePuedeReenganchar()) {
                stringResource(R.string.estado_lector_reenganchar) to {
                    Notificaciones.reenganchar(context)
                    pedidas++
                }
            } else {
                stringResource(R.string.estado_lector_abrir) to { Notificaciones.abrirAjusteDelSistema(context); Unit }
            },
        )
        Problema.LECTOR_CALLADO in estado.problemas && callado != null -> BandaAviso(
            textoCallado(callado.dias, callado.sinConcepto) + " " + stringResource(R.string.estado_lector_como),
            accion = stringResource(R.string.estado_lector_abrir) to { Notificaciones.abrirAjusteDelSistema(context); Unit },
        )
    }
}

private fun abrir(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
