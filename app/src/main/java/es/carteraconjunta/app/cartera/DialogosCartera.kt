package es.carteraconjunta.app.cartera

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.R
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
) {
    var persona by remember { mutableStateOf(inicial?.persona ?: Persona.P1) }
    var isin by remember { mutableStateOf(inicial?.isin ?: isinInicial ?: fondos.singleOrNull()?.isin) }
    var importe by remember { mutableStateOf(inicial?.importe?.aEuros()?.let(Decimales::formatear).orEmpty()) }
    var dia by remember { mutableIntStateOf(inicial?.diaSemana ?: 1) }
    var inicio by remember { mutableStateOf(Fechas.corta(inicial?.inicio ?: hoy)) }
    var fin by remember { mutableStateOf(inicial?.fin?.let(Fechas::corta).orEmpty()) }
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
    alCerrar: () -> Unit,
    alGuardar: (Participaciones) -> Unit,
    alBorrar: (() -> Unit)?,
) {
    var persona by remember { mutableStateOf(inicial?.persona ?: Persona.P1) }
    var isin by remember { mutableStateOf(inicial?.isin ?: fondos.singleOrNull()?.isin) }
    var partes by remember { mutableStateOf(inicial?.participaciones?.let(Decimales::formatear).orEmpty()) }
    var precio by remember { mutableStateOf(inicial?.precioMedio?.let(Decimales::formatear).orEmpty()) }
    var fecha by remember { mutableStateOf(inicial?.aFecha?.let(Fechas::corta).orEmpty()) }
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
            Text("${nombre(inicial.persona)} · ${fondos.firstOrNull { it.isin == inicial.isin }?.nombre ?: inicial.isin}")
        }
        Campo(stringResource(R.string.cartera_participaciones), partes, errores["participaciones"], numerico = true) { partes = it.take(16) }
        Campo(stringResource(R.string.cartera_precio_medio), precio, errores["precio"], numerico = true) { precio = it.take(12) }
        Campo(stringResource(R.string.cartera_a_fecha), fecha, errores["fecha"]) { fecha = it.take(10) }
    }
}

/**
 * Los ETF y las participaciones de partida de una vez, desde un archivo o pegando su texto (ver [DatosDePartida]).
 * Enseña lo que trae y dice cuántos datos hay listos o qué línea no vale; solo deja importar cuando todo vale.
 */
@Composable
fun DialogoDatosDePartida(
    yo: Persona?,
    isinConocidos: Set<String>,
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
        title = { Text(stringResource(R.string.cartera_partida_importar_titulo)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.cartera_partida_importar_ayuda), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { selector.launch(TIPOS_CSV) }) { Text(stringResource(R.string.cartera_partida_importar_archivo)) }
                if (ilegible) {
                    Text(
                        stringResource(R.string.cartera_partida_importar_ilegible),
                        color = MaterialTheme.colorScheme.error,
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
                    is DatosDePartida.Lectura.Valida -> Text(
                        stringResource(R.string.cartera_partida_importar_listo, lectura.datos.fondos.size, lectura.datos.participaciones.size),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    is DatosDePartida.Lectura.Errores -> lectura.porLinea.take(MAXIMO_ERRORES_PARTIDA).forEach { (linea, motivo) ->
                        Text(
                            if (linea > 0) stringResource(R.string.cartera_partida_importar_linea, linea, motivo) else motivo,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = lectura is DatosDePartida.Lectura.Valida,
                onClick = { (lectura as? DatosDePartida.Lectura.Valida)?.let { alImportar(it.datos) } },
            ) { Text(stringResource(R.string.cartera_partida_importar_boton)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Antes de borrar un ETF se pregunta: se hace desde su pantalla, con un botón a la vista. */
@Composable
fun DialogoBorrarFondo(fondo: Fondo, alCerrar: () -> Unit, alBorrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.cartera_borrar_fondo_titulo, fondo.nombre)) },
        text = { Text(stringResource(R.string.cartera_borrar_fondo_texto)) },
        confirmButton = { TextButton(onClick = alBorrar) { Text(stringResource(R.string.borrar)) } },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

private const val MAXIMO_TEXTO_PARTIDA = 20_000
private const val MAXIMO_ERRORES_PARTIDA = 6

@Composable
private fun Formulario(
    titulo: String,
    alCerrar: () -> Unit,
    alBorrar: (() -> Unit)?,
    alGuardar: () -> Unit,
    campos: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { campos() }
        },
        confirmButton = { TextButton(onClick = alGuardar) { Text(stringResource(R.string.guardar)) } },
        dismissButton = {
            Row {
                if (alBorrar != null) TextButton(onClick = alBorrar) { Text(stringResource(R.string.borrar)) }
                TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) }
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
        ExposedDropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
            opciones.forEachIndexed { i, texto ->
                DropdownMenuItem(text = { Text(texto) }, onClick = { alElegir(i); abierto = false })
            }
        }
    }
}

@Composable
private fun ElegirPersona(actual: Persona, nombre: (Persona) -> String, alElegir: (Persona) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Persona.entries.forEach { p ->
            ChipOpcion(nombre(p), actual == p, { alElegir(p) })
        }
    }
}

@Composable
private fun ElegirFondo(fondos: List<Fondo>, isin: String?, error: String?, alElegir: (String) -> Unit) {
    val actual = fondos.firstOrNull { it.isin == isin }?.nombre.orEmpty()
    Selector(stringResource(R.string.cartera_etf), actual, fondos.map { it.nombre }, error) { alElegir(fondos[it].isin) }
}
