package es.carteraconjunta.tester.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.tester.android.Ajustes
import es.carteraconjunta.tester.android.AlmacenClave
import es.carteraconjunta.tester.android.AlmacenRevisiones
import es.carteraconjunta.tester.android.Avisos
import es.carteraconjunta.tester.android.Controlador
import es.carteraconjunta.tester.logica.Agente
import es.carteraconjunta.tester.logica.ClienteAnthropic
import es.carteraconjunta.tester.logica.ErrorApi
import es.carteraconjunta.tester.logica.Estado
import es.carteraconjunta.tester.logica.Gravedad
import es.carteraconjunta.tester.logica.Paquetes
import es.carteraconjunta.tester.logica.Peticiones
import es.carteraconjunta.tester.logica.Resultado
import es.carteraconjunta.tester.logica.Tokens
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ES = Locale.forLanguageTag("es-ES")
private fun miles(n: Long): String = NumberFormat.getIntegerInstance(ES).format(n)
private fun fecha(ms: Long): String = SimpleDateFormat("d MMM yyyy, HH:mm", ES).format(Date(ms))
private fun tokensEnPalabras(t: Tokens) =
    "${miles(t.total)} tokens (entrada ${miles(t.entrada)}, salida ${miles(t.salida)}, caché ${miles(t.cacheEscrita)} escritos y ${miles(t.cacheLeida)} leídos)"

@Composable
private fun Marco(titulo: String, alVolver: (() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (alVolver != null) TextButton(onClick = alVolver) { Text("‹ Volver") }
                Text(titulo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
            contenido()
        }
    }
}

@Composable
private fun Tarjeta(titulo: String?, contenido: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (titulo != null) Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            contenido()
        }
    }
}

@Composable
private fun Secundario(texto: String) =
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Aviso(texto: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
        Text(texto, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

// ———————————————————————————————————————————— Inicio

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaInicio(alIr: (String) -> Unit) {
    val ctx = LocalContext.current
    val ajustes = remember { Ajustes(ctx) }
    val almacen = remember { AlmacenClave(ctx) }
    val revisiones = remember { AlmacenRevisiones(ctx) }
    var refresco by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresco++
        onPauseOrDispose { }
    }
    val servicio by Controlador.servicioActivo.collectAsStateWithLifecycle()
    val enMarcha by Controlador.enMarcha.collectAsStateWithLifecycle()
    val progreso by Controlador.progreso.collectAsStateWithLifecycle()
    val error by Controlador.error.collectAsStateWithLifecycle()
    val ultimo by Controlador.ultimo.collectAsStateWithLifecycle()
    val mascara = remember(refresco) { almacen.mascara() }
    val lista = remember(refresco, ultimo) { revisiones.todas() }
    var paquete by remember { mutableStateOf(ajustes.paquete) }
    var demo by remember { mutableStateOf(ajustes.cargarDemo) }
    var pasos by remember { mutableStateOf(ajustes.pasosMax.toString()) }
    var tope by remember { mutableStateOf(ajustes.tokensMax.toString()) }
    var aviso by remember { mutableStateOf<String?>(null) }

    fun arrancar() {
        pasos.toIntOrNull()?.let { ajustes.pasosMax = it }
        tope.toLongOrNull()?.let { ajustes.tokensMax = it }
        pasos = ajustes.pasosMax.toString()
        tope = ajustes.tokensMax.toString()
        aviso = Controlador.empezar(ctx)
    }
    val pedirNotificaciones = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { arrancar() }

    Marco("Tester visual") {
        Secundario("Recorre Cartera conjunta con Claude, anota lo que se puede mejorar y te deja un informe y un prompt de arreglo para pegar en Claude Code.")

        if (enMarcha || progreso != null) TarjetaProgreso(enMarcha, progreso, alParar = Controlador::parar, alVolverALaApp = { Controlador.volverALaApp(ctx) })
        error?.let { Aviso(it) }

        Tarjeta("1. Clave de Anthropic") {
            Secundario(if (mascara != null) "Guardada y cifrada: $mascara" else "Sin clave. La revisión gasta tokens de la cuenta de quien pone la clave.")
            OutlinedButton(onClick = { alIr(MainActivity.RUTA_CLAVE) }) { Text(if (mascara != null) "Cambiar o probar la clave" else "Poner la clave") }
        }

        Tarjeta("2. App que se revisa") {
            Column(Modifier.selectableGroup()) {
                listOf(Paquetes.REAL, Paquetes.PRUEBAS).forEach { p ->
                    val instalada = remember(refresco) { Controlador.instalada(ctx, p) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = paquete == p, enabled = !enMarcha, role = Role.RadioButton) {
                                paquete = p
                                ajustes.paquete = p
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = paquete == p, onClick = null, enabled = !enMarcha)
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(if (p == Paquetes.REAL) "Cartera conjunta (la de verdad)" else "Cartera (pruebas), con datos inventados")
                            Secundario(p + if (instalada) "" else " · no está instalada")
                        }
                    }
                }
            }
            if (paquete == Paquetes.REAL) {
                Secundario("Con la de verdad, las capturas con los datos reales se envían a Anthropic para la revisión.")
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = demo, enabled = !enMarcha, role = Role.Checkbox) {
                            demo = !demo
                            ajustes.cargarDemo = demo
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = demo, onCheckedChange = null, enabled = !enMarcha)
                    Text("Cargar antes los datos de demostración", Modifier.padding(start = 8.dp))
                }
            }
        }

        Tarjeta("3. Permiso de accesibilidad") {
            Secundario(
                if (servicio) "Activado. Solo actúa sobre la app elegida."
                else "Sin activar. Hace falta para hacer capturas y pulsar por la app.",
            )
            OutlinedButton(onClick = { alIr(MainActivity.RUTA_PERMISO) }) { Text(if (servicio) "Ver el permiso" else "Cómo activarlo") }
        }

        Tarjeta("4. Límites") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pasos,
                    onValueChange = { pasos = it.filter(Char::isDigit).take(3) },
                    label = { Text("Pasos como mucho") },
                    singleLine = true,
                    enabled = !enMarcha,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tope,
                    onValueChange = { tope = it.filter(Char::isDigit).take(8) },
                    label = { Text("Tope de tokens del recorrido") },
                    singleLine = true,
                    enabled = !enMarcha,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Secundario("Cada paso manda una captura y el árbol de la pantalla (unos 5.000–10.000 tokens con el esfuerzo alto). El informe final gasta aparte.")
        }

        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Avisos.permisoConcedido(ctx)) {
                    pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    arrancar()
                }
            },
            enabled = !enMarcha,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Empezar la revisión") }
        aviso?.let { Aviso(it) }
        Secundario("Se revisa con el tema que tenga el móvil. Para revisar el tema oscuro, pon el móvil en modo oscuro y haz otra pasada. Mientras revisa, mira el progreso en la notificación: abrir el tester pone la revisión en pausa.")

        if (lista.isNotEmpty()) {
            Text("Últimas revisiones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            lista.forEach { r ->
                Card(
                    onClick = { alIr(MainActivity.RUTA_RESULTADO + r.fecha) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("${fecha(r.fecha)} · ${Paquetes.nombre(r.paquete)}", fontWeight = FontWeight.Medium)
                        Secundario("${r.hallazgos.size} hallazgos · ${r.pasos} pasos · ${miles(r.tokens.total)} tokens")
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaProgreso(enMarcha: Boolean, p: es.carteraconjunta.tester.logica.Progreso?, alParar: () -> Unit, alVolverALaApp: () -> Unit) {
    Tarjeta(if (enMarcha) "Revisión en marcha" else "Última revisión") {
        if (p == null) {
            Secundario("Preparando…")
        } else {
            Text("${p.estado.nombre} · paso ${p.paso} de ${p.pasosMax}", fontWeight = FontWeight.Medium)
            Secundario("Pantalla: ${p.pantalla}")
            Secundario("${p.hallazgos.size} hallazgos · ${miles(p.tokens.total)} tokens")
            if (p.mensaje.isNotBlank()) Secundario(p.mensaje)
            p.hallazgos.takeLast(5).reversed().forEach { h ->
                Text("· [${h.gravedad.nombre}] ${h.pantalla}: ${h.titulo}", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (enMarcha) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p?.estado == Estado.EN_PAUSA || p?.estado == Estado.TRABAJANDO) {
                    Button(onClick = alVolverALaApp) { Text("Volver a la revisión") }
                }
                OutlinedButton(onClick = alParar) { Text(if (p?.estado == Estado.INFORME) "Saltar el informe" else "Parar") }
            }
        }
    }
}

// ———————————————————————————————————————————— Clave

@Composable
fun PantallaClave(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val actividad = LocalActivity.current
    // Ni capturas ni miniatura en Recientes mientras se ve esta pantalla.
    DisposableEffect(actividad) {
        actividad?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { actividad?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val almacen = remember { AlmacenClave(ctx) }
    var mascara by remember { mutableStateOf(almacen.mascara()) }
    // A propósito con remember y no rememberSaveable: la clave escrita no va al estado guardado de la actividad.
    var texto by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf<String?>(null) }
    var probando by remember { mutableStateOf(false) }
    var confirmarBorrado by remember { mutableStateOf(false) }
    val ambito = rememberCoroutineScope()

    Marco("Clave de Anthropic", alVolver) {
        Tarjeta(null) {
            Secundario("Pega una clave de la API de Anthropic (console.anthropic.com). Se guarda cifrada con el Keystore del móvil, nunca se muestra entera y solo se envía a api.anthropic.com. Las revisiones gastan tokens de esa cuenta.")
            Text(if (mascara != null) "Guardada: $mascara" else "No hay ninguna guardada.", fontWeight = FontWeight.Medium)
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it.trim() },
                label = { Text("Clave nueva") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRowBotones {
                Button(onClick = {
                    almacen.guardar(texto)
                    texto = ""
                    mascara = almacen.mascara()
                    estado = "Clave guardada."
                }, enabled = texto.length >= 20) { Text("Guardar") }
                OutlinedButton(onClick = {
                    val aProbar = texto.ifEmpty { null }
                    probando = true
                    estado = "Probando…"
                    ambito.launch {
                        estado = try {
                            ClienteAnthropic({ aProbar ?: almacen.leer() }).enviar(Peticiones.prueba())
                            "La clave funciona."
                        } catch (e: ErrorApi) {
                            e.mensajeUsuario
                        }
                        probando = false
                    }
                }, enabled = !probando && (texto.isNotEmpty() || mascara != null)) { Text("Probar la clave") }
                OutlinedButton(onClick = { confirmarBorrado = true }, enabled = mascara != null) { Text("Borrar la clave") }
            }
            estado?.let { Secundario(it) }
        }
    }
    if (confirmarBorrado) {
        AlertDialog(
            onDismissRequest = { confirmarBorrado = false },
            title = { Text("¿Borrar la clave?") },
            text = { Text("Se borra del móvil. Para otra revisión tendrás que pegarla otra vez.") },
            confirmButton = {
                TextButton(onClick = {
                    almacen.borrar()
                    mascara = null
                    estado = "Clave borrada."
                    confirmarBorrado = false
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmarBorrado = false }) { Text("Cancelar") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowBotones(contenido: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { contenido() }
}

// ———————————————————————————————————————————— Permiso

@Composable
fun PantallaPermiso(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val servicio by Controlador.servicioActivo.collectAsStateWithLifecycle()
    var refresco by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresco++
        onPauseOrDispose { }
    }
    val notificaciones = remember(refresco) { Avisos.permisoConcedido(ctx) }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresco++ }

    Marco("Permiso de accesibilidad", alVolver) {
        Tarjeta(null) {
            Text(if (servicio) "Estado: activado" else "Estado: sin activar", fontWeight = FontWeight.SemiBold,
                color = if (servicio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            Secundario("El tester usa un servicio de accesibilidad propio para hacer capturas, leer lo que hay en pantalla y pulsar por la app. Solo actúa sobre Cartera conjunta y Cartera (pruebas), nunca escribe en campos de texto y no pulsa nada que cambie datos.")
        }
        Tarjeta("Paso 1 · Permitir ajustes restringidos") {
            Secundario("Como el tester se instala a mano y no desde Play, Android 13 o posterior bloquea su permiso de accesibilidad hasta que lo permitas:")
            Secundario("1. Intenta activarlo una vez en el paso 2: Android dirá que es un ajuste restringido.\n2. Abre la información de la app, toca el menú ⋮ de arriba a la derecha y elige «Permitir ajustes restringidos». Confirma con la huella o el PIN.\n3. Vuelve al paso 2.")
            OutlinedButton(onClick = {
                ctx.abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
            }) { Text("Abrir la información de la app") }
        }
        Tarjeta("Paso 2 · Activar el servicio") {
            Secundario("En Accesibilidad, entra en «Apps descargadas» (o «Aplicaciones instaladas»), elige «Tester visual» y activa el interruptor. Android avisará de que puede ver y controlar la pantalla: es lo que necesita para revisar.")
            OutlinedButton(onClick = { ctx.abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Abrir Accesibilidad") }
        }
        Tarjeta("Paso 3 · Notificaciones (opcional)") {
            Secundario(if (notificaciones) "Permitidas: verás el progreso y el botón «Parar» en una notificación." else "Para ver el progreso y el botón «Parar» sin abrir el tester.")
            if (!notificaciones && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                OutlinedButton(onClick = { pedir.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Permitir notificaciones") }
            }
        }
    }
}

private fun Context.abrir(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

// ———————————————————————————————————————————— Resultado

@Composable
fun PantallaResultado(fecha: Long, alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val r: Resultado? = remember(fecha) {
        Controlador.ultimo.value?.takeIf { it.fecha == fecha } ?: AlmacenRevisiones(ctx).todas().firstOrNull { it.fecha == fecha }
    }
    Marco("Resultado", alVolver) {
        if (r == null) Secundario("No se encuentra esta revisión.") else ContenidoResultado(r)
    }
}

@Composable
private fun ContenidoResultado(r: Resultado) {
    val ctx = LocalContext.current
    var pestana by remember { mutableIntStateOf(0) }
    var copiado by remember { mutableStateOf<String?>(null) }
    Tarjeta(null) {
        Text("${fecha(r.fecha)} · ${Paquetes.nombre(r.paquete)}", fontWeight = FontWeight.Medium)
        Secundario("${r.pasos} pasos · ${r.hallazgos.size} hallazgos · ${r.motivoFin}")
        Secundario(tokensEnPalabras(r.tokens))
        if (!r.deClaude) Secundario("Parte del resultado está armado en el móvil con lo anotado (alguna llamada final a Claude no se hizo o no terminó).")
        if (r.promptArreglo.contains(Agente.CORTADO) || r.informe.contains(Agente.CORTADO)) {
            Secundario("Lo de Claude salió cortado por largo: en «Reserva local» están todos los hallazgos.")
        }
        FlowRowBotones {
            Button(onClick = { copiar(ctx, "Prompt de arreglo", r.promptArreglo); copiado = "Prompt copiado." }) { Text("Copiar prompt") }
            OutlinedButton(onClick = {
                val enviar = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, r.promptArreglo)
                ctx.startActivity(Intent.createChooser(enviar, "Compartir el prompt"))
            }) { Text("Compartir") }
            OutlinedButton(onClick = { copiar(ctx, "Informe", r.informe); copiado = "Informe copiado." }) { Text("Copiar informe") }
        }
        copiado?.let { Secundario(it) }
    }
    PrimaryTabRow(selectedTabIndex = pestana) {
        listOf("Informe", "Prompt", "Hallazgos", "Reserva local").forEachIndexed { i, t ->
            Tab(selected = pestana == i, onClick = { pestana = i }, text = { Text(t) })
        }
    }
    when (pestana) {
        0 -> Tarjeta(null) { SelectionContainer { Text(r.informe, style = MaterialTheme.typography.bodyMedium) } }
        1 -> Tarjeta(null) {
            SelectionContainer { Text(r.promptArreglo, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, lineHeight = 18.sp) }
        }
        3 -> Tarjeta(null) {
            Secundario("Armado en el móvil con todos los hallazgos, agrupados, por si lo de Claude se corta o falla.")
            FlowRowBotones {
                OutlinedButton(onClick = { copiar(ctx, "Prompt local", r.promptLocal); copiado = "Prompt local copiado." }, enabled = r.promptLocal.isNotEmpty()) {
                    Text("Copiar prompt local")
                }
                OutlinedButton(onClick = { copiar(ctx, "Informe local", r.informeLocal); copiado = "Informe local copiado." }, enabled = r.informeLocal.isNotEmpty()) {
                    Text("Copiar informe local")
                }
            }
            SelectionContainer {
                Text(
                    r.promptLocal.ifEmpty { "(Esta revisión es anterior y no guardó la reserva local.)" } + "\n\n" + r.informeLocal,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 18.sp,
                )
            }
        }
        else -> Tarjeta(null) {
            if (r.hallazgos.isEmpty()) Secundario("Sin hallazgos.")
            Gravedad.entries.forEach { g ->
                val deEsta = r.hallazgos.filter { it.gravedad == g }
                if (deEsta.isEmpty()) return@forEach
                Text("${g.nombre} (${deEsta.size})", fontWeight = FontWeight.SemiBold)
                deEsta.forEach { h ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(h.titulo, fontWeight = FontWeight.Medium)
                        Secundario("${h.pantalla} · ${h.categoria.nombre} · paso ${h.paso}")
                        if (h.detalle.isNotEmpty()) Text(h.detalle, style = MaterialTheme.typography.bodySmall)
                        if (h.sugerencia.isNotEmpty()) Text("Sugerencia: ${h.sugerencia}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun copiar(ctx: Context, etiqueta: String, texto: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(etiqueta, texto))
}
