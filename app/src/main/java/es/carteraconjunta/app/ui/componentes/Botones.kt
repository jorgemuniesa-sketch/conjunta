package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Noche

/*
 * Los botones de la app, los cuatro con las mismas esquinas y al menos 48 dp de alto. En una pantalla hay como mucho un
 * [Boton]; los demás bajan de peso.
 */

/** Lo que toca hacer aquí: un bloque del color de la vista. */
@Composable
fun Boton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = coloresDeBoton(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(onClick, modifier.heightIn(min = 54.dp), enabled, CircleShape, colors, contentPadding = contentPadding, content = content)
}

/** Los de un [Boton]: el bloque de la vista con el texto en [Noche], en los dos temas. */
@Composable
@ReadOnlyComposable
fun coloresDeBoton(): ButtonColors = ButtonColors(
    containerColor = Conjunta.colores.bloque,
    contentColor = Noche,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** La otra cosa que se puede hacer: una pastilla discreta. */
@Composable
fun BotonContorno(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 54.dp),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = colorDePieza(), contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = contentPadding,
        content = content,
    )
}

/** Una acción dentro de una fila o debajo de una lista: una pastilla baja, con su icono si lo tiene. */
@Composable
fun BotonPequeno(texto: String, modifier: Modifier = Modifier, @DrawableRes icono: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 40.dp),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = colorDePieza(), contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
    ) {
        if (icono != null) Icon(painterResource(icono), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
        Text(texto, style = MaterialTheme.typography.labelLarge)
    }
}

/** Algo que se puede hacer al lado de un texto: sin caja, en el color de la vista. */
@Composable
fun BotonTexto(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(onClick, modifier, enabled, CircleShape, colors, contentPadding = contentPadding, content = content)
}
