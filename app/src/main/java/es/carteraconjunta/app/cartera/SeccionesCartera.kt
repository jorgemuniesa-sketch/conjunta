package es.carteraconjunta.app.cartera

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.precios.PrecioManual
import java.time.LocalDate

/*
 * Piezas de la pestaña Cartera que vienen de las fases 4 y 9: lo pendiente (planes detectados y compras sin asignar),
 * la lista de compras deducidas, el precio a mano y la lectura del archivo CSV.
 */

/** Cabecera de una tarjeta de lo pendiente: el icono de aviso, el título y qué hay que hacer. */
@Composable
private fun CabeceraPendiente(titulo: String, ayuda: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
        IconoCirculo(R.drawable.ic_info, Conjunta.colores.estimado, tamano = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(ayuda, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Planes detectados sin ETF: elegir el ETF los convierte en planes activos; descartarlos no los vuelve a proponer. */
@Composable
internal fun PlanesDetectados(
    planes: List<Plan>,
    nombre: (Persona) -> String,
    alElegirEtf: (Plan) -> Unit,
    alDescartar: (Plan) -> Unit,
) {
    if (planes.isEmpty()) return
    Tarjeta(separacion = Espacio.s) {
        CabeceraPendiente(stringResource(R.string.cartera_detectados), stringResource(R.string.cartera_detectados_ayuda))
        planes.forEach { p ->
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text("${nombre(p.persona)} · ${p.importe.formatear()}", style = MaterialTheme.typography.titleSmall)
                // Una propuesta lleva «hasta» cuando ya hay un plan de ese importe que empieza después: acaba la víspera.
                val fin = p.fin
                val fechas = if (fin == null) {
                    Fechas.corta(p.inicio)
                } else {
                    stringResource(R.string.cartera_detectado_hasta, Fechas.corta(p.inicio), Fechas.corta(fin))
                }
                Text(
                    "${es.carteraconjunta.core.cartera.FormularioPlan.nombreDia(p.diaSemana)} · $fechas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = { alElegirEtf(p) }) { Text(stringResource(R.string.cartera_elegir_etf)) }
                    TextButton(onClick = { alDescartar(p) }) { Text(stringResource(R.string.cartera_descartar)) }
                }
            }
        }
    }
}

/** Compras sin ETF: salidas de inversión que no encajan con ningún plan. Cuentan a coste hasta que alguien les asigna el ETF. */
@Composable
internal fun ComprasSinAsignar(compras: List<Compra>, nombre: (Persona) -> String, alAsignar: (Compra) -> Unit) {
    if (compras.isEmpty()) return
    Tarjeta(separacion = Espacio.s) {
        CabeceraPendiente(stringResource(R.string.cartera_pendientes_compras), stringResource(R.string.cartera_pendientes_compras_ayuda))
        compras.forEach { c ->
            Separador()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Column(Modifier.weight(1f)) {
                    Text(c.importe.formatear(), style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${Fechas.corta(c.fecha)} · ${nombre(c.persona)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(onClick = { alAsignar(c) }) { Text(stringResource(R.string.cartera_asignar)) }
            }
        }
    }
}

/**
 * Compras deducidas, de la más reciente a la más antigua, con el día en que Trade Republic compró. Las participaciones
 * salen del cierre de Xetra de ese día; las sin asignar se pueden asignar a un ETF a mano. Con [nombreFondo] cada fila dice de qué ETF es; en
 * la pantalla de un ETF no hace falta. Enseña [visibles] y, si hay más, un botón para verlas todas.
 */
@Composable
internal fun ListaCompras(
    compras: List<Compra>,
    nombre: (Persona) -> String,
    nombreFondo: ((String) -> String)?,
    alAsignar: (Compra) -> Unit,
    visibles: Int = COMPRAS_VISIBLES,
) {
    var todas by rememberSaveable { mutableStateOf(false) }
    val lista = if (todas) compras else compras.take(visibles)
    lista.forEachIndexed { i, c ->
        if (i > 0) Separador()
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            val etf = when {
                nombreFondo == null -> null
                else -> c.isin?.let(nombreFondo) ?: stringResource(R.string.cartera_sin_asignar)
            }
            Row {
                Text(
                    listOfNotNull(Fechas.corta(c.fecha), nombre(c.persona), etf).joinToString(" · "),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(c.importe.formatear(), style = MaterialTheme.typography.titleSmall)
            }
            val partes = c.participaciones
            val precio = c.precio
            val fechaPrecio = c.fechaPrecio
            val detalle = if (partes != null && precio != null && fechaPrecio != null) {
                stringResource(
                    R.string.cartera_compra_con_precio,
                    Decimales.formatear(partes), precioEnEuros(precio), Fechas.corta(fechaPrecio),
                )
            } else {
                stringResource(R.string.cartera_compra_sin_precio)
            }
            val aMano = if (c.asignadaPor == AsignacionCompra.MANUAL) " · " + stringResource(R.string.cartera_compra_a_mano) else ""
            Text(detalle + aMano, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (c.isin == null) TextButton(onClick = { alAsignar(c) }) { Text(stringResource(R.string.cartera_asignar)) }
        }
    }
    if (compras.size > visibles) {
        TextButton(onClick = { todas = !todas }) {
            Text(if (todas) stringResource(R.string.cartera_ver_menos) else stringResource(R.string.cartera_ver_todas, compras.size))
        }
    }
}

internal const val COMPRAS_VISIBLES = 10

/** Elegir un ETF de la lista (para un plan detectado o una compra sin asignar). */
@Composable
internal fun DialogoElegirEtf(titulo: String, fondos: List<Fondo>, alCerrar: () -> Unit, alElegir: (Fondo) -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(titulo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                fondos.forEach { f ->
                    Text(
                        "${f.nombre} · ${f.ticker}",
                        Modifier.fillMaxWidth().clickable { alElegir(f) }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Precio a mano de un ETF, validado con [PrecioManual]. */
@Composable
internal fun DialogoPrecioManual(fondo: Fondo, hoy: LocalDate, alCerrar: () -> Unit, alGuardar: (Precio) -> Unit) {
    var fecha by remember { mutableStateOf(Fechas.corta(hoy)) }
    var precio by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val fechaMala = stringResource(R.string.cartera_fecha_no_valida)
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.cartera_precio_titulo, fondo.nombre)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = fecha, onValueChange = { fecha = it.take(10) }, singleLine = true,
                    label = { Text(stringResource(R.string.cartera_fecha)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = precio, onValueChange = { precio = it.take(16) }, singleLine = true,
                    label = { Text(stringResource(R.string.cartera_precio)) }, isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val dia = Fechas.parsearCorta(fecha)
                if (dia == null) {
                    error = fechaMala
                } else {
                    when (val r = PrecioManual.crear(fondo.isin, dia, precio, hoy)) {
                        is PrecioManual.Resultado.Valido -> alGuardar(r.precio)
                        is PrecioManual.Resultado.Invalido -> error = r.motivo
                    }
                }
            }) { Text(stringResource(R.string.guardar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Elegir de quién es el CSV antes de abrir el selector de archivos. */
@Composable
internal fun DialogoPersonaCsv(nombre: (Persona) -> String, alCerrar: () -> Unit, alElegir: (Persona) -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.cartera_csv_de_quien)) },
        text = {
            Column {
                Persona.entries.forEach { p ->
                    Text(
                        nombre(p),
                        Modifier.fillMaxWidth().clickable { alElegir(p) }.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Lee el archivo elegido sin pasar de [ImportadorCsv.TAMANO_MAXIMO]. null si no se puede leer o es mayor. */
internal fun leerArchivo(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val nombre = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "trade_republic.csv"
    val bytes = context.contentResolver.openInputStream(uri)?.use { entrada ->
        val salida = java.io.ByteArrayOutputStream()
        val bloque = ByteArray(BLOQUE)
        while (true) {
            val leidos = entrada.read(bloque)
            if (leidos < 0) break
            salida.write(bloque, 0, leidos)
            if (salida.size() > ImportadorCsv.TAMANO_MAXIMO) return@runCatching null
        }
        salida.toByteArray()
    } ?: return@runCatching null
    nombre to bytes.toString(Charsets.UTF_8)
}.getOrNull()

private const val BLOQUE = 64 * 1024

/** Tipos que ofrece el selector de archivos: los CSV llegan con tipos distintos según la app que los guardó. */
internal val TIPOS_CSV = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream")
