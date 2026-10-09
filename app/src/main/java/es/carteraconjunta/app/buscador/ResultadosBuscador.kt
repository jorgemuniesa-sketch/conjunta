package es.carteraconjunta.app.buscador

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.movimientos.LineaAnotacion
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.busqueda.TotalesFiltro
import es.carteraconjunta.core.categorias.SegunElBanco
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import java.time.LocalDate

/**
 * Cifras de lo filtrado: cuántos, ingresos, gastos, invertido (si hay) y neto. Con [alEtiquetar], debajo, el botón de
 * poner una etiqueta a todos a la vez.
 */
@Composable
internal fun TarjetaTotales(t: TotalesFiltro, alEtiquetar: (() -> Unit)? = null) {
    Tarjeta(separacion = 4.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        if (alEtiquetar != null) {
            HorizontalDivider(Modifier.padding(top = Espacio.xs), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TextButton(onClick = alEtiquetar, modifier = Modifier.offset(x = -Espacio.m)) {
                Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    pluralStringResource(R.plurals.buscador_etiquetar, t.cantidad, t.cantidad),
                    Modifier.padding(start = Espacio.s),
                )
            }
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

/** Un resultado: lo mismo que una fila de la lista del mes, con la fecha si la lista no va por días. */
@Composable
internal fun FilaResultado(m: Movimiento, cuenta: Cuenta?, anotacion: Anotacion?, conFecha: Boolean, alTocar: () -> Unit) {
    val detalle = listOfNotNull(
        if (conFecha) Fechas.corta(m.fecha) else null,
        cuenta?.let(::nombreCuenta),
        textoCategoria(m),
    ).joinToString(" · ")
    Tarjeta(alTocar = alTocar, relleno = 0.dp) {
        Row(
            Modifier.padding(horizontal = Espacio.l, vertical = Espacio.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCategoria(m.categoria)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(concepto(m), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    detalle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (anotacion != null && !anotacion.vacia) LineaAnotacion(anotacion)
            }
            Text(
                conSigno(m.importe),
                style = MaterialTheme.typography.titleSmall,
                // Un traspaso o una inversión no son un gasto ni un ingreso: el dinero solo cambia de sitio.
                color = if (Totales.cambiaDeSitio(m)) MaterialTheme.colorScheme.onSurfaceVariant else colorDe(m.importe) ?: Color.Unspecified,
            )
        }
    }
}

@Composable
private fun textoCategoria(m: Movimiento): String {
    val actual = m.categoria ?: return stringResource(R.string.buscador_sin_categoria)
    return if (m.origenCategoria == OrigenCategoria.MANUAL) stringResource(R.string.buscador_a_mano, actual.nombre) else actual.nombre
}

/** La descripción; si no hay, la contraparte; si tampoco, «Sin concepto». */
@Composable
private fun concepto(m: Movimiento): String =
    m.descripcion.ifBlank { m.contraparte.orEmpty() }.ifBlank { SegunElBanco.concepto(m).orEmpty() }
        .ifBlank { stringResource(R.string.buscador_sin_concepto) }

@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color?, destacada: Boolean = false) {
    val estilo = if (destacada) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(Modifier.fillMaxWidth()) {
        Text(etiqueta, style = estilo, modifier = Modifier.weight(1f))
        Text(valor, style = estilo, color = color ?: Color.Unspecified)
    }
}

/** Los colores de la app para lo que entra y lo que sale, como en la lista del mes; null si es cero. */
@Composable
private fun colorDe(importe: Dinero): Color? = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> null
}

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
