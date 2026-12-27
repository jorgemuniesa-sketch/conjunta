package es.carteraconjunta.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.ConInterior
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.dosCirculos
import es.carteraconjunta.core.Persona

/**
 * Primera vez que se abre la app en un móvil. Primero, qué es y las dos formas de empezar: de cero o trayéndoselo todo del
 * otro móvil ([alTraerlo]), sin escribir nada. De cero, cómo se llama cada uno y de quién es este móvil. La persona 1 tiene
 * que ser la misma en los dos móviles (de eso depende de quién es cada cuenta y cada compra), y la pantalla lo dice.
 */
@Composable
fun PantallaPrimerArranque(alTraerlo: () -> Unit = {}, alTerminar: (yo: Persona, nombreP1: String, nombreP2: String) -> Unit) {
    var escribiendo by rememberSaveable { mutableStateOf(false) }
    ConInterior(
        if (escribiendo) Unit else null,
        Modifier.background(MaterialTheme.colorScheme.background),
        principal = { Bienvenida(alEmpezar = { escribiendo = true }, alTraerlo) },
    ) {
        Nombres(alVolver = { escribiendo = false }, alTerminar)
    }
}

/** Los dos círculos llegando cada uno desde su lado, lo que es la app y, abajo, a mano del pulgar, cómo empezar. */
@Composable
private fun Bienvenida(alEmpezar: () -> Unit, alTraerlo: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val alto = minOf(maxWidth / 1.4f, maxHeight * 0.34f)
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight - 64.dp)
                .padding(horizontal = Espacio.margen, vertical = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Spacer(Modifier.weight(0.5f))
            LogoConjunta(alto, Modifier.align(Alignment.CenterHorizontally).padding(bottom = Espacio.l), animado = true)
            Frase(stringResource(R.string.inicio_bienvenida), estilo = MaterialTheme.typography.displaySmall)
            Gris(stringResource(R.string.inicio_explicacion))
            Spacer(Modifier.weight(1f))
            Boton(alEmpezar, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.inicio_de_cero)) }
            BotonContorno(alTraerlo, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.inicio_traer_accion)) }
            Gris(stringResource(R.string.inicio_traer_texto))
        }
    }
}

/** Cómo se llama cada uno y de quién es este móvil, que se dice tocando su círculo. */
@Composable
private fun Nombres(alVolver: () -> Unit, alTerminar: (yo: Persona, nombreP1: String, nombreP2: String) -> Unit) {
    var nombreP1 by rememberSaveable { mutableStateOf("") }
    var nombreP2 by rememberSaveable { mutableStateOf("") }
    var yo by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        PantallaInterior(
            stringResource(R.string.sinc_traer_volver),
            alVolver,
            Modifier.padding(relleno).imePadding(),
            titulo = stringResource(R.string.inicio_nombres),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                CampoDeNombre(stringResource(R.string.inicio_nombre_p1), nombreP1, ImeAction.Next) { nombreP1 = it }
                CampoDeNombre(stringResource(R.string.inicio_nombre_p2), nombreP2, ImeAction.Done) { nombreP2 = it }
                Gris(stringResource(R.string.inicio_nombres_ayuda))
            }
            DeQuienEs({ if (it == Persona.P1) nombreP1 else nombreP2 }, yo) { yo = it.id }
            val faltanNombres = nombreP1.isBlank() || nombreP2.isBlank()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Boton(
                    onClick = { alTerminar(Persona.deId(yo!!), nombreP1, nombreP2) },
                    enabled = yo != null && !faltanNombres,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) { Text(stringResource(R.string.inicio_empezar)) }
                // Con el botón apagado se dice qué falta, en vez de dejar adivinarlo.
                Gris(
                    stringResource(
                        when {
                            faltanNombres -> R.string.diseno_arranque_falta_nombres
                            yo == null -> R.string.diseno_arranque_falta_movil
                            else -> R.string.inicio_despues
                        },
                    ),
                )
            }
        }
    }
}

@Composable
private fun CampoDeNombre(etiqueta: String, valor: String, accion: ImeAction, alCambiar: (String) -> Unit) {
    OutlinedTextField(
        value = valor,
        onValueChange = { alCambiar(it.take(40)) },
        label = { Text(etiqueta) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = accion),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Al estrenar un móvil, tras llegar todo del otro: los nombres ya se saben ([nombreDe]) y solo falta decir de quién es este.
 */
@Composable
fun PantallaQuienEs(nombreDe: (Persona) -> String, alElegir: (Persona) -> Unit) {
    var yo by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        Column(
            Modifier.fillMaxSize().padding(relleno).verticalScroll(rememberScrollState()).padding(horizontal = Espacio.margen, vertical = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.xl),
        ) {
            Frase(stringResource(R.string.inicio_llegado_titulo), estilo = MaterialTheme.typography.displaySmall)
            DeQuienEs(nombreDe, yo) { yo = it.id }
            Boton(
                onClick = { alElegir(Persona.deId(yo!!)) },
                enabled = yo != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.inicio_empezar)) }
        }
    }
}

/** ¿De quién es este móvil? Los dos círculos, con su nombre: se toca el de quien lo tiene en la mano y el otro se apaga. */
@Composable
private fun DeQuienEs(nombreDe: (Persona) -> String, elegida: String?, alElegir: (Persona) -> Unit) {
    val c = Conjunta.colores
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Frase(stringResource(R.string.inicio_quien_eres), estilo = MaterialTheme.typography.headlineMedium)
            Gris(stringResource(R.string.inicio_quien_eres_ayuda))
        }
        BoxWithConstraints(Modifier.fillMaxWidth().aSangre(), contentAlignment = Alignment.Center) {
            val alto = (maxWidth - Espacio.margen * 2) / 1.8f
            val colores = Persona.entries.map { persona ->
                val suyo = if (persona == Persona.P1) c.uno else c.dos
                val apagado by animateFloatAsState(if (elegida == null || elegida == persona.id) 0f else 1f, tween(Movimiento.MEDIO), label = "apagado")
                lerp(suyo, c.hueco, apagado)
            }
            // Lo que se pisan es del elegido; sin elegir, de los dos.
            val medio = when (elegida) {
                null -> c.ambos
                Persona.P1.id -> colores[0]
                else -> colores[1]
            }
            Canvas(Modifier.fillMaxWidth().height(alto)) { dosCirculos(colores[0], colores[1], medio, 0.42f) }
            Row(Modifier.fillMaxWidth().height(alto).padding(horizontal = Espacio.margen).selectableGroup()) {
                Persona.entries.forEachIndexed { i, persona ->
                    val esta = elegida == persona.id
                    val tinta = if (colores[i].luminance() > 0.3f) Color(0xFF15171C) else Color.White
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .selectable(selected = esta, role = Role.RadioButton) { alElegir(persona) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(Modifier.padding(horizontal = Espacio.s), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                nombreDe(persona).trim().ifBlank { stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2) },
                                style = MaterialTheme.typography.titleLarge,
                                color = if (elegida == null || esta) tinta else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            if (esta) Text(stringResource(R.string.sinc_este_movil), style = MaterialTheme.typography.bodyMedium, color = tinta)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Gris(texto: String) {
    Text(texto, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
