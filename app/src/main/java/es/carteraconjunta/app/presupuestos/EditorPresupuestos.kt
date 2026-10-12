package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import es.carteraconjunta.app.movimientos.SANGRIA_FILA
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import es.carteraconjunta.app.ui.componentes.HojaInferior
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

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        TituloPantalla(stringResource(R.string.presupuestos_titulo), descripcion = stringResource(R.string.presupuestos_editor_ayuda))
        SelectorVista(vista, nombresVista(app.preferencias::nombre), app.preferencias::elegirVista, Modifier.padding(top = Espacio.xs))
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
                modifier = Modifier.padding(horizontal = Espacio.xs),
            )
        }
        // Primero los dos de todo el gasto; después, cada categoría.
        val generales = listOf(Fila(null), Fila(null, diaADia = true))
        val deCategorias = Presupuestos.CATEGORIAS_DE_GASTO.map { Fila(it) }
        listOf(generales, deCategorias).forEach { grupo ->
            Tarjeta(relleno = 0.dp, separacion = 0.dp) {
                grupo.forEachIndexed { i, fila ->
                    if (i > 0) Separador(Modifier.padding(start = SANGRIA_FILA))
                    FilaPresupuesto(fila, porFila[fila]) {
                        editando = Edicion(fila.categoria, porFila[fila]?.importe, fila.diaADia)
                    }
                }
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
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.presupuestos_editar_limite), role = Role.Button, onClick = alPulsar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        when {
            fila.categoria != null -> IconoCategoria(fila.categoria, tamano = 40.dp)
            fila.diaADia -> IconoCirculo(R.drawable.ic_calendario, MaterialTheme.colorScheme.primary)
            else -> IconoCirculo(R.drawable.ic_cartera, MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombrePresupuesto(fila.categoria, fila.diaADia), style = MaterialTheme.typography.titleSmall)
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
            style = if (presupuesto == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
            color = if (presupuesto == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
        Icon(
            painterResource(R.drawable.ic_chevron_derecha),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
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
            IconoCirculo(R.drawable.ic_cat_hogar, Conjunta.colores.atencion, tamano = 40.dp)
            Text(stringResource(R.string.presupuestos_hogar_revisar), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        TextButton(onClick = alEntendido, modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.presupuestos_hogar_entendido))
        }
    }
}

/**
 * La hoja para poner o cambiar el límite de un presupuesto: el campo arriba, con el teclado abierto y el euro detrás,
 * «Guardar» y, si ya tenía límite, «Quitar». Cerrarla (atrás o tocando fuera) no cambia nada.
 */
@Composable
private fun DialogoPresupuesto(edicion: Edicion, alGuardar: (Dinero) -> Unit, alQuitar: () -> Unit, alCerrar: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf(edicion.actual?.let(RepositorioPresupuestos::textoImporte) ?: "") }
    val importe = RepositorioPresupuestos.leerImporte(texto)
    val error = texto.isNotBlank() && importe == null
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    HojaInferior(alCerrar = alCerrar, titulo = stringResource(R.string.presupuestos_dialogo_titulo, nombrePresupuesto(edicion.categoria, edicion.diaADia))) {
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
            suffix = { Text("€") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { importe?.let(alGuardar) }),
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )
        Button(onClick = { importe?.let(alGuardar) }, enabled = importe != null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.presupuestos_guardar))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            if (edicion.actual != null) {
                TextButton(
                    onClick = alQuitar,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                ) { Text(stringResource(R.string.presupuestos_quitar)) }
            }
            TextButton(onClick = alCerrar, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.presupuestos_cancelar))
            }
        }
    }
}
