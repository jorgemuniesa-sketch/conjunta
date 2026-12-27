package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.HojaInferior
import es.carteraconjunta.app.ui.graficos.Formato
import java.time.YearMonth

/** Los meses de un año, de cuatro en cuatro: así caben con la letra grande. */
private const val POR_FILA = 4

/**
 * Todos los meses que se pueden mirar, del [primero] con movimientos al [actual], por años y del más reciente al más antiguo:
 * dos toques en vez de ir de uno en uno con las flechas. El [elegido] va relleno.
 */
@Composable
internal fun HojaMeses(elegido: YearMonth, primero: YearMonth, actual: YearMonth, alElegir: (YearMonth) -> Unit, alCerrar: () -> Unit) {
    HojaInferior(alCerrar = alCerrar, titulo = stringResource(R.string.movimientos_elegir_mes), desplazable = true) {
        (actual.year downTo primero.year).forEach { ano ->
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    ano.toString(),
                    Modifier.padding(top = Espacio.s).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                (1..12).map { YearMonth.of(ano, it) }.chunked(POR_FILA).forEach { fila ->
                    if (fila.any { it in primero..actual }) {
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(Espacio.xs)) {
                            fila.forEach { mes ->
                                if (mes in primero..actual) CasillaMes(mes, mes == elegido, Modifier.weight(1f)) { alElegir(mes) } else Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CasillaMes(mes: YearMonth, elegido: Boolean, modifier: Modifier, alElegir: () -> Unit) {
    val nombre = nombreMes(mes)
    Box(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (elegido) MaterialTheme.colorScheme.primary else Color.Transparent)
            .selectable(selected = elegido, role = Role.RadioButton, onClick = alElegir)
            .semantics { contentDescription = nombre }
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            Formato.mesCorto(mes),
            Modifier.clearAndSetSemantics {},
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (elegido) FontWeight.SemiBold else FontWeight.Normal,
            color = if (elegido) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
