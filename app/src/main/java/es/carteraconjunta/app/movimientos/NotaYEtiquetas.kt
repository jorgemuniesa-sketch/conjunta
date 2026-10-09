package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas

/*
 * La nota y las etiquetas de un movimiento: la tarjeta del detalle, las dos páginas para escribirlas (dentro de la
 * misma hoja, con el campo arriba para que el teclado no tape nada ni mueva lo que se está escribiendo) y la señal
 * discreta que llevan las filas de las listas.
 */

/** Una etiqueta como se enseña: con su almohadilla delante. */
internal fun conAlmohadilla(etiqueta: String): String = "#$etiqueta"

/**
 * La tarjeta «Nota» y «Etiquetas» del detalle de un movimiento. Tocar la nota abre su página; cada etiqueta se quita
 * con un toque y «Añadir» abre la página de las etiquetas.
 */
@Composable
internal fun TarjetaAnotacion(
    anotacion: Anotacion?,
    alEditarNota: () -> Unit,
    alAnadirEtiqueta: () -> Unit,
    alQuitarEtiqueta: (String) -> Unit,
) {
    val nota = anotacion?.nota.orEmpty()
    val etiquetas = anotacion?.etiquetas.orEmpty()
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.movimientos_nota_editar), role = Role.Button, onClick = alEditarNota)
                .heightIn(min = 64.dp)
                .padding(horizontal = Espacio.l, vertical = Espacio.m)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_nota, MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.movimientos_nota),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (nota.isBlank()) {
                    Text(
                        stringResource(R.string.movimientos_nota_vacia),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(nota, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Icon(
                painterResource(if (nota.isBlank()) R.drawable.ic_anadir else R.drawable.ic_editar),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Espacio.l, vertical = Espacio.m),
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(R.drawable.ic_almohadilla, MaterialTheme.colorScheme.primary, Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.movimientos_etiquetas),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    etiquetas.forEach { etiqueta -> ChipQuitar(etiqueta) { alQuitarEtiqueta(Etiquetas.clave(etiqueta)) } }
                    AssistChip(
                        onClick = alAnadirEtiqueta,
                        label = {
                            Text(
                                stringResource(
                                    if (etiquetas.isEmpty()) R.string.movimientos_etiqueta_anadir_primera else R.string.movimientos_etiqueta_anadir,
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
                        },
                        shape = CircleShape,
                    )
                }
            }
        }
    }
}

/** Una etiqueta puesta, que se quita con un toque. */
@Composable
private fun ChipQuitar(etiqueta: String, alQuitar: () -> Unit) {
    val quitar = stringResource(R.string.movimientos_etiqueta_quitar, etiqueta)
    InputChip(
        selected = false,
        onClick = alQuitar,
        label = { Text(conAlmohadilla(etiqueta), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = {
            Icon(painterResource(R.drawable.ic_quitar), contentDescription = quitar, modifier = Modifier.size(InputChipDefaults.IconSize))
        },
        shape = CircleShape,
        colors = InputChipDefaults.inputChipColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            trailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = null,
    )
}

/** Una etiqueta que se puede poner (o crear) con un toque. */
@Composable
private fun ChipPoner(texto: String, alPoner: () -> Unit) {
    AssistChip(
        onClick = alPoner,
        label = { Text(texto, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        shape = CircleShape,
    )
}

/** La cabecera de una página de la hoja: la flecha de volver al detalle y el título. */
@Composable
private fun CabeceraPagina(titulo: String, alVolver: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = alVolver) {
            Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = stringResource(R.string.movimientos_detalle_volver))
        }
        Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
}

/**
 * La página de la nota, dentro de la hoja del detalle: el campo arriba, con el teclado abierto, y la cuenta de lo que
 * queda. Lo escrito se guarda al volver al detalle de cualquier forma (con «Listo», con atrás o cerrando la hoja), como
 * en una libreta: no hay nada que se pierda por no pulsar un botón. [alGuardar] recibe el texto tal cual.
 */
@Composable
internal fun PaginaNota(inicial: String, alGuardar: (String) -> Unit, alVolver: () -> Unit) {
    var texto by rememberSaveable { mutableStateOf(inicial) }
    val ultimo by rememberUpdatedState(texto)
    val guardar by rememberUpdatedState(alGuardar)
    val foco = remember { FocusRequester() }
    // Se guarda al salir de la página, también si se cierra la hoja o se va la app: lo que hay escrito no se pierde.
    DisposableEffect(Unit) { onDispose { guardar(ultimo) } }
    LaunchedEffect(Unit) { foco.requestFocus() }
    BackHandler(onBack = alVolver)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        CabeceraPagina(stringResource(R.string.movimientos_nota), alVolver)
        OutlinedTextField(
            value = texto,
            onValueChange = { texto = Etiquetas.cortar(it, Etiquetas.NOTA_MAXIMA) },
            placeholder = { Text(stringResource(R.string.movimientos_nota_campo)) },
            minLines = 4,
            maxLines = 10,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            supportingText = {
                Text(
                    stringResource(R.string.movimientos_nota_cuenta, Etiquetas.largo(texto), Etiquetas.NOTA_MAXIMA),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                )
            },
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )
        TextoSuave(stringResource(R.string.movimientos_nota_ayuda))
        Button(onClick = alVolver, modifier = Modifier.fillMaxWidth().padding(top = Espacio.s)) {
            Text(stringResource(R.string.movimientos_listo))
        }
    }
}

/**
 * La página de las etiquetas, dentro de la hoja del detalle: arriba el campo para escribir una (con el teclado
 * abierto; «Intro» la pone y deja el campo listo para otra), debajo las que ya lleva el movimiento, que se quitan con
 * un toque, y las que se proponen: las usadas más recientemente o, al escribir, las que coinciden, y la nueva para
 * crearla. Lo que se pone o se quita se guarda al momento.
 */
@Composable
internal fun PaginaEtiquetas(
    puestas: List<String>,
    anotaciones: Anotaciones,
    alPoner: (String) -> Unit,
    alQuitar: (String) -> Unit,
    alVolver: () -> Unit,
) {
    var escrito by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    BackHandler(onBack = alVolver)
    val limpia = Etiquetas.limpiar(escrito)
    val sugerencias = anotaciones.sugerencias(escrito, puestas)
    val yaLaLleva = limpia != null && Etiquetas.contiene(puestas, limpia)
    val nueva = limpia?.takeIf { !yaLaLleva && anotaciones.forma(Etiquetas.clave(it)) == null }
    fun poner(etiqueta: String) {
        alPoner(etiqueta)
        escrito = ""
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        CabeceraPagina(stringResource(R.string.movimientos_etiquetas), alVolver)
        OutlinedTextField(
            value = escrito,
            // Como mucho lo que cabe en una etiqueta, sin contar la almohadilla de delante (no se guarda).
            onValueChange = { if (Etiquetas.largo(it.trimStart().trimStart('#')) <= Etiquetas.LARGO_MAXIMO) escrito = it },
            placeholder = { Text(stringResource(R.string.movimientos_etiqueta_campo)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null) },
            singleLine = true,
            isError = yaLaLleva,
            supportingText = if (yaLaLleva) {
                { Text(stringResource(R.string.movimientos_etiqueta_ya_la_lleva)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
            // «Intro» pone lo escrito y deja el teclado abierto para la siguiente.
            keyboardActions = KeyboardActions(onDone = { if (limpia != null && !yaLaLleva) poner(limpia) }),
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )

        Seccion(stringResource(R.string.movimientos_etiquetas_en_este))
        if (puestas.isEmpty()) {
            TextoSuave(stringResource(R.string.movimientos_etiquetas_ninguna))
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                puestas.forEach { etiqueta -> ChipQuitar(etiqueta) { alQuitar(Etiquetas.clave(etiqueta)) } }
            }
        }

        if (nueva != null || sugerencias.isNotEmpty()) {
            Seccion(
                stringResource(if (escrito.isBlank()) R.string.movimientos_etiquetas_recientes else R.string.movimientos_etiquetas_coinciden),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                nueva?.let { ChipPoner(stringResource(R.string.movimientos_etiqueta_crear, conAlmohadilla(it))) { poner(it) } }
                sugerencias.forEach { usada -> ChipPoner(conAlmohadilla(usada.etiqueta)) { poner(usada.etiqueta) } }
            }
        } else if (anotaciones.etiquetas.isEmpty() && escrito.isBlank()) {
            TextoSuave(stringResource(R.string.movimientos_etiquetas_ayuda))
        }

        Button(onClick = alVolver, modifier = Modifier.fillMaxWidth().padding(top = Espacio.s)) {
            Text(stringResource(R.string.movimientos_listo))
        }
    }
}

@Composable
private fun Seccion(texto: String) {
    Text(
        texto,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = Espacio.xs).semantics { heading() },
    )
}

/**
 * La señal de que un movimiento tiene nota o etiquetas, en las filas de las listas: una línea pequeña con las etiquetas
 * en el color de la marca y la nota (su primera línea) en cursiva, cortada si no cabe.
 */
@Composable
internal fun LineaAnotacion(anotacion: Anotacion, modifier: Modifier = Modifier) {
    val etiquetas = anotacion.etiquetas.joinToString("  ", transform = ::conAlmohadilla)
    val nota = anotacion.nota.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    val color = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            if (etiquetas.isNotEmpty()) withStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium)) { append(etiquetas) }
            if (etiquetas.isNotEmpty() && nota.isNotEmpty()) append("  ")
            if (nota.isNotEmpty()) withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(nota) }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
