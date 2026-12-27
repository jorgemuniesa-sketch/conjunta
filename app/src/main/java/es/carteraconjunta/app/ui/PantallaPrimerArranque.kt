package es.carteraconjunta.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import es.carteraconjunta.app.ui.componentes.Boton
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.esOscuro
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.LogoConjunta
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona

/**
 * Primera vez que se abre la app en un móvil: cómo se llama cada uno y de quién es este móvil. La persona 1 tiene que
 * ser la misma en los dos móviles (de eso depende de quién es cada cuenta y cada compra), y la pantalla lo dice.
 *
 * Antes de los nombres, el atajo de quien estrena móvil: [alTraerlo] lleva a emparejarlo y todo llega del otro.
 */
@Composable
fun PantallaPrimerArranque(alTraerlo: () -> Unit = {}, alTerminar: (yo: Persona, nombreP1: String, nombreP2: String) -> Unit) {
    var nombreP1 by rememberSaveable { mutableStateOf("") }
    var nombreP2 by rememberSaveable { mutableStateOf("") }
    var yo by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(relleno)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            LogoConjunta(56.dp, Modifier.padding(top = Espacio.l))
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    stringResource(R.string.inicio_bienvenida),
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.inicio_explicacion),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Tarjeta {
                CabeceraSeccion(
                    stringResource(R.string.inicio_traer_titulo),
                    icono = R.drawable.ic_sincronizar,
                    subtitulo = stringResource(R.string.inicio_traer_texto),
                )
                BotonContorno(onClick = alTraerlo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.inicio_traer_accion))
                }
            }
            Tarjeta {
                CabeceraSeccion(
                    stringResource(R.string.inicio_nombres),
                    icono = R.drawable.ic_persona,
                    subtitulo = stringResource(R.string.inicio_nombres_ayuda),
                )
                OutlinedTextField(
                    value = nombreP1,
                    onValueChange = { nombreP1 = it.take(40) },
                    label = { Text(stringResource(R.string.inicio_nombre_p1)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nombreP2,
                    onValueChange = { nombreP2 = it.take(40) },
                    label = { Text(stringResource(R.string.inicio_nombre_p2)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TarjetaQuien({ if (it == Persona.P1) nombreP1 else nombreP2 }, yo) { yo = it.id }
            val faltanNombres = nombreP1.isBlank() || nombreP2.isBlank()
            Boton(
                onClick = { alTerminar(Persona.deId(yo!!), nombreP1, nombreP2) },
                enabled = yo != null && !faltanNombres,
                modifier = Modifier.fillMaxWidth().padding(top = Espacio.s).heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.inicio_empezar), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
            // Con el botón apagado se dice qué falta, en vez de dejar adivinarlo.
            val falta = when {
                faltanNombres -> stringResource(R.string.diseno_arranque_falta_nombres)
                yo == null -> stringResource(R.string.diseno_arranque_falta_movil)
                else -> null
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                if (falta != null) {
                    Text(
                        falta,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    stringResource(R.string.inicio_despues),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** ¿De quién es este móvil? Dos fichas, una por persona, con su inicial: se elige la de quien lo tiene en la mano. */
@Composable
private fun TarjetaQuien(nombreDe: (Persona) -> String, elegida: String?, alElegir: (Persona) -> Unit) {
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.inicio_quien_eres), icono = R.drawable.ic_cat_telefono)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Persona.entries.forEach { persona ->
                val nombre = nombreDe(persona)
                FichaPersona(
                    nombre.ifBlank { stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2) },
                    inicial = nombre.trim().firstOrNull()?.uppercase() ?: (persona.ordinal + 1).toString(),
                    color = if (persona == Persona.P1) Conjunta.colores.uno else Conjunta.colores.dos,
                    elegida = elegida == persona.id,
                    alElegir = { alElegir(persona) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Al estrenar un móvil, tras llegar todo del otro: los nombres ya se saben ([nombreDe]) y solo falta decir de quién es este.
 */
@Composable
fun PantallaQuienEs(nombreDe: (Persona) -> String, alElegir: (Persona) -> Unit) {
    var yo by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { relleno ->
        Column(
            modifier = Modifier.fillMaxSize().padding(relleno).verticalScroll(rememberScrollState()).padding(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            LogoConjunta(56.dp, Modifier.padding(top = Espacio.l))
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    stringResource(R.string.inicio_llegado_titulo),
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.inicio_llegado_texto),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TarjetaQuien(nombreDe, yo) { yo = it.id }
            Boton(
                onClick = { alElegir(Persona.deId(yo!!)) },
                enabled = yo != null,
                modifier = Modifier.fillMaxWidth().padding(top = Espacio.s).heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.inicio_empezar), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
        }
    }
}

/**
 * La ficha de una persona: su inicial en un círculo de su color, y su nombre debajo. La elegida lleva el borde y la
 * marca en el verde de la marca, para que no dependa solo del color.
 */
@Composable
private fun FichaPersona(nombre: String, inicial: String, color: Color, elegida: Boolean, alElegir: () -> Unit, modifier: Modifier = Modifier) {
    val borde by animateColorAsState(if (elegida) MaterialTheme.colorScheme.primary else Conjunta.colores.trazo, tween(Movimiento.CORTO), label = "borde")
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (elegida) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else colorBaldosa())
            .border(if (elegida) 2.dp else 1.dp, borde, MaterialTheme.shapes.medium)
            .selectable(selected = elegida, onClick = alElegir, role = Role.RadioButton)
            .heightIn(min = 48.dp)
            .padding(vertical = Espacio.l, horizontal = Espacio.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(color.copy(alpha = if (esOscuro()) 0.24f else 0.14f)), contentAlignment = Alignment.Center) {
                Text(inicial, style = MaterialTheme.typography.headlineMedium, color = color)
            }
            if (elegida) {
                Box(
                    Modifier.offset(x = 4.dp, y = (-4).dp).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
        Text(nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
