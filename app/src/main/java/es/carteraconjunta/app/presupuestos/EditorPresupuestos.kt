package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.layout.heightIn
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.analisis.recordarAnalisis
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Seccion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import es.carteraconjunta.app.ui.componentes.HojaInferior
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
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

    // Lo que se gasta de media en cada cosa, para no poner el límite a ciegas.
    val resumen = recordarAnalisis(app, vista, mes).value?.takeIf { it.vista == vista }?.resumen?.takeIf { it.mesesMedia > 0 }
    fun deMedia(e: Edicion): Dinero? = when {
        resumen == null || e.diaADia -> null
        e.categoria == null -> resumen.mediaGastos
        else -> resumen.categorias.firstOrNull { it.categoria == e.categoria }?.vsMedia?.referencia
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.xl)) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
            SelectorVista(vista, nombresVista(app.preferencias::nombre), app.preferencias::elegirVista)
            Text(stringResource(R.string.presupuestos_editor_ayuda), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (revisarHogar != null) {
            AvisoHogar { app.ajustesCompartidos.quitar(Reparaciones.AJUSTE_HOGAR_REVISAR + RepositorioPresupuestos.scope(vista)) }
        }
        val porFila = vigentes.associateBy { Fila(it.categoria, it.diaADia) }
        val sumaCategorias = Presupuestos.sumaPorCategorias(vigentes)
        // Primero los dos de todo el gasto; después, cada categoría.
        val generales = listOf(Fila(null), Fila(null, diaADia = true))
        val deCategorias = Presupuestos.CATEGORIAS_DE_GASTO.map { Fila(it) }
        listOf(generales, deCategorias).forEach { grupo ->
            Seccion(
                stringResource(if (grupo === generales) R.string.presupuestos_de_todo else R.string.presupuestos_por_categoria),
                subtitulo = if (grupo === deCategorias && sumaCategorias.centimos > 0) {
                    stringResource(R.string.presupuestos_suma_categorias, sumaCategorias.formatear())
                } else {
                    null
                },
            ) {
                grupo.forEach { fila ->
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
            media = deMedia(e),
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

/** Una fila del editor: lo que se limita y su tope al mes, o un «Poner» si no tiene. */
@Composable
private fun FilaPresupuesto(fila: Fila, presupuesto: Presupuesto?, alPulsar: () -> Unit) {
    FilaLibro(
        titulo = nombrePresupuesto(fila.categoria, fila.diaADia),
        importe = presupuesto?.importe?.formatear() ?: stringResource(R.string.presupuestos_sin_limite),
        detalle = if (fila.diaADia) stringResource(R.string.presupuestos_dia_a_dia_editor) else null,
        apagado = presupuesto == null,
        icono = fila.categoria?.let { { IconoCategoria(it) } },
        accion = stringResource(R.string.presupuestos_editar_limite),
        alTocar = alPulsar,
    )
}

/**
 * Aviso de que el presupuesto de Hogar de esta vista es de cuando incluía los suministros y no se ha pasado a luz, agua
 * y gas porque ya había uno (ver `Reparaciones.presupuestosDeHogarASuministros`). «Entendido» lo quita en los dos móviles.
 */
@Composable
private fun AvisoHogar(alEntendido: () -> Unit) {
    BandaAviso(
        stringResource(R.string.presupuestos_hogar_revisar),
        accion = stringResource(R.string.presupuestos_hogar_entendido) to alEntendido,
    )
}

/**
 * La hoja para poner o cambiar el límite de un presupuesto: el campo arriba, con el teclado abierto y el euro detrás,
 * debajo lo que se gasta de media ([media]), «Guardar» y, si ya tenía límite, «Quitar». Cerrarla (atrás o tocando fuera) no cambia nada.
 */
@Composable
private fun DialogoPresupuesto(edicion: Edicion, media: Dinero?, alGuardar: (Dinero) -> Unit, alQuitar: () -> Unit, alCerrar: () -> Unit) {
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
            supportingText = when {
                error -> { { Text(stringResource(R.string.presupuestos_importe_no_valido)) } }
                media != null && media.centimos > 0 -> { { Text(stringResource(R.string.presupuestos_de_media, FormatoAnalisis.eurosRedondos(media))) } }
                else -> null
            },
            suffix = { Text("€") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { importe?.let(alGuardar) }),
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )
        Boton(onClick = { importe?.let(alGuardar) }, enabled = importe != null, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.presupuestos_guardar))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            if (edicion.actual != null) {
                BotonTexto(
                    onClick = alQuitar,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = Conjunta.colores.negativo),
                ) { Text(stringResource(R.string.presupuestos_quitar)) }
            }
            BotonTexto(onClick = alCerrar, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.presupuestos_cancelar))
            }
        }
    }
}
