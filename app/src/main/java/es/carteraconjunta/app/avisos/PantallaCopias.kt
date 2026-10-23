package es.carteraconjunta.app.avisos

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.textoHace
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.sincronizacion.Emparejados
import es.carteraconjunta.app.sincronizacion.SincronizacionOcupada
import es.carteraconjunta.app.sincronizacion.sincronizador
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant

/** Exportar y restaurar con la app: Room más las preferencias sin secretos. */
internal object CopiasApp {

    /** Quién usa este móvil y los nombres: lo único de las preferencias que va en la exportación. */
    fun preferencias(app: AppConjunta): Map<String, String> = buildMap {
        app.preferencias.yo?.let { put("yo", it.id) }
        Persona.entries.forEach { put("nombre_${it.id}", app.preferencias.nombre(it)) }
    }

    suspend fun exportar(app: AppConjunta, salida: OutputStream): Unit = withContext(Dispatchers.IO) {
        Copias(app.db).exportar(salida, preferencias(app), app.ahora())
    }

    /**
     * Exporta a [salida], la cierra y, solo si todo ha ido bien, apunta cuándo ha sido: con eso la fila de Ajustes dice
     * «Última exportación hace…». La hora es la del móvil, que es con la que se compara al pintarla.
     */
    suspend fun exportarYApuntar(app: AppConjunta, salida: OutputStream) {
        salida.use { exportar(app, it) }
        app.preferencias.ultimaExportacion = System.currentTimeMillis()
    }

    suspend fun leer(app: AppConjunta, entrada: InputStream): Exportacion = withContext(Dispatchers.IO) {
        Copias(app.db).leer(entrada, app.ahora())
    }

    /**
     * Sustituye los datos y después: nombres en las preferencias (en Room ya vienen en `people`), marca de agua de la
     * sincronización a cero para que el otro móvil vuelva a enviarlo todo (la unión no duplica nada y así no se pierde lo
     * que cambió después de la exportación), los avisos inteligentes desde cero (lo restaurado no avisa) y recálculo de
     * categorías y compras. Quién usa el móvil no se cambia.
     */
    suspend fun restaurar(app: AppConjunta, exportacion: Exportacion): Unit = withContext(Dispatchers.IO) {
        // Sin ninguna sincronización a la vez: una pasada a medias mezclaría lo de antes con lo restaurado y dejaría
        // la marca de agua en un punto que no corresponde a ninguno de los dos.
        app.sincronizador.enExclusiva(ESPERA_SINCRONIZACION_MS) {
            Copias(app.db).restaurar(exportacion)
            // Lo restaurado ya estaba: los avisos inteligentes empiezan de cero, sin avisar de ello.
            MemoriaInteligente(app).olvidarMarca()
            runCatching {
                val emparejados = Emparejados(app.secretos)
                emparejados.idOtro()?.let { emparejados.guardarMarca(it, MarcaDeAgua()) }
            }
        }
        Persona.entries.forEach { p ->
            exportacion.preferencias["nombre_${p.id}"]?.takeIf { it.isNotBlank() }?.let { app.preferencias.guardarNombre(p, it) }
        }
        app.alCambiarMovimientos()
    }

    /** Lo que se espera a que termine una sincronización en marcha antes de restaurar. */
    private const val ESPERA_SINCRONIZACION_MS = 30_000L

    fun nombreArchivo(): String = "cartera-conjunta-${AppConjunta.hoyMadrid()}.zip"
}

/** Lo que devuelve un trabajo de la pantalla: un mensaje y, al abrir un archivo, la exportación a confirmar. */
private class Resultado(val mensaje: String?, val exportacion: Exportacion? = null)

/**
 * Ajustes > Copias de los datos: exportar y restaurar, cada botón con su aviso debajo. El título y la frase que dice
 * qué es una exportación los pone la pantalla interior de Ajustes.
 */
@Composable
internal fun PantallaCopias(app: AppConjunta) {
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    var ocupado by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }
    var pendiente by remember { mutableStateOf<Exportacion?>(null) }

    val textoExportada = stringResource(R.string.copias_exportada)
    val textoNoExportada = stringResource(R.string.copias_no_exportada)
    val textoRestaurada = stringResource(R.string.copias_restaurada)
    val textoOcupada = stringResource(R.string.copias_sincronizando)
    val textoNoRestaurada = stringResource(R.string.copias_no_restaurada)

    /** Trabajo en el ámbito de la app (termina aunque se cierre la pantalla); el resultado vuelve a la pantalla. */
    fun enSegundoPlano(trabajo: suspend () -> Resultado) {
        ocupado = true
        alcance.launch {
            val r = app.ambito.async { trabajo() }.await()
            mensaje = r.mensaje
            pendiente = r.exportacion
            ocupado = false
        }
    }

    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Copias.TIPO_MIME)) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        enSegundoPlano {
            try {
                val salida = context.contentResolver.openOutputStream(uri, "wt")
                    ?: return@enSegundoPlano Resultado(textoNoExportada)
                CopiasApp.exportarYApuntar(app, salida)
                Resultado(textoExportada)
            } catch (e: Exception) {
                Resultado(textoNoExportada)
            }
        }
    }

    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        enSegundoPlano {
            try {
                val entrada = context.contentResolver.openInputStream(uri)
                    ?: return@enSegundoPlano Resultado(Copias.NO_VALIDA)
                Resultado(null, entrada.use { CopiasApp.leer(app, it) })
            } catch (e: ExportacionNoValida) {
                Resultado(e.message)
            } catch (e: Exception) {
                Resultado(Copias.NO_VALIDA)
            }
        }
    }

    val ahora by horaDeAhora()
    // Se vuelve a leer al acabar cada trabajo: tras exportar, la línea de la última exportación cambia sola.
    val ultima = remember(ocupado) { app.preferencias.ultimaExportacion }

    if (ocupado || mensaje != null) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(colorTarjeta())
                .border(1.dp, Conjunta.colores.trazo, MaterialTheme.shapes.medium)
                .padding(Espacio.l)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (ocupado) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                } else {
                    Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Text(
                if (ocupado) stringResource(R.string.copias_trabajando) else mensaje.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
        }
    }

    BloqueCopia(
        icono = R.drawable.ic_archivo,
        titulo = stringResource(R.string.copias_exportar_titulo),
        nota = stringResource(R.string.copias_sin_cifrar),
        detalle = if (ultima > 0) stringResource(R.string.ajustes_copias_ultima, textoHace(Hace.entre(ultima, ahora))) else null,
    ) {
        Button(
            onClick = { mensaje = null; exportar.launch(CopiasApp.nombreArchivo()) },
            enabled = !ocupado,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.copias_exportar)) }
    }

    BloqueCopia(icono = R.drawable.ic_refrescar, titulo = stringResource(R.string.copias_restaurar_titulo), nota = stringResource(R.string.copias_sin_claves)) {
        BotonContorno(
            onClick = { mensaje = null; abrir.launch(TIPOS_ABRIR) },
            enabled = !ocupado,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.copias_restaurar)) }
    }

    pendiente?.let { exp ->
        val fecha = Fechas.corta(Instant.ofEpochMilli(exp.exportadaEn).atZone(AppConjunta.MADRID).toLocalDate())
        DialogoConfirmar(
            titulo = stringResource(R.string.copias_confirmar_titulo),
            texto = stringResource(R.string.copias_confirmar_texto, fecha, exp.vivas("movements"), exp.vivas("accounts")),
            confirmar = stringResource(R.string.copias_sustituir),
            alConfirmar = {
                pendiente = null
                enSegundoPlano {
                    try {
                        CopiasApp.restaurar(app, exp)
                        Resultado(textoRestaurada)
                    } catch (e: ExportacionNoValida) {
                        Resultado(e.message)
                    } catch (e: SincronizacionOcupada) {
                        Resultado(textoOcupada)
                    } catch (e: Exception) {
                        // Algo inesperado al guardar o al recalcular: se dice y la pantalla no se queda trabajando.
                        Resultado(textoNoRestaurada)
                    }
                }
            },
            cancelar = stringResource(R.string.cancelar),
            alCancelar = { pendiente = null },
            destructivo = true,
        )
    }
}

/**
 * Una de las dos cosas que se hacen aquí: su icono en su baldosa, su [titulo], la frase que hay que saber antes (en
 * tinta, no en letra de detalle: es importante), un [detalle] opcional y su botón ancho.
 */
@Composable
private fun BloqueCopia(@DrawableRes icono: Int, titulo: String, nota: String, detalle: String? = null, boton: @Composable () -> Unit) {
    Tarjeta(separacion = Espacio.l) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(icono, MaterialTheme.colorScheme.primary, tamano = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(nota, style = MaterialTheme.typography.bodyMedium)
                if (detalle != null) {
                    Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        boton()
    }
}

/** Tipos que se ofrecen al restaurar: el ZIP de la exportación o su `datos.json` suelto. */
private val TIPOS_ABRIR = arrayOf(Copias.TIPO_MIME, "application/json", "application/octet-stream")
