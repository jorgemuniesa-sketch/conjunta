package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.ReglaCategoria
import kotlinx.coroutines.launch

/** Palabras clave por categoría: se añaden y se borran (con marca), y cada cambio recategoriza. */
@Composable
internal fun EditorPalabras(app: AppConjunta, modifier: Modifier, alVolver: () -> Unit) {
    val repo = app.movimientos
    val reglas by repo.reglas.collectAsStateWithLifecycle(emptyList())
    val porCategoria = remember(reglas) { reglas.groupBy { it.categoria } }
    var anadirEn by remember { mutableStateOf<Categoria?>(null) }
    var borrando by remember { mutableStateOf<ReglaCategoria?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = alVolver) {
                    Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.movimientos_volver), Modifier.padding(start = Espacio.xs))
                }
                TextoSuave(stringResource(R.string.movimientos_palabras_ayuda))
            }
        }
        items(RepositorioMovimientos.CATEGORIAS_CON_PALABRAS, key = { it.id }) { categoria ->
            val palabras = porCategoria[categoria].orEmpty().sortedBy { it.palabra }
            Tarjeta(relleno = Espacio.m, separacion = Espacio.s) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconoCategoria(categoria, tamano = 36.dp)
                    Text(
                        categoria.nombre,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f).padding(start = Espacio.m),
                    )
                    TextButton(onClick = { anadirEn = categoria }) {
                        Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.anadir), Modifier.padding(start = Espacio.xs))
                    }
                }
                if (palabras.isEmpty()) TextoSuave(stringResource(R.string.movimientos_sin_palabras))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    palabras.forEach { regla ->
                        AssistChip(onClick = { borrando = regla }, label = { Text(regla.palabra) }, shape = CircleShape)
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
        AlertDialog(
            onDismissRequest = { borrando = null },
            title = { Text(stringResource(R.string.movimientos_borrar_palabra, regla.palabra, regla.categoria.nombre)) },
            text = { Text(stringResource(R.string.movimientos_borrar_palabra_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    borrando = null
                    app.ambito.launch {
                        repo.borrarRegla(regla.id)
                        app.alCambiarMovimientos()
                    }
                }) { Text(stringResource(R.string.borrar)) }
            },
            dismissButton = { TextButton(onClick = { borrando = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

@Composable
private fun DialogoPalabra(app: AppConjunta, categoria: Categoria, alCerrar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val alcance = rememberCoroutineScope()
    val textoVacia = stringResource(R.string.movimientos_palabra_vacia)
    val textoYaEsta = stringResource(R.string.movimientos_palabra_ya_esta)

    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.movimientos_nueva_palabra, categoria.nombre)) },
        text = {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it.take(RepositorioMovimientos.LARGO_MAXIMO); error = null },
                label = { Text(stringResource(R.string.movimientos_palabra)) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = {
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
            }) { Text(stringResource(R.string.guardar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}

/** Elegir la categoría de un movimiento a mano, o devolverlo a la automática si ya era manual. */
@Composable
internal fun DialogoCategoria(
    movimiento: Movimiento,
    alCerrar: () -> Unit,
    alElegir: (Categoria) -> Unit,
    alVolverAAutomatica: (() -> Unit)?,
) {
    val marcada = movimiento.categoria
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.movimientos_elegir_categoria)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "${conceptoDe(movimiento)} · ${Fechas.corta(movimiento.fecha)} · ${conSigno(movimiento.importe)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Categoria.entries.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = c == marcada, onClick = { alElegir(c) }, role = Role.RadioButton)
                            .heightIn(min = 48.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = c == marcada, onClick = null)
                        IconoCategoria(c, Modifier.padding(start = Espacio.m), tamano = 28.dp)
                        Text(c.nombre, modifier = Modifier.padding(start = Espacio.m))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
        dismissButton = alVolverAAutomatica?.let { volver ->
            { TextButton(onClick = volver) { Text(stringResource(R.string.movimientos_volver_automatica)) } }
        },
    )
}
