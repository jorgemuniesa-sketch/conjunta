package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import kotlinx.coroutines.launch
import java.time.YearMonth

/** Lo que se está editando en el diálogo: la categoría (null = gasto total) y su límite actual, si lo tiene. */
private data class Edicion(val categoria: Categoria?, val actual: Dinero?)

/**
 * Crear, cambiar y quitar presupuestos mensuales por vista y categoría. Un cambio vale desde el mes actual (hora de
 * Madrid); los meses anteriores conservan el límite que tenían.
 */
@Composable
fun EditorPresupuestos(app: AppConjunta, modifier: Modifier = Modifier) {
    val repo = app.presupuestos
    val mes = remember { YearMonth.from(AppConjunta.hoyMadridFecha()) }
    // La vista es la de toda la app: quien mira los presupuestos de «Total» edita los de «Total», y la que se elija
    // aquí es también la de Inicio y Movimientos.
    val vista = vistaElegida(app)
    val flujo = remember(repo, vista, mes) { repo.vigentes(vista, mes) }
    val vigentes by flujo.collectAsStateWithLifecycle(emptyList())
    var editando by remember { mutableStateOf<Edicion?>(null) }
    val ambito = rememberCoroutineScope()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.presupuestos_titulo), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.presupuestos_editor_ayuda),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Vista.entries.forEach { v ->
                FilterChip(selected = vista == v, onClick = { app.preferencias.elegirVista(v) }, label = { Text(nombreVista(app, v)) })
            }
        }
        val porCategoria = vigentes.associateBy { it.categoria }
        val sumaCategorias = Presupuestos.sumaPorCategorias(vigentes)
        if (sumaCategorias.centimos > 0) {
            Text(
                stringResource(R.string.presupuestos_suma_categorias, sumaCategorias.formatear()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        (listOf<Categoria?>(null) + Presupuestos.CATEGORIAS_DE_GASTO).forEach { categoria ->
            FilaPresupuesto(categoria, porCategoria[categoria]) {
                editando = Edicion(categoria, porCategoria[categoria]?.importe)
            }
            HorizontalDivider()
        }
    }

    editando?.let { e ->
        DialogoPresupuesto(
            edicion = e,
            alGuardar = { importe ->
                ambito.launch { repo.guardar(vista, e.categoria, importe, mes) }
                editando = null
            },
            alQuitar = {
                ambito.launch { repo.borrar(vista, e.categoria) }
                editando = null
            },
            alCerrar = { editando = null },
        )
    }
}

@Composable
private fun FilaPresupuesto(categoria: Categoria?, presupuesto: Presupuesto?, alPulsar: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(nombreCategoria(categoria), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            presupuesto?.let { stringResource(R.string.presupuestos_al_mes, it.importe.formatear()) }
                ?: stringResource(R.string.presupuestos_sin_limite),
            style = MaterialTheme.typography.bodyMedium,
            color = if (presupuesto == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun DialogoPresupuesto(edicion: Edicion, alGuardar: (Dinero) -> Unit, alQuitar: () -> Unit, alCerrar: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf(edicion.actual?.let(RepositorioPresupuestos::textoImporte) ?: "") }
    val importe = RepositorioPresupuestos.leerImporte(texto)
    val error = texto.isNotBlank() && importe == null
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.presupuestos_dialogo_titulo, nombreCategoria(edicion.categoria))) },
        text = {
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it.take(13) },
                label = { Text(stringResource(R.string.presupuestos_importe)) },
                singleLine = true,
                isError = error,
                supportingText = if (error) {
                    { Text(stringResource(R.string.presupuestos_importe_no_valido)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { importe?.let(alGuardar) }, enabled = importe != null) {
                Text(stringResource(R.string.presupuestos_guardar))
            }
        },
        dismissButton = {
            Row {
                if (edicion.actual != null) {
                    TextButton(onClick = alQuitar) { Text(stringResource(R.string.presupuestos_quitar)) }
                }
                TextButton(onClick = alCerrar) { Text(stringResource(R.string.presupuestos_cancelar)) }
            }
        },
    )
}

@Composable
private fun nombreVista(app: AppConjunta, vista: Vista): String = when (vista) {
    Vista.P1 -> app.preferencias.nombre(Persona.P1)
    Vista.P2 -> app.preferencias.nombre(Persona.P2)
    Vista.CONJUNTA -> stringResource(R.string.presupuestos_vista_conjunta)
    Vista.TOTAL -> stringResource(R.string.presupuestos_vista_total)
}
