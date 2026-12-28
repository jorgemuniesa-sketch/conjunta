package es.carteraconjunta.app.movimientos



import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.HojaInferior
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import es.carteraconjunta.app.ui.componentes.DialogoConfirmar
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.ReglaCategoria
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import es.carteraconjunta.app.ui.componentes.BotonContorno

/**
 * Palabras clave por categoría: se añaden y se borran (con marca), y cada cambio recategoriza. Debajo de las categorías
 * de siempre salen, solo si tienen alguna palabra, las que se añaden al crear una regla desde un comercio: inversión,
 * traspaso y los comercios que se dejaron en otros gastos u otros ingresos desde «Por revisar». Arriba se busca una palabra o
 * una categoría: son centenares y sin eso había que recorrerlas todas.
 */
@Composable
internal fun EditorPalabras(app: AppConjunta, modifier: Modifier, alVolver: () -> Unit) {
    val repo = app.movimientos
    // null mientras llegan de Room: entonces se dice que se está cargando, nunca «Sin palabras clave».
    val leidas by repo.reglas.collectAsStateWithLifecycle(null)
    val reglas = leidas.orEmpty()
    val porCategoria = remember(reglas) { reglas.groupBy { it.categoria } }
    val categorias = remember(porCategoria) {
        RepositorioMovimientos.CATEGORIAS_CON_PALABRAS +
            Categoria.entries.filter { it !in RepositorioMovimientos.CATEGORIAS_CON_PALABRAS && it in porCategoria }
    }
    var buscado by rememberSaveable { mutableStateOf("") }
    val loBuscado = Texto.normalizar(buscado)
    // Lo que se ve: con algo escrito, las categorías que se llaman así (con todas sus palabras) y las que tienen una que lo lleva.
    val aLaVistaPorCategoria = remember(porCategoria, categorias, loBuscado) {
        categorias.mapNotNull { categoria ->
            val suyas = porCategoria[categoria].orEmpty()
            when {
                loBuscado.isEmpty() || loBuscado in Texto.normalizar(categoria.nombre) -> categoria to suyas
                else -> suyas.filter { loBuscado in Texto.normalizar(it.palabra) }.takeIf { it.isNotEmpty() }?.let { categoria to it }
            }
        }
    }
    val foco = LocalFocusManager.current
    var anadirEn by remember { mutableStateOf<Categoria?>(null) }
    // Las categorías con todas sus palabras de fábrica a la vista.
    var abiertas by rememberSaveable { mutableStateOf(setOf<String>()) }
    var borrando by remember { mutableStateOf<ReglaCategoria?>(null) }
    // Las palabras que encajan con cualquier transferencia y ya sobran: las reglas por cuenta hacen lo que hacían.
    val sobran by produceState(emptySet<String>(), leidas) {
        value = if (leidas == null) emptySet() else withContext(Dispatchers.IO) { repo.palabrasQueSobran() }
    }
    // La que se acaba de quitar con «Quitar la palabra», para «Deshacer».
    var quitada by remember { mutableStateOf<ReglaCategoria?>(null) }

    Column(modifier.fillMaxSize()) {
    CabeceraInterior(stringResource(R.string.movimientos_volver), alVolver, stringResource(R.string.movimientos_palabras_clave), Modifier.padding(horizontal = Espacio.margen))
    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.xl),
    ) {
        item(key = "arriba") {
            Column {
                TextoSuave(stringResource(R.string.movimientos_palabras_ayuda))
                AyudaPlegada(stringResource(R.string.movimientos_palabras_como_texto), etiqueta = stringResource(R.string.movimientos_palabras_como))
                OutlinedTextField(
                    value = buscado,
                    onValueChange = { buscado = it.take(RepositorioMovimientos.LARGO_MAXIMO) },
                    placeholder = { Text(stringResource(R.string.movimientos_palabras_buscar), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_buscar), contentDescription = null, modifier = Modifier.size(20.dp)) },
                    trailingIcon = if (buscado.isEmpty()) null else { { BotonTexto({ buscado = "" }) { Text(stringResource(R.string.buscador_borrar_texto)) } } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().padding(top = Espacio.s),
                )
            }
        }
        if (leidas == null) item(key = "cargando") { Cargando() }
        if (leidas != null && aLaVistaPorCategoria.isEmpty()) {
            item(key = "ninguna") { TextoSuave(stringResource(R.string.movimientos_palabras_ninguna, buscado.trim())) }
        }
        if (leidas != null) items(aLaVistaPorCategoria, key = { it.first.id }) { (categoria, suyas) ->
            // Primero las vuestras (también las aprendidas de un cambio a mano) y después las de fábrica, que son muchas:
            // se ven unas pocas y el resto al pedirlo.
            val (deFabricaSinOrden, vuestras) = suyas.sortedBy { it.palabra }.partition(ReglasIniciales::esInicial)
            // Las de fábrica, en el orden de la tabla: delante, las más corrientes (mercadona, carrefour, lidl…).
            val deFabrica = deFabricaSinOrden.sortedBy { ORDEN_DE_FABRICA[it.id] ?: Int.MAX_VALUE }
            val palabras = vuestras + deFabrica
            // Buscando, lo que coincide se ve entero.
            val abierta = loBuscado.isNotEmpty() || categoria.id in abiertas
            val aLaVista = vuestras + if (abierta) deFabrica else deFabrica.take(DE_FABRICA_A_LA_VISTA)
            val ocultas = palabras.size - aLaVista.size
            val borrarPalabra = stringResource(R.string.movimientos_palabra_borrar_accion)
            Tarjeta(separacion = Espacio.m) {
                CabeceraSeccion(categoria.nombre, accion = { AccionCabecera(stringResource(R.string.anadir), R.drawable.ic_anadir) { anadirEn = categoria } })
                if (palabras.isEmpty()) TextoSuave(stringResource(R.string.movimientos_sin_palabras))
                if (categoria == Categoria.OTROS_GASTOS || categoria == Categoria.OTROS_INGRESOS) {
                    TextoSuave(stringResource(R.string.movimientos_palabras_dejadas))
                }
                // Las vuestras que encajan con cualquier transferencia («transferencia interna»), en ciruela y con su aviso.
                val genericas = vuestras.filter(Categorizador::encajaConCualquierTransferencia)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    aLaVista.forEach { regla ->
                        val vuestra = regla in vuestras
                        val generica = regla in genericas
                        AssistChip(
                            onClick = { borrando = regla },
                            label = { Text(palabraVisible(regla.palabra)) },
                            // Lo dice a quien no ve la frase de arriba: tocarla la borra (preguntando antes).
                            modifier = Modifier.semantics { onClick(label = borrarPalabra, action = null) },
                            shape = MaterialTheme.shapes.small,
                            // Las vuestras, resaltadas: se ven de un vistazo entre las de fábrica.
                            leadingIcon = if (generica) {
                                { Icon(painterResource(R.drawable.ic_info), contentDescription = null, tint = Conjunta.colores.atencion, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                            colors = if (generica) {
                                AssistChipDefaults.assistChipColors(containerColor = Conjunta.colores.atencionSuave, labelColor = MaterialTheme.colorScheme.onSurface)
                            } else if (vuestra) {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    labelColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            } else {
                                AssistChipDefaults.assistChipColors(containerColor = colorTarjeta())
                            },
                            border = when {
                                generica -> AssistChipDefaults.assistChipBorder(enabled = true, borderColor = Conjunta.colores.atencion)
                                vuestra -> null
                                else -> AssistChipDefaults.assistChipBorder(enabled = true, borderColor = MaterialTheme.colorScheme.outlineVariant)
                            },
                        )
                    }
                }
                genericas.forEach { regla ->
                    if (regla.id in sobran) {
                        // Ya no hace nada: las reglas por cuenta se llevan lo suyo. Se ofrece quitarla, con «Deshacer».
                        Text(
                            stringResource(R.string.movimientos_palabra_sobra, regla.palabra),
                            style = MaterialTheme.typography.bodySmall,
                            color = Conjunta.colores.atencion,
                        )
                        BotonContorno(
                            onClick = {
                                quitada = regla
                                app.ambito.launch {
                                    repo.borrarRegla(regla.id)
                                    app.alCambiarMovimientos()
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.movimientos_palabra_quitar))
                        }
                    } else {
                        Text(
                            stringResource(R.string.movimientos_palabra_generica_editor, regla.palabra),
                            style = MaterialTheme.typography.bodySmall,
                            color = Conjunta.colores.atencion,
                        )
                    }
                }
                quitada?.takeIf { it.categoria == categoria }?.let { regla ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.movimientos_palabra_quitada, regla.palabra),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        BotonTexto(
                            onClick = {
                                quitada = null
                                app.ambito.launch {
                                    repo.restaurarRegla(regla.id)
                                    app.alCambiarMovimientos()
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.movimientos_deshacer))
                        }
                    }
                }
                if (loBuscado.isEmpty() && (ocultas > 0 || abierta && deFabrica.size > DE_FABRICA_A_LA_VISTA)) {
                    // El texto empieza donde las palabras: el relleno del botón queda por fuera.
                    BotonTexto(
                        onClick = { abiertas = if (abierta) abiertas - categoria.id else abiertas + categoria.id },
                        modifier = Modifier.offset(x = -Espacio.s).heightIn(min = 48.dp),
                    ) {
                        Text(
                            if (abierta) {
                                stringResource(R.string.movimientos_palabras_menos)
                            } else {
                                pluralStringResource(R.plurals.movimientos_palabras_mas, ocultas, ocultas)
                            },
                        )
                    }
                }
            }
        }
    }

    }

    anadirEn?.let { categoria ->
        DialogoPalabra(
            app = app,
            categoria = categoria,
            alCerrar = { anadirEn = null },
        )
    }

    borrando?.let { regla ->
        val haptico = LocalHapticFeedback.current
        DialogoConfirmar(
            titulo = stringResource(R.string.movimientos_borrar_palabra, palabraVisible(regla.palabra), regla.categoria.nombre),
            texto = stringResource(R.string.movimientos_borrar_palabra_texto),
            confirmar = stringResource(R.string.borrar),
            alConfirmar = {
                haptico.performHapticFeedback(HapticFeedbackType.Confirm)
                borrando = null
                app.ambito.launch {
                    repo.borrarRegla(regla.id)
                    app.alCambiarMovimientos()
                }
            },
            cancelar = stringResource(R.string.cancelar),
            alCancelar = { borrando = null },
            destructivo = true,
        )
    }
}

/**
 * Una palabra clave como se enseña: tal cual, salvo la de una regla por cuenta (un IBAN junto), que se dice como la cuenta:
 * «Cuenta ···4444».
 */
@Composable
internal fun palabraVisible(palabra: String): String {
    val normal = Texto.normalizar(palabra)
    return if (Categorizador.esPalabraDeCuenta(normal)) {
        stringResource(R.string.movimientos_palabra_cuenta, Categorizador.finalDeCuenta(normal))
    } else {
        palabra
    }
}

/** Cuántas palabras de fábrica de cada categoría se ven sin pedirlas. */
private const val DE_FABRICA_A_LA_VISTA = 12

/** El sitio de cada palabra de fábrica en su tabla, por su id. */
private val ORDEN_DE_FABRICA: Map<String, Int> = ReglasIniciales.reglas.withIndex().associate { (i, regla) -> regla.id to i }

@Composable
private fun DialogoPalabra(app: AppConjunta, categoria: Categoria, alCerrar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val alcance = rememberCoroutineScope()
    val textoVacia = stringResource(R.string.movimientos_palabra_vacia)
    val textoYaEsta = stringResource(R.string.movimientos_palabra_ya_esta)

    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    fun guardar() {
        alcance.launch {
            when (val r = app.movimientos.anadirPalabra(categoria, texto)) {
                ResultadoPalabra.Anadida -> {
                    alCerrar()
                    app.ambito.launch { app.alCambiarMovimientos() }
                }
                ResultadoPalabra.Vacia -> error = textoVacia
                ResultadoPalabra.YaEsta -> error = textoYaEsta
                is ResultadoPalabra.EnOtra ->
                    error = app.getString(R.string.movimientos_palabra_en_otra, r.categoria.nombre)
            }
        }
    }
    HojaInferior(alCerrar = alCerrar, titulo = stringResource(R.string.movimientos_nueva_palabra, categoria.nombre)) {
        OutlinedTextField(
            value = texto,
            onValueChange = { texto = it.take(RepositorioMovimientos.LARGO_MAXIMO); error = null },
            label = { Text(stringResource(R.string.movimientos_palabra)) },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { guardar() }),
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )
        Boton(onClick = { guardar() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.guardar))
        }
        BotonTexto(onClick = alCerrar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.cancelar)) }
    }
}
