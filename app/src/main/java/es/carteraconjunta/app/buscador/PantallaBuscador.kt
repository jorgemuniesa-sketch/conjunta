package es.carteraconjunta.app.buscador

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.AvisoLote
import es.carteraconjunta.app.movimientos.ConDetalle
import es.carteraconjunta.app.movimientos.Lote
import es.carteraconjunta.app.movimientos.notas
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.core.busqueda.Buscador
import es.carteraconjunta.core.busqueda.CsvMovimientos
import es.carteraconjunta.core.busqueda.Filtro
import es.carteraconjunta.core.busqueda.Periodo
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.IdMovimiento
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo leído de la base de datos para un periodo (null = sin límite por ese lado), con las notas y las etiquetas. */
private class Leido(
    val desde: LocalDate?,
    val hasta: LocalDate?,
    val movimientos: List<Movimiento>,
    val cuentas: List<Cuenta>,
    val anotaciones: Anotaciones,
)

/**
 * Buscador de movimientos: texto (concepto, contraparte, importe, nota o etiqueta, sin tildes ni mayúsculas), vista,
 * periodo y, en «Más filtros», cuentas, etiquetas, tipo, categorías, importe y orden. Arriba, los totales de lo
 * filtrado, con el botón para poner una etiqueta a todo lo filtrado a la vez (con confirmación y la opción de
 * deshacerlo); debajo, la lista por días. Tocar un movimiento abre su detalle, el mismo que en la lista del mes, desde
 * el que se cambia su categoría, su nota y sus etiquetas o se crea una regla con su comercio; «Exportar CSV» guarda
 * exactamente lo que se ve, con la nota y las etiquetas.
 *
 * La vista es la de toda la app. El resto del filtro es de esta pantalla y se conserva al girar el móvil, al ir a
 * otra pestaña y volver y mientras se crea una regla. Al escribir se espera un momento desde la última tecla antes de
 * buscar. [volverA] es el nombre de la pantalla a la que se vuelve («Movimientos» si no se dice) e [inicial], el
 * filtro con el que se abre (por ejemplo, el de una etiqueta).
 */
@Composable
fun PantallaBuscador(
    app: AppConjunta,
    alCerrar: () -> Unit,
    modifier: Modifier = Modifier,
    volverA: String? = null,
    inicial: Filtro? = null,
) {
    val vuelta = volverA ?: stringResource(R.string.buscador_volver)
    ConDetalle(app, stringResource(R.string.buscador_titulo), modifier) { alTocar -> Buscador(app, alCerrar, vuelta, inicial, modifier, alTocar) }
}

@Composable
private fun Buscador(
    app: AppConjunta,
    alCerrar: () -> Unit,
    volverA: String,
    inicial: Filtro?,
    modifier: Modifier,
    alTocar: (Movimiento) -> Unit,
) {
    BackHandler(onBack = alCerrar)
    val repo = app.buscador
    val notas = app.notas
    val hoy = AppConjunta.hoyMadridFecha()
    val vista = vistaElegida(app)
    // En todas las fechas: lo del mes ya está en la lista de la que se viene, y lo que se busca suele ser de antes.
    var elegido by rememberSaveable(stateSaver = GuardaFiltro) { mutableStateOf(inicial ?: Filtro(periodo = Periodo.TODO)) }
    val filtro = elegido.copy(vista = vista)
    var minimoTexto by rememberSaveable { mutableStateOf("") }
    var maximoTexto by rememberSaveable { mutableStateOf("") }
    var verFiltros by rememberSaveable { mutableStateOf(false) }
    var pidiendoFechas by rememberSaveable { mutableStateOf(false) }
    var etiquetando by rememberSaveable { mutableStateOf(false) }
    // Lo último que se ha etiquetado (o quitado) a la vez, para poder deshacerlo.
    var etiquetado by remember { mutableStateOf<Lote?>(null) }

    val (desde, hasta) = filtro.fechas(hoy)
    // Lo leído lleva el periodo para el que se leyó: al cambiar de periodo no se busca en lo del anterior.
    val flujo = remember(repo, notas, desde, hasta) {
        combine(repo.movimientos(desde, hasta), repo.cuentas, notas.anotaciones) { movimientos, cuentas, anotaciones ->
            Leido(desde, hasta, movimientos, cuentas, anotaciones)
        }
    }
    val leido by flujo.collectAsStateWithLifecycle(null)
    val cuentas = leido?.cuentas.orEmpty()
    val calculo = LocalCalculo.current
    // La búsqueda se hace fuera del hilo de la pantalla. null mientras llega la primera, que no es lo mismo que «ningún
    // movimiento». Cada cambio del filtro o de lo leído cancela la que estuviera en marcha: una antigua nunca pisa a
    // una nueva, y mientras llega la nueva se sigue viendo la que había.
    val busqueda by produceState<Busqueda?>(null, leido, filtro, hoy, calculo) {
        val datos = leido ?: return@produceState
        if (datos.desde != desde || datos.hasta != hasta) return@produceState
        val anterior = value
        // Al escribir no se busca con cada tecla: se espera a que pasen unos 250 ms sin ninguna otra.
        if (anterior != null && filtro.texto.isNotBlank() && filtro.texto != anterior.filtro.texto) delay(ESPERA_AL_ESCRIBIR_MS)
        value = withContext(calculo) { buscar(datos.movimientos, datos.cuentas, filtro, hoy, datos.anotaciones) }
    }

    // Una cuenta elegida que no es de la vista no sale entre los filtros y dejaría la lista vacía sin que se vea por
    // qué (la vista se puede cambiar aquí o en otra pestaña): deja de filtrar.
    LaunchedEffect(vista, cuentas) {
        if (cuentas.isEmpty()) return@LaunchedEffect
        val deLaVista = cuentas.filter { vista.incluye(it.titular) }.mapTo(HashSet()) { it.id }
        if (!deLaVista.containsAll(elegido.cuentas)) {
            elegido = elegido.copy(cuentas = elegido.cuentas.filterTo(HashSet()) { it in deLaVista })
        }
    }

    val exportar = rememberExportarCsv(app) {
        // Si la pantalla se acaba de volver a crear (el selector de archivos estaba encima), se espera a la búsqueda.
        val ultima = snapshotFlow { busqueda }.filterNotNull().first()
        CsvMovimientos.generar(ultima.resultado, ultima.anotaciones) { id -> ultima.cuentasPorId[id]?.let(::nombreCuenta) ?: id }
    }

    val hecha = busqueda
    val foco = LocalFocusManager.current
    Box(modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Espacio.margen)) {
            CabeceraInterior(volverA, alCerrar, stringResource(R.string.buscador_titulo)) {
                val exportarCsv = stringResource(R.string.buscador_exportar)
                IconButton(
                    { exportar("movimientos-$hoy.csv") },
                    Modifier.offset(x = 12.dp).semantics { text = AnnotatedString(exportarCsv) },
                    enabled = hecha != null && hecha.resultado.isNotEmpty(),
                ) { Icon(painterResource(R.drawable.ic_archivo), contentDescription = null, modifier = Modifier.size(24.dp)) }
            }
            CampoBusqueda(
                texto = filtro.texto,
                // Abierto para buscar, listo para escribir; desde una etiqueta ya enseña lo suyo.
                enfocar = inicial == null,
                alEscribir = { elegido = elegido.copy(texto = it) },
                alBuscar = { foco.clearFocus() },
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.m, bottom = Espacio.xl),
        ) {
            item(key = "vista") {
                SelectorVista(filtro.vista, nombresVista { app.preferencias.nombre(it) }, { app.preferencias.elegirVista(it) }, Modifier.padding(bottom = Espacio.m))
            }
            item(key = "periodo") {
                ChipsPeriodo(filtro, alElegirPeriodo = { elegido = elegido.copy(periodo = it) }, alPedirFechas = { pidiendoFechas = true })
            }
            item(key = "botones-filtros") {
                BotonesFiltros(filtro.filtrosExtra, verFiltros, alAlternar = { verFiltros = !verFiltros }) {
                    elegido = Filtro(texto = elegido.texto, periodo = elegido.periodo, desde = elegido.desde, hasta = elegido.hasta, orden = elegido.orden)
                    minimoTexto = ""
                    maximoTexto = ""
                }
            }
            // Las etiquetas elegidas se ven siempre, también con los filtros cerrados (al llegar desde una etiqueta): así
            // se ve por qué sale lo que sale, y se quitan con un toque.
            if (!verFiltros && filtro.etiquetas.isNotEmpty()) {
                item(key = "etiquetas-elegidas") {
                    EtiquetasElegidas(filtro, leido?.anotaciones) { elegido = elegido.copy(etiquetas = elegido.etiquetas - it) }
                }
            }
            if (verFiltros) {
                item(key = "mas-filtros") {
                    MasFiltros(
                        filtro = filtro,
                        cuentas = cuentas.filter { filtro.vista.incluye(it.titular) },
                        etiquetas = leido?.anotaciones?.etiquetas.orEmpty(),
                        minimoTexto = minimoTexto,
                        maximoTexto = maximoTexto,
                        alCambiar = { elegido = it },
                        alEscribirMinimo = {
                            minimoTexto = it
                            elegido = elegido.copy(minimo = Buscador.leerImporte(it))
                        },
                        alEscribirMaximo = {
                            maximoTexto = it
                            elegido = elegido.copy(maximo = Buscador.leerImporte(it))
                        },
                    )
                }
            }
            if (hecha == null) {
                item(key = "cargando") { Cargando(Modifier.padding(top = Espacio.s)) }
            } else {
                // Sin nada, lo dice el aviso de debajo: ni ceros ni «0 movimientos».
                if (hecha.resultado.isNotEmpty()) item(key = "totales") {
                    TarjetaTotales(
                        hecha.totales,
                        alEtiquetar = { etiquetando = true },
                        modifier = Modifier.padding(top = Espacio.l),
                    )
                }
                if (hecha.resultado.isEmpty()) {
                    item(key = "sin-resultados") {
                        EstadoVacio(
                            stringResource(R.string.buscador_sin_resultados),
                            stringResource(R.string.buscador_sin_resultados_ayuda),
                            compacto = true,
                            modifier = Modifier.padding(top = Espacio.l),
                            accion = if (filtro.periodo == Periodo.TODO) {
                                null
                            } else {
                                stringResource(R.string.buscador_en_todas_las_fechas) to { elegido = elegido.copy(periodo = Periodo.TODO) }
                            },
                        )
                    }
                }
                hecha.grupos.forEach { grupo ->
                    val fecha = grupo.fecha
                    item(key = "dia-$fecha", contentType = "cabecera") {
                        // De un solo movimiento ya lo dice su fila.
                        CabeceraGrupo(fecha, fecha?.let { hecha.netos[it] }?.takeIf { grupo.movimientos.size > 1 }, Modifier.padding(top = Espacio.m))
                    }
                    val cuantos = grupo.movimientos.size
                    itemsIndexed(grupo.movimientos, key = { _, m -> "${m.cuentaId}\u0000${m.id}" }, contentType = { _, _ -> "fila" }) { i, m ->
                        FilaResultado(m, hecha.cuentasPorId[m.cuentaId], hecha.anotaciones.de(m), conFecha = fecha == null, primera = i == 0, ultima = i == cuantos - 1) {
                            alTocar(m)
                        }
                    }
                }
                // Que el aviso de deshacer no tape el último resultado.
                if (etiquetado != null) item(key = "hueco-aviso") { Spacer(Modifier.height(Espacio.xxl * 2)) }
            }
        }
    }
        etiquetado?.let { lote ->
            AvisoLote(
                lote = lote,
                alDeshacer = {
                    etiquetado = null
                    app.ambito.launch { notas.deshacer(lote) }
                },
                alCerrar = { etiquetado = null },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (pidiendoFechas) {
        DialogoFechas(filtro.desde, filtro.hasta, alCerrar = { pidiendoFechas = false }) { d, h ->
            pidiendoFechas = false
            elegido = elegido.copy(periodo = Periodo.PERSONALIZADO, desde = d, hasta = h)
        }
    }

    val aEtiquetar = hecha?.takeIf { etiquetando && it.resultado.isNotEmpty() }
    if (aEtiquetar != null) {
        val ids = remember(aEtiquetar) { aEtiquetar.resultado.map(IdMovimiento::de) }
        val puestas = remember(aEtiquetar) { puestasEn(aEtiquetar.resultado, aEtiquetar.anotaciones) }
        // Poner o quitar cierra la hoja; lo hecho sale abajo, con «Deshacer».
        fun hacer(cambio: suspend () -> Lote?) {
            etiquetando = false
            app.ambito.launch {
                val lote = cambio()
                withContext(Dispatchers.Main) { etiquetado = lote }
            }
        }
        HojaEtiquetarLote(
            cantidad = ids.size,
            puestas = puestas,
            anotaciones = aEtiquetar.anotaciones,
            alPoner = { etiqueta -> hacer { notas.etiquetarEnLote(ids, etiqueta) } },
            alQuitar = { clave -> hacer { notas.quitarEnLote(ids, clave) } },
            alCerrar = { etiquetando = false },
        )
    }
}

/** Lo que se espera desde la última tecla antes de buscar. */
private const val ESPERA_AL_ESCRIBIR_MS = 250L

/** Guarda el filtro del buscador entre recreaciones de la pantalla. */
internal val GuardaFiltro: Saver<Filtro, Any> = listSaver<Filtro, String>(
    save = { filtroATextos(it) },
    restore = { filtroDeTextos(it) },
)

@Composable
private fun BotonesFiltros(activos: Int, abiertos: Boolean, alAlternar: () -> Unit, alQuitar: () -> Unit) {
    Row(Modifier.fillMaxWidth().offset(x = -Espacio.s), verticalAlignment = Alignment.CenterVertically) {
        BotonTexto(onClick = alAlternar, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_ajustes), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Espacio.s))
            Text(
                when {
                    abiertos -> stringResource(R.string.buscador_ocultar_filtros)
                    activos > 0 -> stringResource(R.string.buscador_filtros_activos, activos)
                    else -> stringResource(R.string.buscador_filtros)
                },
            )
        }
        Spacer(Modifier.weight(1f))
        if (activos > 0) {
            BotonTexto(onClick = alQuitar, modifier = Modifier.heightIn(min = 48.dp).offset(x = Espacio.s * 2)) {
                Text(stringResource(R.string.buscador_quitar_filtros))
            }
        }
    }
}

/**
 * Pide dónde guardar el CSV (sin permisos: el usuario elige el archivo) y escribe lo que devuelva [generar] en ese
 * momento. El CSV se monta y se escribe fuera del hilo de la pantalla. Devuelve la función que abre el selector con un
 * nombre de archivo propuesto.
 */
@Composable
private fun rememberExportarCsv(app: AppConjunta, generar: suspend () -> String): (String) -> Unit {
    val context = LocalContext.current
    val alcance = rememberCoroutineScope()
    val calculo = LocalCalculo.current
    val textoBien = stringResource(R.string.buscador_exportado)
    val textoMal = stringResource(R.string.buscador_no_exportado)
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        alcance.launch {
            val csv = withContext(calculo) { generar() }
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

/**
 * El campo de búsqueda: una lupa delante, el texto y, si hay algo escrito, «Borrar». Con la superficie de las tarjetas
 * y un borde fino, que toma el color de la vista al escribir.
 */
@Composable
private fun CampoBusqueda(texto: String, enfocar: Boolean, alEscribir: (String) -> Unit, alBuscar: () -> Unit) {
    val foco = remember { FocusRequester() }
    // Solo al abrirlo: al volver de una regla o girar el móvil, el teclado no salta otra vez.
    var enfocado by rememberSaveable { mutableStateOf(!enfocar) }
    LaunchedEffect(Unit) {
        if (!enfocado) {
            enfocado = true
            foco.requestFocus()
        }
    }
    OutlinedTextField(
        value = texto,
        onValueChange = alEscribir,
        placeholder = { Text(stringResource(R.string.buscador_campo), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_buscar), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        },
        singleLine = true,
        trailingIcon = if (texto.isNotEmpty()) {
            { BotonTexto(onClick = { alEscribir("") }) { Text(stringResource(R.string.buscador_borrar_texto)) } }
        } else {
            null
        },
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = colorTarjeta(),
            focusedContainerColor = colorTarjeta(),
            unfocusedBorderColor = Conjunta.colores.trazo,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // La búsqueda ya se hace sola al escribir: la tecla de buscar del teclado lo cierra para dejar ver la lista.
        keyboardActions = KeyboardActions(onSearch = { alBuscar() }),
        modifier = Modifier.fillMaxWidth().focusRequester(foco),
    )
}
