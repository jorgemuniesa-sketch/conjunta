package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio

/*
 * Lo que se abre encima de una pantalla (ver *Hojas, diálogos y avisos* en docs/DISENO.md): la hoja inferior para lo
 * que tiene contenido (el detalle de un movimiento, elegir algo de una lista), el diálogo solo para confirmar algo que no
 * tiene vuelta atrás, y el aviso para decir lo que acaba de pasar, con «Deshacer» si se puede.
 */

/**
 * La hoja inferior de la app: sube desde abajo sobre un velo, con las esquinas de arriba
 * bien redondas y un asa pequeña. Se abre ya entera (sin el medio camino de Material) y deja sitio a la barra de navegación.
 * Con [titulo], lo pinta arriba con la letra de los títulos. Con [desplazable], lo de dentro se desplaza si no cabe
 * (un formulario con la letra grande en un móvil pequeño): sin eso, sus botones de abajo quedaban fuera de la pantalla y
 * no se podían tocar. No se usa con una lista perezosa dentro, que ya se desplaza sola.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HojaInferior(
    alCerrar: () -> Unit,
    titulo: String? = null,
    desplazable: Boolean = false,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = alCerrar,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.background,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
        dragHandle = { Asa() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (desplazable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(horizontal = Espacio.relleno)
                .padding(bottom = Espacio.xl)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            if (titulo != null) {
                Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            }
            contenido()
        }
    }
}

/** El asa de una hoja inferior: una pastilla corta y discreta. Decorativa: la hoja se cierra con atrás o tocando fuera. */
@Composable
fun Asa(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 10.dp, bottom = Espacio.s), contentAlignment = Alignment.Center) {
        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
    }
}

/**
 * Un diálogo para confirmar algo: título con la letra de los títulos, una frase que dice qué va a pasar y dos botones
 * con el verbo de lo que hacen («Borrar», no «Aceptar»). Con [destructivo] el de confirmar va en rojo. Con [otra] hay un
 * tercer botón, para quien quiere solo una parte.
 */
@Composable
fun DialogoConfirmar(
    titulo: String,
    texto: String,
    confirmar: String,
    alConfirmar: () -> Unit,
    cancelar: String,
    alCancelar: () -> Unit,
    destructivo: Boolean = false,
    otra: Pair<String, () -> Unit>? = null,
) {
    AlertDialog(
        onDismissRequest = alCancelar,
        containerColor = colorTarjeta(),
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(titulo, style = MaterialTheme.typography.headlineSmall) },
        // Se desplaza si no cabe: con la letra al 200 % o el móvil tumbado, el final de la frase se quedaba fuera.
        text = {
            Text(
                texto,
                Modifier.verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Boton(
                onClick = alConfirmar,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = if (destructivo) {
                    ButtonDefaults.buttonColors(containerColor = Conjunta.colores.negativo, contentColor = MaterialTheme.colorScheme.surface)
                } else {
                    coloresDeBoton()
                },
            ) { Text(confirmar) }
        },
        dismissButton = {
            BotonTexto(onClick = alCancelar, modifier = Modifier.heightIn(min = 48.dp)) { Text(cancelar) }
            if (otra != null) BotonTexto(onClick = otra.second, modifier = Modifier.heightIn(min = 48.dp)) { Text(otra.first) }
        },
    )
}

/**
 * Un diálogo con un formulario corto (pegar una clave, escribir una dirección): el mismo aspecto que [DialogoConfirmar],
 * con el [contenido] (una frase y sus campos) en medio y dos botones con el verbo de lo que hacen. El de confirmar se
 * apaga mientras no [activo]. Para escribir algo que se guarda de una vez; lo que se elige de una lista va en una
 * [HojaInferior].
 */
@Composable
fun DialogoFormulario(
    titulo: String,
    confirmar: String,
    alConfirmar: () -> Unit,
    cancelar: String,
    alCancelar: () -> Unit,
    activo: Boolean = true,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCancelar,
        containerColor = colorTarjeta(),
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(titulo, style = MaterialTheme.typography.headlineSmall) },
        // Con el teclado abierto queda poco alto: los campos se desplazan y los botones siguen a la vista.
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Espacio.m), content = contenido) },
        confirmButton = {
            Boton(onClick = alConfirmar, enabled = activo, modifier = Modifier.heightIn(min = 48.dp)) { Text(confirmar) }
        },
        dismissButton = { BotonTexto(onClick = alCancelar, modifier = Modifier.heightIn(min = 48.dp)) { Text(cancelar) } },
    )
}

/**
 * Un aviso de lo que acaba de pasar, abajo y encima de todo: una pastilla en la tinta invertida del tema, con una
 * acción opcional («Deshacer»). Con [cerrar] (lo que dice la cruz y lo que hace) se queda hasta que se descarta. Se anuncia a
 * los lectores de pantalla sin interrumpir.
 */
@Composable
fun AvisoBreve(texto: String, modifier: Modifier = Modifier, accion: Pair<String, () -> Unit>? = null, cerrar: Pair<String, () -> Unit>? = null) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = Espacio.margen, vertical = Espacio.s),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 6.dp,
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(start = Espacio.l, end = Espacio.xs).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(texto, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = Espacio.m))
            if (accion != null) {
                BotonTexto(onClick = accion.second, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)) {
                    Text(accion.first)
                }
            }
            if (cerrar != null) {
                IconButton(onClick = cerrar.second) {
                    Icon(painterResource(R.drawable.ic_quitar), contentDescription = cerrar.first, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
