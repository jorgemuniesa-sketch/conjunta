package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.core.Dinero

/**
 * De qué está hecho un patrimonio, igual en la portada de Inicio y en la pantalla del patrimonio: una barra con lo que
 * hay en las cuentas y en la cartera y debajo una fila por parte, cada una con su punto del color de la barra
 * (`Conjunta.colores.cuentas` y `cartera`, los mismos de los gráficos), su nombre («Cuentas», «Cartera») y su cifra.
 * Lo que va con la cartera (su ganancia, que es suya y no del patrimonio) se pone en [deLaCartera], justo debajo de su
 * fila.
 *
 * Sin cartera (la vista conjunta) todo está en las cuentas: no hay nada que componer y no pinta nada. La barra no lleva
 * cifras: con los importes ocultos se queda.
 */
@Composable
fun ComposicionPatrimonio(
    cuentas: Dinero,
    cartera: Dinero?,
    modifier: Modifier = Modifier,
    deLaCartera: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (cartera == null) return
    val c = Conjunta.colores
    val enCuentas = cuentas.centimos.coerceAtLeast(0)
    val enCartera = cartera.centimos.coerceAtLeast(0)
    val total = (enCuentas + enCartera).toFloat()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        if (total > 0f) {
            BarraComposicion(listOf(enCuentas / total to c.cuentas, enCartera / total to c.cartera), Modifier.padding(bottom = Espacio.xs))
        }
        FilaParte(stringResource(R.string.diseno_parte_cuentas), cuentas.enPantalla(), c.cuentas)
        FilaParte(stringResource(R.string.diseno_parte_cartera), cartera.enPantalla(), c.cartera)
        if (deLaCartera != null) {
            // Con la sangría del nombre: se lee como parte de la fila de la cartera.
            Column(Modifier.padding(start = SANGRIA), verticalArrangement = Arrangement.spacedBy(Espacio.xs), content = deLaCartera)
        }
    }
}

/** Una parte: su punto, su nombre en tinta secundaria y su cifra a la derecha, en medio peso. Se lee junta. */
@Composable
private fun FilaParte(nombre: String, valor: String, punto: Color) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.s),
    ) {
        Box(Modifier.size(TAMANO_PUNTO).clip(CircleShape).background(punto))
        Text(nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Acompaña a la cifra grande, no compite con ella.
        Text(
            valor,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
        )
    }
}

private val TAMANO_PUNTO = 8.dp

/** Donde empieza el nombre de una parte: el punto y su separación. */
private val SANGRIA = TAMANO_PUNTO + Espacio.s
