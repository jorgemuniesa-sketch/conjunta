package es.carteraconjunta.app.cartera

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import es.carteraconjunta.core.cartera.FormularioFondo
import es.carteraconjunta.core.cartera.FormularioParticipaciones
import es.carteraconjunta.core.cartera.FormularioPlan
import es.carteraconjunta.core.cartera.Resultado
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

private val NOMBRES_INDICE = mapOf(
    Indice.SP500 to "S&P 500",
    Indice.WORLD to "MSCI World",
    Indice.EUROPE to "Europa",
    Indice.EM to "Emergentes",
    Indice.WORLD_EW to "World equiponderado",
    Indice.OTRO to "Otro",
)

/**
 * Alta o edición de un ETF. [isinPropuesto] y [nombrePropuesto] rellenan un alta con lo que dice el concepto de sus
 * compras: el ticker no se inventa, lo escribe la persona.
 */
@Composable
fun DialogoFondo(
    inicial: Fondo?,
    alCerrar: () -> Unit,
    alGuardar: (Fondo) -> Unit,
    alBorrar: (() -> Unit)?,
    isinPropuesto: String? = null,
    nombrePropuesto: String? = null,
) {
    var isin by remember { mutableStateOf(inicial?.isin ?: isinPropuesto.orEmpty()) }
    var ticker by remember { mutableStateOf(inicial?.ticker.orEmpty()) }
    var nombre by remember { mutableStateOf(inicial?.nombre ?: nombrePropuesto.orEmpty()) }
    var indice by remember { mutableStateOf(inicial?.indice ?: Indice.WORLD) }
    var ter by remember { mutableStateOf(inicial?.ter?.let(Decimales::formatear).orEmpty()) }
    var errores by remember { mutableStateOf(emptyMap<String, String>()) }

    Formulario(
        titulo = stringResource(if (inicial == null) R.string.cartera_nuevo_fondo else R.string.cartera_editar_fondo),
        alCerrar = alCerrar,
        alBorrar = alBorrar,
        alGuardar = {
            when (val r = FormularioFondo.validar(isin, ticker, nombre, indice, ter)) {
                is Resultado.Valido -> alGuardar(r.valor)
                is Resultado.Errores -> errores = r.porCampo
            }
        },
    ) {
        // El ISIN identifica el fondo: no se cambia al editar.
        Campo("ISIN", isin, errores["isin"], habilitado = inicial == null) { isin = it.take(14) }
        Campo(stringResource(R.string.cartera_ticker), ticker, errores["ticker"]) { ticker = it.take(16) }
        Campo(stringResource(R.string.cartera_nombre), nombre, errores["nombre"]) { nombre = it.take(80) }
        Selector(stringResource(R.string.cartera_indice), NOMBRES_INDICE.getValue(indice), Indice.entries.map { NOMBRES_INDICE.getValue(it) }) {
            indice = Indice.entries[it]
        }
        Campo(stringResource(R.string.cartera_ter), ter, errores["ter"], numerico = true) { ter = it.take(8) }
    }
}

@Composable
fun DialogoPlan(
    inicial: Plan?,
    fondos: List<Fondo>,
    nombre: (Persona) -> String,
    hoy: LocalDate,
    alCerrar: () -> Unit,
    alGuardar: (Plan) -> Unit,
    alBorrar: (() -> Unit)?,
    /** En un plan nuevo, el ETF que sale ya elegido (cuando se añade desde la pantalla de ese ETF). */
    isinInicial: String? = null,
    /** De quién sale un plan nuevo mientras no se diga otra cosa. */
    personaInicial: Persona = Persona.P1,
) {
    var persona by remember { mutableStateOf(inicial?.persona ?: personaInicial) }
    var isin by remember { mutableStateOf(inicial?.isin ?: isinInicial ?: fondos.singleOrNull()?.isin) }
    var importe by remember { mutableStateOf(inicial?.importe?.aEuros()?.let(Decimales::formatear).orEmpty()) }
    var dia by remember { mutableIntStateOf(inicial?.diaSemana ?: 1) }
    var inicio by remember { mutableStateOf(Fechas.escrita(inicial?.inicio ?: hoy)) }
    var fin by remember { mutableStateOf(inicial?.fin?.let(Fechas::escrita).orEmpty()) }
    var errores by remember { mutableStateOf(emptyMap<String, String>()) }

    Formulario(
        titulo = stringResource(if (inicial == null) R.string.cartera_nuevo_plan else R.string.cartera_editar_plan),
        alCerrar = alCerrar,
        alBorrar = alBorrar,
        alGuardar = {
            val id = inicial?.id ?: UUID.randomUUID().toString()
            when (val r = FormularioPlan.validar(id, persona, isin, importe, dia, inicio, fin, inicial?.origen ?: es.carteraconjunta.core.modelo.OrigenPlan.MANUAL)) {
                is Resultado.Valido -> alGuardar(r.valor)
                is Resultado.Errores -> errores = r.porCampo
            }
        },
    ) {
        ElegirPersona(persona, nombre) { persona = it }
        ElegirFondo(fondos, isin, errores["isin"]) { isin = it }
        Campo(stringResource(R.string.cartera_importe), importe, errores["importe"], numerico = true) { importe = it.take(12) }
        val dias = Fechas.DIAS + stringResource(R.string.cartera_cualquier_dia)
        Selector(stringResource(R.string.cartera_dia), dias[FormularioPlan.indiceDia(dia)], dias, errores["dia"]) {
            dia = FormularioPlan.diaDeIndice(it)
        }
        Campo(stringResource(R.string.cartera_inicio), inicio, errores["inicio"]) { inicio = it.take(10) }
        Campo(stringResource(R.string.cartera_fin), fin, errores["fin"]) { fin = it.take(10) }
    }
}

@Composable
fun DialogoPartida(
    inicial: Participaciones?,
    fondos: List<Fondo>,
    nombre: (Persona) -> String,
    hoy: LocalDate,
    alCerrar: () -> Unit,
    alGuardar: (Participaciones) -> Unit,
    alBorrar: (() -> Unit)?,
    /** En unas nuevas, el ETF que sale ya elegido (cuando se añaden desde la pantalla de ese ETF). */
    isinInicial: String? = null,
    /** De quién salen unas nuevas mientras no se diga otra cosa. */
    personaInicial: Persona = Persona.P1,
) {
    var persona by remember { mutableStateOf(inicial?.persona ?: personaInicial) }
    var isin by remember { mutableStateOf(inicial?.isin ?: isinInicial ?: fondos.singleOrNull()?.isin) }
    var partes by remember { mutableStateOf(inicial?.participaciones?.let(Decimales::formatear).orEmpty()) }
    var precio by remember { mutableStateOf(inicial?.precioMedio?.let(Decimales::formatear).orEmpty()) }
    // Lo normal es copiar lo que pone hoy Trade Republic: esa es la fecha si no se cambia.
    var fecha by remember { mutableStateOf(Fechas.escrita(inicial?.aFecha ?: hoy)) }
    var errores by remember { mutableStateOf(emptyMap<String, String>()) }

    Formulario(
        titulo = stringResource(R.string.cartera_partida),
        alCerrar = alCerrar,
        alBorrar = alBorrar,
        alGuardar = {
            when (val r = FormularioParticipaciones.validar(persona, isin, partes, precio, fecha)) {
                is Resultado.Valido -> alGuardar(r.valor)
                is Resultado.Errores -> errores = r.porCampo
            }
        },
    ) {
        // Persona y ETF forman la clave: al editar no se cambian.
        if (inicial == null) {
            ElegirPersona(persona, nombre) { persona = it }
            ElegirFondo(fondos, isin, errores["isin"]) { isin = it }
        } else {
            Text(
                "${nombre(inicial.persona)} · ${fondos.firstOrNull { it.isin == inicial.isin }?.nombre ?: inicial.isin}",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        Campo(stringResource(R.string.cartera_participaciones), partes, errores["participaciones"], numerico = true) { partes = it.take(16) }
        Campo(stringResource(R.string.cartera_precio_medio), precio, errores["precio"], numerico = true) { precio = it.take(12) }
        Campo(stringResource(R.string.cartera_a_fecha), fecha, errores["fecha"]) { fecha = it.take(10) }
    }
}

/**
 * Los ETF, las participaciones de partida y los planes de una vez, desde un archivo o pegando su texto (ver
 * [DatosDePartida]). Enseña lo que trae y dice cuántos datos hay listos o qué línea no vale; solo deja importar cuando
 * todo vale. Con planes, dice antes de quién son y desde cuándo sustituyen a los que tenía.
 */
@Composable
fun DialogoDatosDePartida(
    yo: Persona?,
    isinConocidos: Set<String>,
    nombre: (Persona) -> String,
    alCerrar: () -> Unit,
    alImportar: (DatosDePartida.Leidos) -> Unit,
) {
    var texto by remember { mutableStateOf("") }
    var ilegible by remember { mutableStateOf(false) }
    val lectura = remember(texto, yo, isinConocidos) {
        if (texto.isBlank()) null else DatosDePartida.leer(texto, yo, isinConocidos)
    }
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    // El archivo elegido solo rellena el cuadro de texto: lo que se importa es lo que se ve.
    val selector = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        alcance.launch {
            val leido = withContext(Dispatchers.IO) { leerArchivo(contexto, uri) }?.second
            ilegible = leido == null
            if (leido != null) texto = leido.take(MAXIMO_TEXTO_PARTIDA)
        }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        // El mismo ancho que los demás formularios (ver [Formulario]).
        modifier = Modifier.padding(horizontal = Espacio.xl),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colorTarjeta(),
        title = { Text(stringResource(R.string.cartera_partida_importar_titulo), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                AyudaDePartida(stringResource(R.string.cartera_partida_importar_ayuda))
                BotonContorno(onClick = { selector.launch(TIPOS_CSV) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_archivo), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.cartera_partida_importar_archivo), Modifier.padding(start = Espacio.s))
                }
                if (ilegible) {
                    Text(
                        stringResource(R.string.cartera_partida_importar_ilegible),
                        color = Conjunta.colores.negativo,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = texto,
                    onValueChange = {
                        texto = it.take(MAXIMO_TEXTO_PARTIDA)
                        ilegible = false
                    },
                    label = { Text(stringResource(R.string.cartera_partida_importar_campo)) },
                    minLines = 4,
                    maxLines = 10,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
                when (lectura) {
                    null -> Unit
                    is DatosDePartida.Lectura.Valida -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        ResultadoDePartida(
                            stringResource(R.string.cartera_partida_importar_listo, loQueTrae(LocalResources.current, lectura.datos)),
                            bien = true,
                        )
                        lectura.datos.planes.groupBy { it.persona }.toSortedMap().forEach { (persona, planes) ->
                            Text(
                                stringResource(R.string.cartera_partida_importar_cambian, nombre(persona), Fechas.corta(planes.minOf { it.inicio })),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is DatosDePartida.Lectura.Errores -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        lectura.porLinea.take(MAXIMO_ERRORES_PARTIDA).forEach { (linea, motivo) ->
                            ResultadoDePartida(
                                if (linea > 0) stringResource(R.string.cartera_partida_importar_linea, linea, motivo) else motivo,
                                bien = false,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Boton(
                enabled = lectura is DatosDePartida.Lectura.Valida,
                onClick = { (lectura as? DatosDePartida.Lectura.Valida)?.let { alImportar(it.datos) } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.cartera_partida_importar_boton)) }
        },
        dismissButton = { BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Lo que trae un archivo, en palabras: «3 ETF, lo que ya había de 2 ETF y 3 planes semanales». Lo que no trae no se dice. */
internal fun loQueTrae(recursos: Resources, datos: DatosDePartida.Leidos): String {
    val partes = listOf(
        R.plurals.cartera_partida_cuantos_etf to datos.fondos.size,
        R.plurals.cartera_partida_cuantas_partidas to datos.participaciones.size,
        R.plurals.cartera_partida_cuantos_planes to datos.planes.size,
    ).filter { it.second > 0 }.map { (texto, n) -> recursos.getQuantityString(texto, n, n) }
    return if (partes.size < 2) partes.joinToString() else recursos.getString(R.string.cartera_partida_importar_y, partes.dropLast(1).joinToString(", "), partes.last())
}

/**
 * La ayuda de los datos de partida: el párrafo que explica, el formato de las líneas en un recuadro con letra de
 * etiqueta (es lo que hay que copiar) y la nota del final. Si el texto no tiene esas tres partes, va entero.
 */
@Composable
private fun AyudaDePartida(texto: String) {
    val partes = texto.split("\n\n")
    if (partes.size != 3) {
        Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Text(partes[0], style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        partes[1],
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(colorBaldosa()).padding(Espacio.m),
    )
    Text(partes[2], style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Lo que dice la lectura del texto pegado: listo para importar (con la marca de visto) o qué línea no vale. */
@Composable
private fun ResultadoDePartida(texto: String, bien: Boolean) {
    val color = if (bien) Conjunta.colores.positivo else Conjunta.colores.negativo
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(if (bien) R.drawable.ic_check_circulo else R.drawable.ic_error_circulo),
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Antes de borrar un ETF se pregunta: se hace desde su pantalla, con un botón a la vista. */
@Composable
fun DialogoBorrarFondo(fondo: Fondo, alCerrar: () -> Unit, alBorrar: () -> Unit) {
    val haptico = LocalHapticFeedback.current
    DialogoConfirmar(
        titulo = stringResource(R.string.cartera_borrar_fondo_titulo, fondo.nombre),
        texto = stringResource(R.string.cartera_borrar_fondo_texto),
        confirmar = stringResource(R.string.borrar),
        alConfirmar = {
            haptico.performHapticFeedback(HapticFeedbackType.Confirm)
            alBorrar()
        },
        cancelar = stringResource(R.string.cancelar),
        alCancelar = alCerrar,
        destructivo = true,
    )
}

/**
 * La pregunta antes de guardar un cuadre o una partida de hoy, si hoy toca un plan y su compra aún no ha llegado: si
 * Trade Republic ya la muestra, el dato de hoy la lleva dentro; si no, se fecha ayer y la compra se sumará al llegar.
 * Cerrar el diálogo no guarda nada.
 */
@Composable
fun DialogoCompraDeHoy(planes: List<String>, alCerrar: () -> Unit, alResponder: (yaLaMuestra: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        containerColor = colorTarjeta(),
        title = { Text(stringResource(R.string.cartera_hoy_pregunta), style = MaterialTheme.typography.headlineSmall) },
        text = {
            Text(
                stringResource(R.string.cartera_hoy_texto, planes.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Boton(onClick = { alResponder(true) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_hoy_si)) }
        },
        dismissButton = {
            BotonTexto(onClick = { alResponder(false) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cartera_hoy_no)) }
        },
    )
}

private const val MAXIMO_TEXTO_PARTIDA = 20_000
private const val MAXIMO_ERRORES_PARTIDA = 6

/**
 * El marco de los formularios de Cartera: el título con la letra de los títulos, los campos (se desplazan si no caben) y
 * abajo «Guardar» como botón principal, «Cancelar» y, si se puede, «Borrar» en el rojo de lo que no tiene vuelta atrás.
 */
@Composable
internal fun Formulario(
    titulo: String,
    alCerrar: () -> Unit,
    alBorrar: (() -> Unit)?,
    alGuardar: () -> Unit,
    campos: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        // Ancho propio (la pantalla menos 24 dp a cada lado) en vez del de diálogo del sistema: con el del sistema, Android
        // mide la ventana a dos anchos y un campo cuya etiqueta se parte en uno y no en el otro la hacía medirse sin
        // parar (FormularioSinBucleTest).
        modifier = Modifier.padding(horizontal = Espacio.xl),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colorTarjeta(),
        title = { Text(titulo, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Espacio.s)) { campos() }
        },
        confirmButton = {
            Boton(onClick = alGuardar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.guardar)) }
        },
        dismissButton = {
            Row {
                if (alBorrar != null) {
                    BotonTexto(
                        onClick = alBorrar,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                    ) { Text(stringResource(R.string.borrar)) }
                }
                BotonTexto(onClick = alCerrar, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
            }
        },
    )
}

@Composable
private fun Campo(
    etiqueta: String,
    valor: String,
    error: String?,
    numerico: Boolean = false,
    habilitado: Boolean = true,
    alCambiar: (String) -> Unit,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        singleLine = true,
        enabled = habilitado,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = if (numerico) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Selector(etiqueta: String, actual: String, opciones: List<String>, error: String? = null, alElegir: (Int) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = abierto, onExpandedChange = { abierto = it }) {
        OutlinedTextField(
            value = actual,
            onValueChange = {},
            readOnly = true,
            label = { Text(etiqueta) },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = abierto) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }, containerColor = colorTarjeta()) {
            opciones.forEachIndexed { i, texto ->
                DropdownMenuItem(text = { Text(texto) }, onClick = { alElegir(i); abierto = false })
            }
        }
    }
}

/** De quién es: las dos personas en un [Segmentado], como en el resto de la app. */
@Composable
private fun ElegirPersona(actual: Persona, nombre: (Persona) -> String, alElegir: (Persona) -> Unit) {
    Segmentado(
        opciones = Persona.entries.map(nombre),
        elegida = Persona.entries.indexOf(actual),
        alElegir = { alElegir(Persona.entries[it]) },
        modifier = Modifier.padding(bottom = Espacio.xs),
    )
}

@Composable
private fun ElegirFondo(fondos: List<Fondo>, isin: String?, error: String?, alElegir: (String) -> Unit) {
    val actual = fondos.firstOrNull { it.isin == isin }?.nombre.orEmpty()
    Selector(stringResource(R.string.cartera_etf), actual, fondos.map { it.nombre }, error) { alElegir(fondos[it].isin) }
}
