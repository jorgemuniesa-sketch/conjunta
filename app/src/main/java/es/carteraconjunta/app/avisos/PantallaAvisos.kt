package es.carteraconjunta.app.avisos

import es.carteraconjunta.app.ui.componentes.AlVolverALaPantalla
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import es.carteraconjunta.app.ui.componentes.InterruptorDeLibro
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Frase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.notificaciones.Notificaciones
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.Gravedad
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
    AlVolverALaPantalla {
        version++
    }
    val activados = remember(version) { notificador.puedeAvisar() }
    val sinOptimizar = remember(version) { sinOptimizacionBateria(context) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var enviado by remember { mutableStateOf(false) }
    var conDetalle by remember { mutableStateOf(app.preferencias.avisosConDetalle) }

    val textoDenegado = stringResource(R.string.avisos_denegado)
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        version++
        if (!concedido) mensaje = textoDenegado
    }

    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Frase(stringResource(if (activados) R.string.avisos_activados else R.string.avisos_desactivados))
            Text(
                stringResource(if (activados) R.string.avisos_explicacion else R.string.avisos_desactivados_detalle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!activados) {
            Boton(onClick = {
                mensaje = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificador.permisoConcedido()) {
                    pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    // Permiso concedido (o Android 12) pero avisos apagados en los ajustes del móvil.
                    abrirAjustesAvisos(context)
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.avisos_activar)) }
        } else {
            BotonContorno(onClick = {
                enviado = notificador.prueba()
                mensaje = if (enviado) null else textoDenegado
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.avisos_probar)) }
            // El aviso llega sin asomarse: se dice dónde buscarlo.
            if (enviado) {
                Text(
                    stringResource(R.string.avisos_prueba_enviado),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // Si Android no deja avisar: qué pasa y el ajuste que lo arregla, juntos.
        mensaje?.let {
            BandaAviso(
                it,
                gravedad = Gravedad.NEGATIVO,
                accion = stringResource(R.string.avisos_abrir_ajustes) to { abrirAjustesAvisos(context) },
            )
        }
        if (activados && !sinOptimizar) {
            // Lo de la batería es un consejo, no un fallo: en su banda de información, con su botón. Con los avisos apagados
            // no viene a cuento: antes hay que activarlos.
            BandaAviso(
                stringResource(R.string.avisos_bateria),
                gravedad = Gravedad.INFORMACION,
                // El mismo botón y el mismo camino que la fila de la batería de «Estado de este móvil».
                accion = stringResource(R.string.estado_bateria_arreglar) to { Notificaciones.abrirInformacionDeLaApp(context); Unit },
            )
        }
    }

    SeccionInteligentes(app, activados)

    Seccion(stringResource(R.string.avisos_bloqueo)) {
        InterruptorDeLibro(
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

/** Un aviso inteligente en la pantalla: su nombre y la línea de qué hace. */
private class FilaInteligente(val tipo: TipoInteligente, @StringRes val nombre: Int, @StringRes val ayuda: Int)

private val FILAS = listOf(
    FilaInteligente(TipoInteligente.FUERA_DE_LO_NORMAL, R.string.avisos_int_ajuste_fuera, R.string.avisos_int_ajuste_fuera_ayuda),
    FilaInteligente(TipoInteligente.CARGO_REPETIDO, R.string.avisos_int_ajuste_repetido, R.string.avisos_int_ajuste_repetido_ayuda),
    FilaInteligente(TipoInteligente.RECIBO_MAS_CARO, R.string.avisos_int_ajuste_recibo, R.string.avisos_int_ajuste_recibo_ayuda),
    FilaInteligente(TipoInteligente.SALDO_EN_NEGATIVO, R.string.avisos_int_ajuste_saldo, R.string.avisos_int_ajuste_saldo_ayuda),
    FilaInteligente(TipoInteligente.PRESUPUESTO, R.string.avisos_int_ajuste_presupuesto, R.string.avisos_int_ajuste_presupuesto_ayuda),
    FilaInteligente(TipoInteligente.NOMINA, R.string.avisos_int_ajuste_nomina, R.string.avisos_int_ajuste_nomina_ayuda),
)

/** Los avisos inteligentes: un interruptor por aviso, cuántos salen al día y de qué cuentas avisa este móvil. */
@Composable
private fun SeccionInteligentes(app: AppConjunta, activados: Boolean) {
    val ajustes = remember { AjustesInteligentes(app) }
    val encendidos = remember {
        mutableStateMapOf<TipoInteligente, Boolean>().apply { TipoInteligente.entries.forEach { put(it, ajustes.activo(it)) } }
    }
    var todas by remember { mutableStateOf(ajustes.todasLasCuentas) }
    val preferencias = app.preferencias

    Seccion(stringResource(R.string.avisos_int_seccion), subtitulo = stringResource(R.string.avisos_int_seccion_ayuda)) {
        // Encendidos aquí no sirven de nada si Android no deja avisar: se dice, en vez de dejar creer que llegan.
        if (!activados) {
            Text(
                stringResource(R.string.avisos_int_sin_permiso),
                Modifier.fillMaxWidth().background(Conjunta.colores.atencionSuave).padding(horizontal = Espacio.margen, vertical = Espacio.m),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        FILAS.forEach { fila ->
            InterruptorDeLibro(
                titulo = stringResource(fila.nombre),
                encendido = encendidos[fila.tipo] == true,
                alCambiar = {
                    encendidos[fila.tipo] = it
                    ajustes.activar(fila.tipo, it)
                },
                ayuda = stringResource(fila.ayuda),
            )
        }
    }

    Seccion(stringResource(R.string.avisos_int_cuentas)) {
        val yo = preferencias.yo
        Segmentado(
            listOf(stringResource(R.string.avisos_int_cuentas_mias, yo?.let(preferencias::nombre).orEmpty()), stringResource(R.string.avisos_int_cuentas_todas)),
            elegida = if (todas) 1 else 0,
            alElegir = {
                todas = it == 1
                ajustes.todasLasCuentas = todas
            },
            modifier = Modifier.padding(horizontal = Espacio.m),
        )
        Text(
            if (todas) {
                stringResource(R.string.avisos_int_cuentas_ayuda_todas, yo?.otra?.let(preferencias::nombre).orEmpty())
            } else {
                stringResource(R.string.avisos_int_cuentas_ayuda_mias, yo?.let(preferencias::nombre).orEmpty())
            },
            Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.m, bottom = Espacio.s),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
