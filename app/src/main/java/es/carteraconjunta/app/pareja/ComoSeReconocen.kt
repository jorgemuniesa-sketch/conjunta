package es.carteraconjunta.app.pareja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.Reparto

/**
 * «Cómo se reconocen»: la regla en dos frases, el nombre y las palabras propias de cada persona (se añaden y se
 * quitan) y el reparto acordado, de 10 en 10. Son ajustes de este móvil, y así se dice.
 */
@Composable
internal fun ComoSeReconocen(preferencias: PreferenciasPareja, ajustes: AjustesPareja, nombre: (Persona) -> String) {
    var anadiendo by remember { mutableStateOf<Persona?>(null) }
    var quitando by remember { mutableStateOf<Pair<Persona, String>?>(null) }

    Tarjeta {
        CabeceraSeccion(stringResource(R.string.pareja_como), icono = R.drawable.ic_etiqueta)
        TextoSuave(stringResource(R.string.pareja_como_texto), grande = true)
        Persona.entries.forEach { persona ->
            PalabrasDe(
                nombre = nombre(persona),
                color = colorDe(persona),
                palabras = ajustes.palabrasDe(persona),
                alAnadir = { anadiendo = persona },
                alQuitar = { quitando = persona to it },
            )
        }
        TextoSuave(stringResource(R.string.pareja_palabras_ayuda))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.pareja_reparto_titulo), style = MaterialTheme.typography.titleSmall)
            TextoSuave(stringResource(R.string.pareja_reparto_ayuda))
        }
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Persona.entries.forEach { persona ->
                FilaReparto(nombre(persona), colorDe(persona), persona, ajustes.reparto, preferencias::cambiarReparto)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Icon(
                painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            TextoSuave(stringResource(R.string.pareja_este_movil))
        }
    }

    anadiendo?.let { persona ->
        DialogoPalabra(preferencias, persona, nombre) { anadiendo = null }
    }

    quitando?.let { (persona, palabra) ->
        AlertDialog(
            onDismissRequest = { quitando = null },
            title = { Text(stringResource(R.string.pareja_quitar_palabra, palabra, nombre(persona))) },
            text = { Text(stringResource(R.string.pareja_quitar_palabra_texto)) },
            confirmButton = {
                TextButton(onClick = {
                    preferencias.quitarPalabra(persona, palabra)
                    quitando = null
                }) { Text(stringResource(R.string.pareja_quitar)) }
            },
            dismissButton = { TextButton(onClick = { quitando = null }) { Text(stringResource(R.string.cancelar)) } },
        )
    }
}

@Composable
private fun TextoSuave(texto: String, grande: Boolean = false) {
    Text(
        texto,
        style = if (grande) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** El nombre de una persona (que cuenta siempre) y sus palabras propias, con el botón de añadir otra. */
@Composable
private fun PalabrasDe(nombre: String, color: Color, palabras: List<String>, alAnadir: () -> Unit, alQuitar: (String) -> Unit) {
    val descripcionAnadir = stringResource(R.string.pareja_nueva_palabra, nombre)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.pareja_palabras_de, nombre),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = alAnadir, modifier = Modifier.semantics { contentDescription = descripcionAnadir }) {
                Icon(painterResource(R.drawable.ic_anadir), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.anadir), Modifier.padding(start = Espacio.xs))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), itemVerticalAlignment = Alignment.CenterVertically) {
            PastillaNombre(nombre, color)
            palabras.forEach { palabra ->
                val descripcion = stringResource(R.string.pareja_quitar_descripcion, palabra)
                AssistChip(
                    onClick = { alQuitar(palabra) },
                    label = { Text(palabra) },
                    shape = CircleShape,
                    modifier = Modifier.semantics { contentDescription = descripcion },
                )
            }
        }
    }
}

/** El nombre de la persona como primera pista, en una pastilla de su color: no se quita. */
@Composable
private fun PastillaNombre(nombre: String, color: Color) {
    val descripcion = stringResource(R.string.pareja_su_nombre, nombre)
    Surface(
        color = color.copy(alpha = if (esOscuro()) 0.22f else 0.14f),
        shape = CircleShape,
        modifier = Modifier.clearAndSetSemantics { contentDescription = descripcion },
    ) {
        Row(
            Modifier.padding(horizontal = Espacio.m, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(painterResource(R.drawable.ic_persona), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(nombre, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** La parte de [persona] en el reparto, con un botón para bajarla un paso y otro para subirla; la otra parte se ajusta sola. */
@Composable
private fun FilaReparto(nombre: String, color: Color, persona: Persona, reparto: Reparto, alCambiar: (Reparto) -> Unit) {
    val menos = reparto.mas(persona.otra)
    val mas = reparto.mas(persona)
    val descripcionMenos = stringResource(R.string.pareja_reparto_menos, nombre)
    val descripcionMas = stringResource(R.string.pareja_reparto_mas, nombre)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Punto(color)
        Text(
            nombre,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f).padding(start = Espacio.s),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FilledTonalIconButton(
            onClick = { menos?.let(alCambiar) },
            enabled = menos != null,
            modifier = Modifier.semantics { contentDescription = descripcionMenos },
        ) { Text("−", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {}) }
        Text(
            stringResource(R.string.pareja_reparto_valor, reparto.de(persona)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(64.dp),
        )
        FilledTonalIconButton(
            onClick = { mas?.let(alCambiar) },
            enabled = mas != null,
            modifier = Modifier.semantics { contentDescription = descripcionMas },
        ) { Text("+", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {}) }
    }
}

/** Añadir una palabra propia de [persona]: lo que suelen llevar sus transferencias cuando no llevan su nombre. */
@Composable
private fun DialogoPalabra(preferencias: PreferenciasPareja, persona: Persona, nombre: (Persona) -> String, alCerrar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val textoVacia = stringResource(R.string.pareja_palabra_vacia)
    val textoYaEsta = stringResource(R.string.pareja_palabra_ya_esta)
    val textoDeLaOtra = stringResource(R.string.pareja_palabra_de_la_otra, nombre(persona.otra))
    val ayuda = stringResource(R.string.pareja_palabra_ayuda)

    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.pareja_nueva_palabra, nombre(persona))) },
        text = {
            OutlinedTextField(
                value = texto,
                onValueChange = {
                    texto = it.take(PreferenciasPareja.LARGO_MAXIMO)
                    error = null
                },
                label = { Text(stringResource(R.string.pareja_palabra)) },
                singleLine = true,
                isError = error != null,
                supportingText = { Text(error ?: ayuda) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                when (preferencias.anadirPalabra(persona, texto)) {
                    ResultadoPalabraPropia.ANADIDA -> alCerrar()
                    ResultadoPalabraPropia.VACIA -> error = textoVacia
                    ResultadoPalabraPropia.YA_ESTA -> error = textoYaEsta
                    ResultadoPalabraPropia.DE_LA_OTRA -> error = textoDeLaOtra
                }
            }) { Text(stringResource(R.string.guardar)) }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.cancelar)) } },
    )
}
