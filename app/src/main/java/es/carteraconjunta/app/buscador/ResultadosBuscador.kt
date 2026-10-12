package es.carteraconjunta.app.buscador

import es.carteraconjunta.core.categorias.Concepto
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
import es.carteraconjunta.app.movimientos.CabeceraDia
import es.carteraconjunta.app.movimientos.FilaMovimiento
import es.carteraconjunta.app.movimientos.tramoDeTarjeta
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.Separador
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.busqueda.TotalesFiltro
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import java.time.LocalDate

/**
 * Cifras de lo filtrado: cuántos, ingresos, gastos, invertido (si hay) y neto, en filas con las cifras a la derecha. Con
 * [alEtiquetar], debajo, el botón de poner una etiqueta a todos a la vez.
 */
@Composable
internal fun TarjetaTotales(t: TotalesFiltro, modifier: Modifier = Modifier, alEtiquetar: (() -> Unit)? = null) {
    Tarjeta(modifier, separacion = Espacio.s) {
        Text(
            pluralStringResource(R.plurals.buscador_resultados, t.cantidad, t.cantidad),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilaDato(stringResource(R.string.buscador_ingresos), t.ingresos.formatear(), color = colorDe(t.ingresos) ?: Color.Unspecified)
        FilaDato(stringResource(R.string.buscador_gastos), t.gastos.formatear())
        if (t.invertido.centimos != 0L) FilaDato(stringResource(R.string.buscador_invertido), t.invertido.formatear())
        Separador(Modifier.padding(vertical = Espacio.xs))
        FilaDato(stringResource(R.string.buscador_neto), conSigno(t.neto), color = colorDe(t.neto) ?: Color.Unspecified, destacada = true)
        if (alEtiquetar != null) {
            TextButton(onClick = alEtiquetar, modifier = Modifier.offset(x = -Espacio.m).heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_almohadilla), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    pluralStringResource(R.plurals.buscador_etiquetar, t.cantidad, t.cantidad),
                    Modifier.padding(start = Espacio.s),
                )
            }
        }
    }
}

/** Cabecera de un día con su neto (la misma que en la lista del mes), o «Ordenados por importe» si la lista no va por fechas. */
@Composable
internal fun CabeceraGrupo(fecha: LocalDate?, neto: Dinero, modifier: Modifier = Modifier) {
    if (fecha != null) {
        CabeceraDia(fecha, modifier, total = conSigno(neto))
    } else {
        Text(
            stringResource(R.string.buscador_resultados_por_importe),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(horizontal = Espacio.xs).semantics { heading() },
        )
    }
}

/**
 * Un resultado: la misma fila que en la lista del mes ([FilaMovimiento]), con la fecha delante si la lista no va por
 * días. Cada fila es un trozo de la tarjeta de su día ([primera] y [ultima] dicen dónde van las esquinas), para que la
 * lista perezosa pinte solo lo que se ve.
 */
@Composable
internal fun FilaResultado(
    m: Movimiento,
    cuenta: Cuenta?,
    anotacion: Anotacion?,
    conFecha: Boolean,
    primera: Boolean = true,
    ultima: Boolean = true,
    alTocar: () -> Unit,
) {
    FilaMovimiento(
        m,
        cuenta,
        anotacion,
        Modifier.tramoDeTarjeta(primera, ultima),
        delante = if (conFecha) Fechas.corta(m.fecha) else null,
        alTocar = alTocar,
    )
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
