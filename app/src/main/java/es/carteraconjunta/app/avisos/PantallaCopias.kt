package es.carteraconjunta.app.avisos

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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

    Tarjeta(separacion = Espacio.s) {
        Button(onClick = { mensaje = null; exportar.launch(CopiasApp.nombreArchivo()) }, enabled = !ocupado) {
            Text(stringResource(R.string.copias_exportar))
        }
        Nota(stringResource(R.string.copias_sin_cifrar))
        OutlinedButton(
            onClick = { mensaje = null; abrir.launch(TIPOS_ABRIR) },
            enabled = !ocupado,
            modifier = Modifier.padding(top = Espacio.s),
        ) {
            Text(stringResource(R.string.copias_restaurar))
        }
        Nota(stringResource(R.string.copias_sin_claves))
        if (ocupado) Text(stringResource(R.string.copias_trabajando), style = MaterialTheme.typography.bodySmall)
        mensaje?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }

    pendiente?.let { exp ->
        val fecha = Fechas.corta(Instant.ofEpochMilli(exp.exportadaEn).atZone(AppConjunta.MADRID).toLocalDate())
        AlertDialog(
            onDismissRequest = { pendiente = null },
            title = { Text(stringResource(R.string.copias_confirmar_titulo)) },
            text = { Text(stringResource(R.string.copias_confirmar_texto, fecha, exp.vivas("movements"), exp.vivas("accounts"))) },
            confirmButton = {
                TextButton(onClick = {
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
                }) { Text(stringResource(R.string.copias_sustituir)) }
            },
            dismissButton = { TextButton(onClick = { pendiente = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

/** El aviso que va debajo de cada botón: una frase, en pequeño. */
@Composable
private fun Nota(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Tipos que se ofrecen al restaurar: el ZIP de la exportación o su `datos.json` suelto. */
private val TIPOS_ABRIR = arrayOf(Copias.TIPO_MIME, "application/json", "application/octet-stream")
