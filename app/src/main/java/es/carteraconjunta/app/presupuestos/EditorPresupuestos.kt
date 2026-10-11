package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import kotlinx.coroutines.launch
import java.time.YearMonth

/**
 * Lo que se está editando en el diálogo: la categoría (null = gasto total o, con [diaADia], el gasto del día a día) y
 * su límite actual, si lo tiene.
 */
private data class Edicion(val categoria: Categoria?, val actual: Dinero?, val diaADia: Boolean = false)

/** Una fila del editor: el gasto total, el del día a día o una categoría. */
private data class Fila(val categoria: Categoria?, val diaADia: Boolean = false)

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
    val revisarHogar by remember(app, vista) { app.ajustesCompartidos.valor(Reparaciones.AJUSTE_HOGAR_REVISAR + RepositorioPresupuestos.scope(vista)) }
        .collectAsStateWithLifecycle(null)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.presupuestos_titulo), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.presupuestos_editor_ayuda),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SelectorVista(vista, nombresVista(app.preferencias::nombre), app.preferencias::elegirVista)
        if (revisarHogar != null) {
            AvisoHogar { app.ajustesCompartidos.quitar(Reparaciones.AJUSTE_HOGAR_REVISAR + RepositorioPresupuestos.scope(vista)) }
        }
        val porFila = vigentes.associateBy { Fila(it.categoria, it.diaADia) }
        val sumaCategorias = Presupuestos.sumaPorCategorias(vigentes)
        if (sumaCategorias.centimos > 0) {
            Text(
                stringResource(R.string.presupuestos_suma_categorias, sumaCategorias.formatear()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Tarjeta(separacion = 0.dp) {
            val filas = listOf(Fila(null), Fila(null, diaADia = true)) + Presupuestos.CATEGORIAS_DE_GASTO.map { Fila(it) }
            filas.forEachIndexed { i, fila ->
                FilaPresupuesto(fila, porFila[fila]) {
                    editando = Edicion(fila.categoria, porFila[fila]?.importe, fila.diaADia)
                }
                if (i < filas.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }

    editando?.let { e ->
        DialogoPresupuesto(
            edicion = e,
            alGuardar = { importe ->
                ambito.launch { repo.guardar(vista, e.categoria, importe, mes, e.diaADia) }
                editando = null
            },
            alQuitar = {
                ambito.launch { repo.borrar(vista, e.categoria, e.diaADia) }
                editando = null
            },
            alCerrar = { editando = null },
        )
    }
}

@Composable
private fun FilaPresupuesto(fila: Fila, presupuesto: Presupuesto?, alPulsar: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(nombrePresupuesto(fila.categoria, fila.diaADia), style = MaterialTheme.typography.bodyLarge)
            if (fila.diaADia) {
                Text(
                    stringResource(R.string.presupuestos_dia_a_dia_editor),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            presupuesto?.let { stringResource(R.string.presupuestos_al_mes, it.importe.formatear()) }
                ?: stringResource(R.string.presupuestos_sin_limite),
            style = MaterialTheme.typography.bodyMedium,
            color = if (presupuesto == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Aviso de que el presupuesto de Hogar de esta vista es de cuando incluía los suministros y no se ha pasado a luz, agua
 * y gas porque ya había uno (ver `Reparaciones.presupuestosDeHogarASuministros`). «Entendido» lo quita en los dos móviles.
 */
@Composable
private fun AvisoHogar(alEntendido: () -> Unit) {
    Tarjeta(separacion = Espacio.xs) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_cat_hogar, Conjunta.colores.estimado, tamano = 36.dp)
            Text(stringResource(R.string.presupuestos_hogar_revisar), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        TextButton(onClick = alEntendido, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.presupuestos_hogar_entendido))
        }
    }
}

@Composable
private fun DialogoPresupuesto(edicion: Edicion, alGuardar: (Dinero) -> Unit, alQuitar: () -> Unit, alCerrar: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf(edicion.actual?.let(RepositorioPresupuestos::textoImporte) ?: "") }
    val importe = RepositorioPresupuestos.leerImporte(texto)
    val error = texto.isNotBlank() && importe == null
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.presupuestos_dialogo_titulo, nombrePresupuesto(edicion.categoria, edicion.diaADia))) },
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
