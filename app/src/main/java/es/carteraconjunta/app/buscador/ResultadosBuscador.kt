package es.carteraconjunta.app.buscador

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.busqueda.TotalesFiltro
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import java.time.LocalDate

/** Cifras de lo filtrado: cuántos, ingresos, gastos, invertido (si hay) y neto. */
@Composable
internal fun TarjetaTotales(t: TotalesFiltro) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                pluralStringResource(R.plurals.buscador_resultados, t.cantidad, t.cantidad),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Cifra(stringResource(R.string.buscador_ingresos), t.ingresos.formatear(), colorDe(t.ingresos))
            Cifra(stringResource(R.string.buscador_gastos), t.gastos.formatear(), null)
            if (t.invertido.centimos != 0L) Cifra(stringResource(R.string.buscador_invertido), t.invertido.formatear(), null)
            Cifra(stringResource(R.string.buscador_neto), conSigno(t.neto), colorDe(t.neto), destacada = true)
        }
    }
}

/** Cabecera de un día con su neto, o «Ordenados por importe» si la lista no va por fechas. */
@Composable
internal fun CabeceraGrupo(fecha: LocalDate?, neto: Dinero) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            fecha?.let(::nombreDia) ?: stringResource(R.string.buscador_resultados_por_importe),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (fecha != null) {
            Text(conSigno(neto), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FilaResultado(m: Movimiento, cuenta: Cuenta?, conFecha: Boolean, alTocar: () -> Unit) {
    val esTraspaso = m.categoria == Categoria.TRASPASO
    val detalle = listOfNotNull(
        if (conFecha) Fechas.corta(m.fecha) else null,
        cuenta?.let(::nombreCuenta),
        textoCategoria(m),
    ).joinToString(" · ")
    Card(Modifier.fillMaxWidth().clickable(onClick = alTocar)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(concepto(m), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    detalle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                conSigno(m.importe),
                style = MaterialTheme.typography.titleSmall,
                color = if (esTraspaso) MaterialTheme.colorScheme.onSurfaceVariant else colorDe(m.importe) ?: Color.Unspecified,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** Elegir la categoría de un movimiento; si se cambió a mano, también volver a la automática. */
@Composable
internal fun DialogoCategoria(
    m: Movimiento,
    alCerrar: () -> Unit,
    alElegir: (Categoria) -> Unit,
    alVolverAAutomatica: (() -> Unit)?,
) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(stringResource(R.string.buscador_cambiar_categoria)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${concepto(m)} · ${conSigno(m.importe)}", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(Categoria.entries, key = { it.id }) { cat ->
                        Row(
                            Modifier.fillMaxWidth().clickable { alElegir(cat) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = m.categoria == cat, onClick = { alElegir(cat) })
                            Text(cat.nombre, fontWeight = if (m.categoria == cat) FontWeight.Bold else null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (alVolverAAutomatica != null) {
                TextButton(onClick = alVolverAAutomatica) { Text(stringResource(R.string.buscador_volver_automatica)) }
            }
        },
        dismissButton = { TextButton(onClick = alCerrar) { Text(stringResource(R.string.buscador_cancelar)) } },
    )
}

@Composable
private fun textoCategoria(m: Movimiento): String {
    val actual = m.categoria ?: return stringResource(R.string.buscador_sin_categoria)
    return if (m.origenCategoria == OrigenCategoria.MANUAL) stringResource(R.string.buscador_a_mano, actual.nombre) else actual.nombre
}

/** La descripción; si no hay, la contraparte; si tampoco, «Sin concepto». */
@Composable
private fun concepto(m: Movimiento): String =
    m.descripcion.ifBlank { m.contraparte.orEmpty() }.ifBlank { stringResource(R.string.buscador_sin_concepto) }

@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color?, destacada: Boolean = false) {
    val estilo = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(Modifier.fillMaxWidth()) {
        Text(etiqueta, style = estilo, modifier = Modifier.weight(1f))
        Text(valor, style = estilo, color = color ?: Color.Unspecified)
    }
}

/** Verde si entra dinero, el color de error si sale; null si es cero. */
@Composable
private fun colorDe(importe: Dinero): Color? = when {
    importe.centimos > 0 -> if (isSystemInDarkTheme()) VERDE_OSCURO else VERDE
    importe.centimos < 0 -> MaterialTheme.colorScheme.error
    else -> null
}

private val VERDE = Color(0xFF2E7D32)
private val VERDE_OSCURO = Color(0xFF81C784)

private val MESES = listOf(
    "enero", "febrero", "marzo", "abril", "mayo", "junio",
    "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
)

/** `Viernes, 2 de octubre de 2026`. */
internal fun nombreDia(fecha: LocalDate): String =
    Fechas.DIAS[fecha.dayOfWeek.value - 1].replaceFirstChar { it.uppercaseChar() } +
        ", ${fecha.dayOfMonth} de ${MESES[fecha.monthValue - 1]} de ${fecha.year}"

/** `+1.234,56 €` si entra dinero, `-12,00 €` si sale. */
internal fun conSigno(importe: Dinero): String = (if (importe.centimos > 0) "+" else "") + importe.formatear()
