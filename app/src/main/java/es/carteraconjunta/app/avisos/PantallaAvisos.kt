package es.carteraconjunta.app.avisos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.FilaInterruptor
import es.carteraconjunta.app.ui.componentes.TAMANO_ICONO_FILA
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.core.avisos.TipoInteligente

/**
 * Ajustes > Avisos: si la app puede avisar (y el aviso de prueba), los avisos inteligentes con su interruptor y una
 * línea de qué hace cada uno, de qué cuentas avisa este móvil, y si los avisos enseñan su detalle con el móvil
 * bloqueado. Todo es de este móvil: cada uno elige lo suyo. El título y la frase que dice de qué se avisa los pone la
 * pantalla interior de Ajustes.
 */
@Composable
internal fun PantallaAvisos(app: AppConjunta) {
    val context = LocalContext.current
    val notificador = remember { Notificador(app) }
    // Se vuelve a mirar al volver a la app: el usuario pudo cambiar los avisos en los ajustes del móvil.
    var version by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        version++
        onPauseOrDispose { }
    }
    val activados = remember(version) { notificador.puedeAvisar() }
    val sinOptimizar = remember(version) { sinOptimizacionBateria(context) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var conDetalle by remember { mutableStateOf(app.preferencias.avisosConDetalle) }

    val textoDenegado = stringResource(R.string.avisos_denegado)
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        version++
        if (!concedido) mensaje = textoDenegado
    }

    Tarjeta(separacion = Espacio.l) {
        // La campana dice cómo están: en verde si la app puede avisar; si no, en ámbar, porque es lo que falta.
        Row(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(
                if (activados) R.drawable.ic_check_circulo else R.drawable.ic_avisos,
                if (activados) Conjunta.colores.positivo else Conjunta.colores.atencion,
                tamano = 48.dp,
            )
            val estado = if (activados) R.string.avisos_activados else R.string.avisos_desactivados
            Text(stringResource(estado), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        mensaje?.let { Linea(R.drawable.ic_error_circulo, Conjunta.colores.negativo, it) }
        val alto = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        if (!activados) {
            Button(onClick = {
                mensaje = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificador.permisoConcedido()) {
                    pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    // Permiso concedido (o Android 12) pero avisos apagados en los ajustes del móvil.
                    abrirAjustesAvisos(context)
                }
            }, modifier = alto) { Text(stringResource(R.string.avisos_activar)) }
        } else {
            OutlinedButton(onClick = {
                mensaje = if (notificador.prueba()) null else textoDenegado
            }, modifier = alto) {
                Icon(painterResource(R.drawable.ic_avisos), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.avisos_probar), Modifier.padding(start = Espacio.s))
            }
        }
        if (mensaje != null) {
            TextButton(onClick = { abrirAjustesAvisos(context) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.avisos_abrir_ajustes))
            }
        }
        if (!sinOptimizar) {
            // Lo de la batería es un consejo, no un fallo: en una baldosa aparte, con su botón.
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(start = Espacio.m, end = Espacio.m, top = Espacio.m),
            ) {
                Linea(R.drawable.ic_info, Conjunta.colores.atencion, stringResource(R.string.avisos_bateria))
                TextButton(
                    onClick = { abrirAjustesBateria(context) },
                    modifier = Modifier.heightIn(min = 48.dp).padding(start = 12.dp),
                ) { Text(stringResource(R.string.avisos_bateria_abrir)) }
            }
        }
    }

    SeccionInteligentes(app)

    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(stringResource(R.string.avisos_bloqueo), icono = R.drawable.ic_candado)
        FilaInterruptor(
            titulo = stringResource(R.string.avisos_detalle_bloqueado),
            ayuda = stringResource(R.string.avisos_detalle_bloqueado_ayuda),
            encendido = conDetalle,
            alCambiar = { encendido ->
            conDetalle = encendido
            app.preferencias.avisosConDetalle = encendido
            // El canal del modo elegido se crea ya; al apagar, se va el otro con los avisos que tuviera a la vista.
            notificador.crearCanal()
            version++
        },
        )
    }
}

/** Un aviso inteligente en la pantalla: su icono, su nombre y la línea de qué hace. */
private class FilaInteligente(val tipo: TipoInteligente, @DrawableRes val icono: Int, @StringRes val nombre: Int, @StringRes val ayuda: Int)

private val FILAS = listOf(
    FilaInteligente(TipoInteligente.FUERA_DE_LO_NORMAL, R.drawable.ic_grafico, R.string.avisos_int_ajuste_fuera, R.string.avisos_int_ajuste_fuera_ayuda),
    FilaInteligente(TipoInteligente.CARGO_REPETIDO, R.drawable.ic_refrescar, R.string.avisos_int_ajuste_repetido, R.string.avisos_int_ajuste_repetido_ayuda),
    FilaInteligente(TipoInteligente.RECIBO_MAS_CARO, R.drawable.ic_flecha_subida, R.string.avisos_int_ajuste_recibo, R.string.avisos_int_ajuste_recibo_ayuda),
    FilaInteligente(TipoInteligente.SALDO_EN_NEGATIVO, R.drawable.ic_cuentas, R.string.avisos_int_ajuste_saldo, R.string.avisos_int_ajuste_saldo_ayuda),
    FilaInteligente(TipoInteligente.PRESUPUESTO, R.drawable.ic_calendario, R.string.avisos_int_ajuste_presupuesto, R.string.avisos_int_ajuste_presupuesto_ayuda),
    FilaInteligente(TipoInteligente.NOMINA, R.drawable.ic_cat_nomina, R.string.avisos_int_ajuste_nomina, R.string.avisos_int_ajuste_nomina_ayuda),
)

/** Los avisos inteligentes: un interruptor por aviso, de qué cuentas avisa este móvil y cuántos salen al día. */
@Composable
private fun SeccionInteligentes(app: AppConjunta) {
    val ajustes = remember { AjustesInteligentes(app) }
    val encendidos = remember {
        mutableStateMapOf<TipoInteligente, Boolean>().apply { TipoInteligente.entries.forEach { put(it, ajustes.activo(it)) } }
    }
    var todas by remember { mutableStateOf(ajustes.todasLasCuentas) }
    val preferencias = app.preferencias

    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        Column(
            Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.relleno, bottom = Espacio.xs),
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
        ) {
            CabeceraSeccion(stringResource(R.string.avisos_int_seccion), icono = R.drawable.ic_avisos)
            Text(
                stringResource(R.string.avisos_int_seccion_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FILAS.forEachIndexed { i, fila ->
            if (i > 0) Separador(sangria = true)
            FilaInterruptor(
                titulo = stringResource(fila.nombre),
                encendido = encendidos[fila.tipo] == true,
                alCambiar = {
                    encendidos[fila.tipo] = it
                    ajustes.activar(fila.tipo, it)
                },
                modifier = Modifier.padding(horizontal = Espacio.relleno, vertical = Espacio.m),
                ayuda = stringResource(fila.ayuda),
                icono = fila.icono,
            )
        }
        Separador(sangria = false)
        Column(Modifier.padding(Espacio.relleno), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Text(
                stringResource(R.string.avisos_int_cuentas),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                ChipOpcion(stringResource(R.string.avisos_int_cuentas_mias), !todas, {
                    todas = false
                    ajustes.todasLasCuentas = false
                })
                ChipOpcion(stringResource(R.string.avisos_int_cuentas_todas), todas, {
                    todas = true
                    ajustes.todasLasCuentas = true
                })
            }
            val yo = preferencias.yo
            Text(
                if (todas) {
                    stringResource(R.string.avisos_int_cuentas_ayuda_todas, yo?.otra?.let(preferencias::nombre).orEmpty())
                } else {
                    stringResource(R.string.avisos_int_cuentas_ayuda_mias, yo?.let(preferencias::nombre).orEmpty())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.avisos_int_tope),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** La línea entre filas; con [sangria] empieza donde el texto, porque debajo del icono no hay nada que separar. */
@Composable
private fun Separador(sangria: Boolean) {
    es.carteraconjunta.app.ui.componentes.Separador(
        Modifier.padding(start = if (sangria) Espacio.relleno + TAMANO_ICONO_FILA + Espacio.m else 0.dp, end = if (sangria) Espacio.relleno else 0.dp),
    )
}

/** Una línea con su icono pequeño delante, en el color de lo que dice. */
@Composable
private fun Linea(@DrawableRes icono: Int, color: Color, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    }
}

private fun sinOptimizacionBateria(context: Context): Boolean {
    val energia = context.getSystemService(PowerManager::class.java) ?: return true
    return energia.isIgnoringBatteryOptimizations(context.packageName)
}

private fun abrirAjustesAvisos(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

/** Lista de apps sin optimización de batería: el usuario elige; la app no pide el permiso de saltársela. */
private fun abrirAjustesBateria(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}
