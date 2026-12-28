package es.carteraconjunta.app.ui.componentes

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio

/**
 * Lo que se dice donde aún no hay nada: qué va a salir ahí y cómo conseguirlo y, si hay, la acción que lo resuelve. Nunca un
 * «no hay datos» a secas. Ocupa su propia tarjeta, con un icono grande; [compacto], solo el texto, para un hueco pequeño.
 */
@Composable
fun EstadoVacio(
    titulo: String,
    texto: String,
    modifier: Modifier = Modifier,
    accion: Pair<String, () -> Unit>? = null,
    compacto: Boolean = false,
    @DrawableRes icono: Int = R.drawable.ic_marca,
) {
    if (compacto) {
        Column(modifier.fillMaxWidth().padding(vertical = Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(titulo, style = MaterialTheme.typography.titleSmall)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            accion?.let { (etiqueta, alPulsar) -> Boton(onClick = alPulsar, modifier = Modifier.padding(top = Espacio.s)) { Text(etiqueta) } }
        }
        return
    }
    Tarjeta(modifier, separacion = Espacio.s) {
        Column(Modifier.fillMaxWidth().padding(vertical = Espacio.l), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            FichaIcono(icono, Conjunta.colores.bloque, Modifier.padding(bottom = Espacio.s), lado = 72.dp)
            Text(titulo, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            accion?.let { (etiqueta, alPulsar) -> Boton(onClick = alPulsar, modifier = Modifier.padding(top = Espacio.m)) { Text(etiqueta) } }
        }
    }
}
