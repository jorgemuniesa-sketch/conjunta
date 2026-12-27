package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.ui.Espacio

/**
 * Lo que se dice donde aún no hay nada: qué va a salir ahí y cómo conseguirlo, alineado como el resto de la pantalla y, si
 * hay, con la acción que lo resuelve. Nunca un «no hay datos» a secas. El [icono] ya no se pinta: basta con decirlo.
 */
@Composable
fun EstadoVacio(
    titulo: String,
    texto: String,
    modifier: Modifier = Modifier,
    @DrawableRes @Suppress("UNUSED_PARAMETER") icono: Int? = null,
    accion: Pair<String, () -> Unit>? = null,
    compacto: Boolean = false,
) {
    Column(
        modifier.fillMaxWidth().padding(vertical = if (compacto) Espacio.s else Espacio.l),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(titulo, style = if (compacto) MaterialTheme.typography.titleSmall else MaterialTheme.typography.headlineSmall)
        Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        accion?.let { (etiqueta, alPulsar) ->
            Boton(onClick = alPulsar, modifier = Modifier.padding(top = Espacio.m)) { Text(etiqueta) }
        }
    }
}
