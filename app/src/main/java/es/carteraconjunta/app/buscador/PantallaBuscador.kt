package es.carteraconjunta.app.buscador

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.CsvMovimientos
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Buscador de movimientos: texto (concepto, contraparte o importe, sin tildes ni mayúsculas), vista, periodo y, en
 * «Más filtros», cuentas, tipo, categorías, importe y orden. Arriba, los totales de lo filtrado; debajo, la lista por
 * días. Tocar un movimiento permite cambiar su categoría; «Exportar CSV» guarda exactamente lo que se ve.
 */
@Composable
fun PantallaBuscador(app: AppConjunta, alCerrar: () -> Unit, modifier: Modifier = Modifier) {
    BackHandler(onBack = alCerrar)
    val repo = app.buscador
    val hoy = AppConjunta.hoyMadridFecha()
    var filtro by remember { mutableStateOf(Filtro()) }
    var minimoTexto by remember { mutableStateOf("") }
    var maximoTexto by remember { mutableStateOf("") }
    var verFiltros by rememberSaveable { mutableStateOf(false) }
    var pidiendoFechas by remember { mutableStateOf(false) }
    var tocado by remember { mutableStateOf<Movimiento?>(null) }

    val (desde, hasta) = filtro.fechas(hoy)
    val flujo = remember(desde, hasta) { repo.movimientos(desde, hasta) }
    val leidos by flujo.collectAsStateWithLifecycle(null)
    val cuentas by repo.cuentas.collectAsStateWithLifecycle(emptyList())
    val cuentasPorId = remember(cuentas) { cuentas.associateBy { it.id } }
    val resultado = remember(leidos, cuentas, filtro) { leidos?.let { Buscador.filtrar(it, cuentas, filtro, hoy) } }
    val totales = remember(resultado) { Buscador.totales(resultado.orEmpty()) }
    val grupos = remember(resultado, filtro.orden) { Buscador.agrupar(resultado.orEmpty(), filtro.orden) }

    val exportar = rememberExportarCsv(app) { CsvMovimientos.generar(resultado.orEmpty()) { id -> cuentasPorId[id]?.let(::nombreCuenta) ?: id } }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = alCerrar) { Text(stringResource(R.string.buscador_cerrar)) }
            Text(
                stringResource(R.string.buscador_titulo),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { exportar("movimientos-$hoy.csv") }, enabled = !resultado.isNullOrEmpty()) {
                Text(stringResource(R.string.buscador_exportar))
            }
        }
        OutlinedTextField(
            value = filtro.texto,
            onValueChange = { filtro = filtro.copy(texto = it) },
            placeholder = { Text(stringResource(R.string.buscador_campo)) },
            singleLine = true,
            trailingIcon = if (filtro.texto.isNotEmpty()) {
                { TextButton(onClick = { filtro = filtro.copy(texto = "") }) { Text(stringResource(R.string.buscador_borrar_texto)) } }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { ChipsVista(app, filtro.vista) { filtro = filtro.copy(vista = it) } }
            item {
                ChipsPeriodo(filtro, alElegirPeriodo = { filtro = filtro.copy(periodo = it) }, alPedirFechas = { pidiendoFechas = true })
            }
            item {
                BotonesFiltros(filtro.filtrosExtra, verFiltros, alAlternar = { verFiltros = !verFiltros }) {
                    filtro = Filtro(vista = filtro.vista, periodo = filtro.periodo, desde = filtro.desde, hasta = filtro.hasta, orden = filtro.orden)
                    minimoTexto = ""
                    maximoTexto = ""
                }
            }
            if (verFiltros) {
                item {
                    MasFiltros(
                        filtro = filtro,
                        cuentas = cuentas.filter { filtro.vista.incluye(it.titular) },
                        minimoTexto = minimoTexto,
                        maximoTexto = maximoTexto,
                        alCambiar = { filtro = it },
                        alEscribirMinimo = {
                            minimoTexto = it
                            filtro = filtro.copy(minimo = Buscador.leerImporte(it))
                        },
                        alEscribirMaximo = {
                            maximoTexto = it
                            filtro = filtro.copy(maximo = Buscador.leerImporte(it))
                        },
                    )
                }
            }
            item { TarjetaTotales(totales) }
            when {
                resultado == null -> item { TextoSuave(stringResource(R.string.buscador_cargando)) }
                resultado.isEmpty() -> item { TextoSuave(stringResource(R.string.buscador_sin_resultados)) }
            }
            grupos.forEach { grupo ->
                item(key = "dia-${grupo.fecha}") { CabeceraGrupo(grupo.fecha, grupo.neto) }
                items(grupo.movimientos, key = { "${it.cuentaId}\u0000${it.id}" }) { m ->
                    FilaResultado(m, cuentasPorId[m.cuentaId], conFecha = grupo.fecha == null) { tocado = m }
                }
            }
        }
    }

    if (pidiendoFechas) {
        DialogoFechas(filtro.desde, filtro.hasta, alCerrar = { pidiendoFechas = false }) { d, h ->
            pidiendoFechas = false
            filtro = filtro.copy(periodo = Periodo.PERSONALIZADO, desde = d, hasta = h)
        }
    }

    tocado?.let { m ->
        DialogoCategoria(
            m = m,
            alCerrar = { tocado = null },
            alElegir = { categoria ->
                tocado = null
                app.ambito.launch {
                    app.movimientos.ponerManual(m.cuentaId, m.id, categoria)
                    app.alCambiarMovimientos()
                }
            },
            alVolverAAutomatica = if (m.origenCategoria == OrigenCategoria.MANUAL) {
                {
                    tocado = null
                    app.ambito.launch {
                        app.movimientos.quitarManual(m.cuentaId, m.id)
                        app.alCambiarMovimientos()
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun BotonesFiltros(activos: Int, abiertos: Boolean, alAlternar: () -> Unit, alQuitar: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = alAlternar) {
            Text(
                when {
                    abiertos -> stringResource(R.string.buscador_ocultar_filtros)
                    activos > 0 -> stringResource(R.string.buscador_filtros_activos, activos)
                    else -> stringResource(R.string.buscador_filtros)
                },
            )
        }
        Spacer(Modifier.weight(1f))
        if (activos > 0) TextButton(onClick = alQuitar) { Text(stringResource(R.string.buscador_quitar_filtros)) }
    }
}

/**
 * Pide dónde guardar el CSV (sin permisos: el usuario elige el archivo) y escribe lo que devuelva [generar] en ese
 * momento. Devuelve la función que abre el selector con un nombre de archivo propuesto.
 */
@Composable
private fun rememberExportarCsv(app: AppConjunta, generar: () -> String): (String) -> Unit {
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    val textoBien = stringResource(R.string.buscador_exportado)
    val textoMal = stringResource(R.string.buscador_no_exportado)
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val csv = generar()
        alcance.launch {
            val bien = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            Toast.makeText(context, if (bien) textoBien else textoMal, Toast.LENGTH_SHORT).show()
        }
    }
    return { nombre -> lanzador.launch(nombre) }
}

@Composable
private fun TextoSuave(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
