package es.carteraconjunta.app.avisos

import android.net.Uri
import android.provider.DocumentsContract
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.FilaInterruptor
import es.carteraconjunta.app.ui.componentes.Hace
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.horaDeAhora
import es.carteraconjunta.app.ui.componentes.textoHace
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.CancellationException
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

    /** Exporta a [salida]; con [contrasena], cifrada. La contraseña no se guarda en ningún sitio. */
    suspend fun exportar(app: AppConjunta, salida: OutputStream, contrasena: CharArray? = null): Unit = withContext(Dispatchers.IO) {
        Copias(app.db).exportar(salida, preferencias(app), app.ahora(), contrasena)
    }

    /**
     * Exporta a [salida], la cierra y, solo si todo ha ido bien, apunta cuándo ha sido: con eso la fila de Ajustes dice
     * «Última exportación hace…». La hora es la del móvil, que es con la que se compara al pintarla.
     */
    suspend fun exportarYApuntar(app: AppConjunta, salida: OutputStream, contrasena: CharArray? = null) {
        salida.use { exportar(app, it, contrasena) }
        app.preferencias.ultimaExportacion = System.currentTimeMillis()
    }

    /**
     * Exporta al archivo que da [abrir] (el que se acaba de crear al elegir dónde guardarlo) y apunta cuándo. Si no se
     * puede abrir o algo falla a medias (sin sitio, la nube que corta), se llama a [borrar]: no queda un archivo vacío o
     * cortado que parezca una copia buena y que después no se pueda restaurar. Devuelve si ha ido bien.
     */
    suspend fun exportarA(app: AppConjunta, abrir: () -> OutputStream?, borrar: () -> Unit, contrasena: CharArray? = null): Boolean {
        try {
            val salida = abrir()
            if (salida == null) {
                runCatching(borrar)
                return false
            }
            exportarYApuntar(app, salida, contrasena)
            return true
        } catch (e: CancellationException) {
            runCatching(borrar)
            throw e
        } catch (e: Exception) {
            runCatching(borrar)
            return false
        }
    }

    /** Lee una exportación; si va cifrada, con [contrasena] (sin ella lanza [CopiaConContrasena]). */
    suspend fun leer(app: AppConjunta, entrada: InputStream, contrasena: CharArray? = null): Exportacion = withContext(Dispatchers.IO) {
        Copias(app.db).leer(entrada, app.ahora(), contrasena)
    }

    /** Lo que sale de abrir una copia para restaurarla ([abrir]). */
    sealed interface Apertura {
        class Lista(val exportacion: Exportacion) : Apertura
        class PideContrasena(val incorrecta: Boolean) : Apertura
        class NoValida(val mensaje: String) : Apertura

        /**
         * Android ya no deja leer el archivo: el permiso que dio al elegirlo se fue al cerrarse la app (mientras se
         * escribía la contraseña, por ejemplo). Hay que volver a elegirlo.
         */
        data object SinPermiso : Apertura
    }

    /** Abre la copia que da [abrir] y la lee, con [contrasena] si la lleva. No cambia nada. */
    suspend fun abrir(app: AppConjunta, abrir: () -> InputStream?, contrasena: CharArray? = null): Apertura = try {
        val entrada = abrir()
        if (entrada == null) Apertura.NoValida(Copias.NO_VALIDA) else Apertura.Lista(entrada.use { leer(app, it, contrasena) })
    } catch (e: CancellationException) {
        throw e
    } catch (e: CopiaConContrasena) {
        Apertura.PideContrasena(e.incorrecta)
    } catch (e: ExportacionNoValida) {
        Apertura.NoValida(e.message ?: Copias.NO_VALIDA)
    } catch (e: SecurityException) {
        Apertura.SinPermiso
    } catch (e: Exception) {
        Apertura.NoValida(Copias.NO_VALIDA)
    }

    /**
     * La contraseña escrita para la exportación, mientras se elige dónde guardarla: solo en la memoria y solo hasta que
     * se usa. No va en el estado guardado de la pantalla, que Android puede escribir en el disco.
     */
    private var contrasenaPendiente: CharArray? = null

    @Synchronized
    fun apartarContrasena(contrasena: CharArray) {
        contrasenaPendiente?.fill('\u0000')
        contrasenaPendiente = contrasena
    }

    @Synchronized
    fun tomarContrasena(): CharArray? = contrasenaPendiente.also { contrasenaPendiente = null }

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

    /** El nombre que se propone: `.zip` sin contraseña; con ella ya no es un ZIP que se pueda abrir, y no se llama así. */
    fun nombreArchivo(cifrada: Boolean = false): String =
        "cartera-conjunta-${AppConjunta.hoyMadrid()}" + if (cifrada) ".cifrada" else ".zip"
}

/**
 * Lo que devuelve un trabajo de la pantalla: un mensaje y, al abrir un archivo, la exportación a confirmar o, si lleva
 * contraseña, el archivo para pedirla ([pedirContrasena]; [incorrecta] si la que se dio no lo abre).
 */
private class Resultado(
    val mensaje: String?,
    val exportacion: Exportacion? = null,
    val pedirContrasena: Uri? = null,
    val incorrecta: Boolean = false,
)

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
    // Antes de exportar se pregunta si con contraseña; al restaurar una copia con contraseña, se pide (el archivo se
    // recuerda aunque Android vuelva a crear la pantalla; la contraseña, nunca).
    var preguntandoExportar by remember { mutableStateOf(false) }
    var conContrasena by rememberSaveable { mutableStateOf<String?>(null) }
    var contrasenaMala by rememberSaveable { mutableStateOf(false) }

    val textoExportada = stringResource(R.string.copias_exportada)
    val textoNoExportada = stringResource(R.string.copias_no_exportada)
    val textoRestaurada = stringResource(R.string.copias_restaurada)
    val textoOcupada = stringResource(R.string.copias_sincronizando)
    val textoNoRestaurada = stringResource(R.string.copias_no_restaurada)
    val textoExportadaCifrada = stringResource(R.string.copias_exportada_cifrada)
    val textoContrasenaPerdida = stringResource(R.string.copias_contrasena_perdida)
    val textoVuelveAElegir = stringResource(R.string.copias_vuelve_a_elegir)

    /** Trabajo en el ámbito de la app (termina aunque se cierre la pantalla); el resultado vuelve a la pantalla. */
    fun enSegundoPlano(trabajo: suspend () -> Resultado) {
        ocupado = true
        alcance.launch {
            val r = app.ambito.async { trabajo() }.await()
            mensaje = r.mensaje
            pendiente = r.exportacion
            conContrasena = r.pedirContrasena?.toString()
            contrasenaMala = r.incorrecta
            ocupado = false
        }
    }

    /** Escribe la exportación en [uri]; con [contrasena], cifrada, y la borra al acabar. Si falla, el archivo se quita. */
    fun escribir(uri: Uri, contrasena: CharArray?) = enSegundoPlano {
        try {
            val bien = CopiasApp.exportarA(
                app,
                abrir = { context.contentResolver.openOutputStream(uri, "wt") },
                borrar = { DocumentsContract.deleteDocument(context.contentResolver, uri) },
                contrasena = contrasena,
            )
            Resultado(
                when {
                    !bien -> textoNoExportada
                    contrasena != null -> textoExportadaCifrada
                    else -> textoExportada
                },
            )
        } finally {
            contrasena?.fill('\u0000')
        }
    }

    val exportarZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Copias.TIPO_MIME)) { uri: Uri? ->
        if (uri != null) escribir(uri, null)
    }
    val exportarCifrada = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Copias.TIPO_MIME_CIFRADA)) { uri: Uri? ->
        val contrasena = CopiasApp.tomarContrasena()
        when {
            uri == null -> contrasena?.fill('\u0000')
            // Android cerró la app mientras se elegía dónde guardarla y la contraseña se fue con ella: no se guarda sin
            // cifrar algo que se pidió cifrado. El archivo vacío que se acaba de crear se quita.
            contrasena == null -> {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                mensaje = textoContrasenaPerdida
            }
            else -> escribir(uri, contrasena)
        }
    }

    /** Lee la copia de [uri], con [contrasena] si la lleva, y la deja para confirmar (o pide la contraseña). */
    fun abrirCopia(uri: Uri, contrasena: CharArray?) = enSegundoPlano {
        try {
            when (val a = CopiasApp.abrir(app, { context.contentResolver.openInputStream(uri) }, contrasena)) {
                is CopiasApp.Apertura.Lista -> Resultado(null, a.exportacion)
                is CopiasApp.Apertura.PideContrasena -> Resultado(null, pedirContrasena = uri, incorrecta = a.incorrecta)
                is CopiasApp.Apertura.NoValida -> Resultado(a.mensaje)
                CopiasApp.Apertura.SinPermiso -> Resultado(textoVuelveAElegir)
            }
        } finally {
            contrasena?.fill('\u0000')
        }
    }

    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) abrirCopia(uri, null)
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
        nota = stringResource(R.string.copias_con_contrasena_nota),
        detalle = if (ultima > 0) stringResource(R.string.ajustes_copias_ultima, textoHace(Hace.entre(ultima, ahora))) else null,
    ) {
        Boton(
            onClick = { mensaje = null; preguntandoExportar = true },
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

    if (preguntandoExportar) {
        DialogoContrasenaExportar(
            alCerrar = { preguntandoExportar = false },
            alExportar = { contrasena ->
                preguntandoExportar = false
                if (contrasena == null) {
                    exportarZip.launch(CopiasApp.nombreArchivo())
                } else {
                    CopiasApp.apartarContrasena(contrasena)
                    exportarCifrada.launch(CopiasApp.nombreArchivo(cifrada = true))
                }
            },
        )
    }

    conContrasena?.let { archivo ->
        DialogoContrasenaRestaurar(
            incorrecta = contrasenaMala,
            alCerrar = { conContrasena = null; contrasenaMala = false },
            alAbrir = { contrasena ->
                conContrasena = null
                abrirCopia(Uri.parse(archivo), contrasena)
            },
        )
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

/** Tipos que se ofrecen al restaurar: el ZIP de la exportación, su `datos.json` suelto o la copia con contraseña. */
private val TIPOS_ABRIR = arrayOf(Copias.TIPO_MIME, "application/json", Copias.TIPO_MIME_CIFRADA)

/**
 * Antes de exportar: con contraseña (la de fábrica), dos campos para escribirla y repetirla; sin ella, el aviso de que
 * el archivo se puede leer. Va con FLAG_SECURE, como las claves: la contraseña no sale en capturas ni en la lista de
 * apps recientes. La contraseña se escribe solo en la memoria de la pantalla, nunca en su estado guardado.
 */
@Composable
private fun DialogoContrasenaExportar(alCerrar: () -> Unit, alExportar: (CharArray?) -> Unit) {
    var sinContrasena by remember { mutableStateOf(false) }
    var contrasena by remember { mutableStateOf("") }
    var repetida by remember { mutableStateOf("") }
    val corta = contrasena.length < Copias.CONTRASENA_MINIMA
    val distinta = repetida != contrasena
    val lista = sinContrasena || (!corta && !distinta)
    AlertDialog(
        onDismissRequest = alCerrar,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        containerColor = colorTarjeta(),
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.copias_contrasena_titulo), style = MaterialTheme.typography.headlineSmall) },
        text = {
            CamposContrasenaExportar(
                sinContrasena,
                { sinContrasena = it },
                contrasena,
                { contrasena = it },
                repetida,
                { repetida = it },
            )
        },
        confirmButton = {
            Boton(
                onClick = { alExportar(if (sinContrasena) null else contrasena.toCharArray()) },
                enabled = lista,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (sinContrasena) R.string.copias_exportar_sin_contrasena else R.string.copias_exportar_con_contrasena))
            }
        },
        dismissButton = {
            BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
        },
    )
}

/**
 * Lo de dentro del diálogo de exportar: el interruptor y, con contraseña, los dos campos con lo que falta dicho desde el
 * principio (el botón del diálogo está apagado hasta que se cumple). Aparte del diálogo para poder probarlo: en
 * Robolectric un diálogo con campos no llega a reposar.
 */
@Composable
internal fun CamposContrasenaExportar(
    sinContrasena: Boolean,
    alCambiarSin: (Boolean) -> Unit,
    contrasena: String,
    alCambiarContrasena: (String) -> Unit,
    repetida: String,
    alCambiarRepetida: (String) -> Unit,
) {
    val corta = contrasena.length < Copias.CONTRASENA_MINIMA
    val distinta = repetida != contrasena
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        // El interruptor de la marca, como en el resto de Ajustes (con su marca de hecho, no solo color).
        FilaInterruptor(
            stringResource(R.string.copias_contrasena_poner),
            encendido = !sinContrasena,
            alCambiar = { alCambiarSin(!it) },
        )
        if (sinContrasena) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Icon(
                    painterResource(R.drawable.ic_info),
                    contentDescription = null,
                    tint = Conjunta.colores.atencion,
                    modifier = Modifier.size(20.dp),
                )
                Text(stringResource(R.string.copias_sin_contrasena_aviso), style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Text(
                stringResource(R.string.copias_contrasena_explicacion),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CampoContrasena(
                contrasena,
                alCambiarContrasena,
                stringResource(R.string.copias_contrasena),
                error = stringResource(R.string.copias_contrasena_corta, Copias.CONTRASENA_MINIMA)
                    .takeIf { corta && contrasena.isNotEmpty() },
                // Dicho desde el principio, no solo como error: el botón está apagado hasta que se cumple.
                ayuda = stringResource(R.string.copias_contrasena_corta, Copias.CONTRASENA_MINIMA),
            )
            CampoContrasena(
                repetida,
                alCambiarRepetida,
                stringResource(R.string.copias_contrasena_repetir),
                error = stringResource(R.string.copias_contrasena_distinta).takeIf { distinta && repetida.isNotEmpty() },
            )
        }
    }
}

/** La contraseña de una copia que la lleva, para restaurarla. [incorrecta]: la anterior no la abría. Con FLAG_SECURE. */
@Composable
private fun DialogoContrasenaRestaurar(incorrecta: Boolean, alCerrar: () -> Unit, alAbrir: (CharArray) -> Unit) {
    var contrasena by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCerrar,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        containerColor = colorTarjeta(),
        shape = RoundedCornerShape(28.dp),
        title = { Text(stringResource(R.string.copias_pedir_titulo), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                Text(
                    stringResource(R.string.copias_pedir_texto),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CampoContrasena(
                    contrasena,
                    { contrasena = it },
                    stringResource(R.string.copias_contrasena),
                    error = Copias.CONTRASENA_INCORRECTA.takeIf { incorrecta && contrasena.isEmpty() },
                )
            }
        },
        confirmButton = {
            Boton(
                onClick = { alAbrir(contrasena.toCharArray()) },
                enabled = contrasena.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.copias_abrir)) }
        },
        dismissButton = {
            BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
        },
    )
}

/** Un campo de contraseña: sin enseñarla, sin sugerencias del teclado y con su error debajo. */
@Composable
private fun CampoContrasena(valor: String, alCambiar: (String) -> Unit, etiqueta: String, error: String?, ayuda: String? = null) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        isError = error != null,
        supportingText = (error ?: ayuda)?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
    )
}
