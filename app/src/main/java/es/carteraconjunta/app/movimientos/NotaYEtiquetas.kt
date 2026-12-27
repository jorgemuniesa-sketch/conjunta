package es.carteraconjunta.app.movimientos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.clip
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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

/** Cuántas etiquetas usadas hace poco se proponen en el detalle, para ponerlas con un toque. */
private const val RAPIDAS = 3

/**
 * La tarjeta «Nota» y «Etiquetas» del detalle de un movimiento. Tocar la nota abre su página; cada etiqueta se quita
 * con un toque, «Añadir» abre la página de las etiquetas y, detrás, las [RAPIDAS] usadas hace poco que no lleva se
 * ponen con un toque ([alPonerEtiqueta]).
 */
@Composable
internal fun TarjetaAnotacion(
    anotacion: Anotacion?,
    anotaciones: Anotaciones,
    alEditarNota: () -> Unit,
    alAnadirEtiqueta: () -> Unit,
    alPonerEtiqueta: (String) -> Unit,
    alQuitarEtiqueta: (String) -> Unit,
) {
    val nota = anotacion?.nota.orEmpty()
    val etiquetas = anotacion?.etiquetas.orEmpty()
    // Las usadas hace poco, para ponerlas con un toque sin abrir la página de las etiquetas.
    val rapidas = anotaciones.sugerencias("", etiquetas, limite = RAPIDAS)
    BloqueHoja {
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
        SeparadorHoja()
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
                        colors = AssistChipDefaults.assistChipColors(
                            labelColor = MaterialTheme.colorScheme.primary,
                            leadingIconContentColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
                // En una sola línea que se desliza, para que no empujen hacia abajo el resto de la hoja.
                if (rapidas.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        rapidas.forEach { usada -> ChipSugerida(usada.etiqueta) { alPonerEtiqueta(usada.etiqueta) } }
                    }
                }
            }
        }
    }
}

/** Una etiqueta puesta, que se quita con un toque. [texto] es lo que se lee en ella, si no es solo la etiqueta. */
@Composable
private fun ChipQuitar(texto: String, etiqueta: String = texto, alQuitar: () -> Unit) {
    val quitar = stringResource(R.string.movimientos_etiqueta_quitar, conAlmohadilla(etiqueta))
    InputChip(
        selected = false,
        onClick = alQuitar,
        label = { Text(conAlmohadilla(texto), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = {
            Icon(painterResource(R.drawable.ic_quitar), contentDescription = quitar, modifier = Modifier.size(InputChipDefaults.IconSize))
        },
        shape = CircleShape,
        colors = InputChipDefaults.inputChipColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            trailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = null,
    )
}

/** Una etiqueta que ya existe y se pone con un toque, con un «+» discreto delante. */
@Composable
private fun ChipSugerida(etiqueta: String, alPoner: () -> Unit) {
    AssistChip(
        onClick = alPoner,
        label = { Text(conAlmohadilla(etiqueta), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        shape = CircleShape,
    )
}

/** La etiqueta que se ha escrito y aún no existe: se crea con un toque. Con el borde del color de la marca. */
@Composable
private fun ChipCrear(etiqueta: String, alCrear: () -> Unit) {
    AssistChip(
        onClick = alCrear,
        label = {
            Text(stringResource(R.string.movimientos_etiqueta_crear, conAlmohadilla(etiqueta)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingIcon = {
            Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        shape = CircleShape,
        colors = AssistChipDefaults.assistChipColors(
            labelColor = MaterialTheme.colorScheme.primary,
            leadingIconContentColor = MaterialTheme.colorScheme.primary,
        ),
        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = MaterialTheme.colorScheme.primary),
    )
}

/**
 * La cabecera de una página de la hoja: la flecha de volver al detalle (si hay a dónde volver) y el título. Sin
 * flecha, el título va alineado con lo de debajo.
 */
@Composable
internal fun CabeceraPagina(titulo: String, alVolver: (() -> Unit)?) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (alVolver != null) {
            IconButton(onClick = alVolver, modifier = Modifier.offset(x = -Espacio.s)) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(colorTarjeta()).border(1.dp, Conjunta.colores.trazo, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_izquierda),
                        contentDescription = stringResource(R.string.movimientos_detalle_volver),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            titulo,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.offset(x = if (alVolver != null) -Espacio.xs else 0.dp).semantics { heading() },
        )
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
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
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
        Boton(onClick = alVolver, modifier = Modifier.fillMaxWidth().padding(top = Espacio.s).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.movimientos_listo))
        }
    }
}

/**
 * Una etiqueta que ya está puesta, en la página de las etiquetas: en cuántos de los movimientos ([cuantos], null si
 * es la de un solo movimiento) y si la llevan todos ([todos]).
 */
internal class Puesta(val etiqueta: String, val cuantos: Int? = null, val todos: Boolean = true)

/**
 * La página de las etiquetas de un movimiento, dentro de la hoja del detalle: arriba el campo para escribir una (con el
 * teclado abierto; «Intro» la pone y deja el campo listo para otra), las que se proponen y las que ya lleva, que se
 * quitan con un toque. Lo que se pone o se quita se guarda al momento.
 */
@Composable
internal fun PaginaEtiquetas(
    puestas: List<String>,
    anotaciones: Anotaciones,
    alPoner: (String) -> Unit,
    alQuitar: (String) -> Unit,
    alVolver: () -> Unit,
) {
    BackHandler(onBack = alVolver)
    SelectorEtiquetas(
        titulo = stringResource(R.string.movimientos_etiquetas),
        alVolver = alVolver,
        puestas = puestas.map { Puesta(it) },
        tituloPuestas = stringResource(R.string.movimientos_etiquetas_en_este),
        sinPuestas = stringResource(R.string.movimientos_etiquetas_ninguna),
        yaLaLleva = stringResource(R.string.movimientos_etiqueta_ya_la_lleva),
        ayuda = null,
        anotaciones = anotaciones,
        alPoner = alPoner,
        alQuitar = alQuitar,
        listo = alVolver,
    )
}

/**
 * Elegir etiquetas, igual en el detalle de un movimiento que para muchos a la vez: el [titulo] (con la flecha de
 * [alVolver], si hay a dónde volver); el campo para escribir una, con el teclado abierto, que «Intro» pone (como ya
 * existe, si existe); las que se proponen (las usadas más recientemente o, al escribir, las que coinciden, y detrás la
 * nueva para crearla); y las [puestas] bajo [tituloPuestas], que se quitan con un toque ([alQuitar] recibe su clave;
 * [sinPuestas] es lo que se dice si no hay ninguna, o null para no decir nada). Una que ya llevan todos no se propone
 * y, escrita, avisa con [yaLaLleva]. [ayuda] va bajo el campo. Con [listo], abajo, el botón «Listo».
 */
@Composable
internal fun SelectorEtiquetas(
    titulo: String,
    alVolver: (() -> Unit)?,
    puestas: List<Puesta>,
    tituloPuestas: String,
    sinPuestas: String?,
    yaLaLleva: String,
    ayuda: String?,
    anotaciones: Anotaciones,
    alPoner: (String) -> Unit,
    alQuitar: (String) -> Unit,
    listo: (() -> Unit)?,
) {
    var escrito by rememberSaveable { mutableStateOf("") }
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    val limpia = Etiquetas.limpiar(escrito)
    val completas = puestas.filter { it.todos }.map { it.etiqueta }
    val sugerencias = anotaciones.sugerencias(escrito, completas)
    val laLlevanTodos = limpia != null && Etiquetas.contiene(completas, limpia)
    val nueva = limpia?.takeIf { anotaciones.forma(Etiquetas.clave(it)) == null && !Etiquetas.contiene(puestas.map { p -> p.etiqueta }, it) }
    fun poner(etiqueta: String) {
        alPoner(etiqueta)
        escrito = ""
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        CabeceraPagina(titulo, alVolver)
        OutlinedTextField(
            value = escrito,
            // Como mucho lo que cabe en una etiqueta, sin contar la almohadilla de delante (no se guarda).
            onValueChange = { if (Etiquetas.largo(it.trimStart().trimStart('#')) <= Etiquetas.LARGO_MAXIMO) escrito = it },
            placeholder = { Text(stringResource(R.string.movimientos_etiqueta_campo)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null) },
            singleLine = true,
            isError = laLlevanTodos,
            supportingText = when {
                laLlevanTodos -> {
                    { Text(yaLaLleva) }
                }
                ayuda != null -> {
                    { Text(ayuda) }
                }
                else -> null
            },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (limpia != null && !laLlevanTodos) poner(anotaciones.comoSeGuarda(limpia) ?: limpia) }),
            modifier = Modifier.fillMaxWidth().focusRequester(foco),
        )

        if (nueva != null || sugerencias.isNotEmpty()) {
            Seccion(
                stringResource(if (escrito.isBlank()) R.string.movimientos_etiquetas_recientes else R.string.movimientos_etiquetas_coinciden),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                sugerencias.forEach { usada -> ChipSugerida(usada.etiqueta) { poner(usada.etiqueta) } }
                nueva?.let { ChipCrear(it) { poner(it) } }
            }
        } else if (anotaciones.etiquetas.isEmpty() && escrito.isBlank()) {
            TextoSuave(stringResource(R.string.movimientos_etiquetas_ayuda))
        }

        if (puestas.isNotEmpty() || sinPuestas != null) Seccion(tituloPuestas)
        if (puestas.isEmpty()) {
            sinPuestas?.let { TextoSuave(it) }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                puestas.forEach { puesta ->
                    val texto = puesta.cuantos?.let { stringResource(R.string.movimientos_etiqueta_en, puesta.etiqueta, it) } ?: puesta.etiqueta
                    ChipQuitar(texto, puesta.etiqueta) { alQuitar(Etiquetas.clave(puesta.etiqueta)) }
                }
            }
        }

        if (listo != null) {
            Boton(onClick = listo, modifier = Modifier.fillMaxWidth().padding(top = Espacio.s).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.movimientos_listo))
            }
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
 * en el color de la marca y la nota (su primera línea) detrás, en tinta secundaria, cortada si no cabe.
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
            if (nota.isNotEmpty()) append(nota)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
