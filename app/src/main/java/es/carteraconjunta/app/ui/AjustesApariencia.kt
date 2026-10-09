package es.carteraconjunta.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.datos.ModoTema
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EntradaMenu
import es.carteraconjunta.app.ui.componentes.FilaMenu
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Persona

/*
 * Ajustes > Nombres y Ajustes > Apariencia: lo que cada persona cambia de cómo se ve la app en su móvil. Lo de qué se ve
 * en cada pantalla está en `Personalizar.kt`.
 */

/** Cómo se llama cada uno. De quién es el móvil se dijo al instalar la app y no se cambia: de ello depende qué se lee. */
@Composable
internal fun PantallaNombres(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    PantallaInterior(
        volverA,
        alVolver,
        modifier,
        titulo = stringResource(R.string.ajustes_nombres),
        descripcion = stringResource(R.string.ajustes_este_movil, preferencias.yo?.let(preferencias::nombre).orEmpty()),
    ) {
        Tarjeta {
            Persona.entries.forEach { p -> CampoNombre(preferencias, p, app::guardarNombre) }
        }
    }
}

@Composable
private fun CampoNombre(preferencias: Preferencias, persona: Persona, alGuardar: (Persona, String) -> Unit) {
    var nombre by remember { mutableStateOf(preferencias.nombre(persona)) }
    OutlinedTextField(
        value = nombre,
        onValueChange = {
            nombre = it.take(40)
            if (nombre.isNotBlank()) alGuardar(persona, nombre)
        },
        label = { Text(stringResource(if (persona == Persona.P1) R.string.persona_1 else R.string.persona_2)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * El tema de la app (como el móvil, claro u oscuro), si los importes de Inicio van tapados y qué se ve en cada pantalla
 * ([PantallaQueSeVe], que se abre dentro de esta). Todo es de este móvil.
 */
@Composable
internal fun PantallaApariencia(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val preferencias = app.preferencias
    val tema by preferencias.tema.collectAsStateWithLifecycle()
    val ocultos by preferencias.importesOcultos.collectAsStateWithLifecycle()
    var queSeVe by rememberSaveable { mutableStateOf(false) }
    val apariencia = stringResource(R.string.ajustes_apariencia)
    if (queSeVe) {
        PantallaQueSeVe(app, apariencia, alVolver = { queSeVe = false }, modifier)
        return
    }
    PantallaInterior(volverA, alVolver, modifier, titulo = apariencia) {
        Tarjeta {
            CabeceraSeccion(stringResource(R.string.ajustes_tema), icono = R.drawable.ic_apariencia)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                ModoTema.entries.forEach { modo ->
                    ChipOpcion(stringResource(nombreDeOpcion(modo)), tema == modo, { preferencias.elegirTema(modo) })
                }
            }
        }
        Tarjeta {
            val nombre = stringResource(R.string.ajustes_ocultar_importes)
            // La fila entera es el interruptor: se acierta mejor y el lector de pantalla la lee de una vez.
            Row(
                Modifier.fillMaxWidth().toggleable(value = ocultos, role = Role.Switch, onValueChange = preferencias::ocultarImportes),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                    Text(nombre, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.ajustes_ocultar_importes_ayuda),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = ocultos, onCheckedChange = null)
            }
        }
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            FilaMenu(
                EntradaMenu(stringResource(R.string.personalizar_ajustes_titulo), estadoQueSeVe(app), R.drawable.ic_editar) { queSeVe = true },
            )
        }
    }
}

private fun nombreDeOpcion(modo: ModoTema): Int = when (modo) {
    ModoTema.SISTEMA -> R.string.ajustes_tema_opcion_sistema
    ModoTema.CLARO -> R.string.ajustes_tema_opcion_claro
    ModoTema.OSCURO -> R.string.ajustes_tema_opcion_oscuro
}
