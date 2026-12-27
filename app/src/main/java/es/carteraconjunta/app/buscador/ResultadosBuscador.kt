package es.carteraconjunta.app.buscador

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.movimientos.CabeceraDia
import es.carteraconjunta.app.movimientos.FilaMovimiento
import es.carteraconjunta.app.movimientos.tramoDeTarjeta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.busqueda.TotalesFiltro
import es.carteraconjunta.core.etiquetas.Anotacion
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate

/**
 * Cifras de lo filtrado: cuántos, ingresos, gastos y neto, y lo invertido aparte, si hay. Con [alEtiquetar], debajo, el
 * botón de poner una etiqueta a todos a la vez.
 */
@Composable
internal fun TarjetaTotales(t: TotalesFiltro, modifier: Modifier = Modifier, alEtiquetar: (() -> Unit)? = null) {
    Column(modifier) {
        CabeceraSeccion(pluralStringResource(R.plurals.buscador_resultados, t.cantidad, t.cantidad))
        Cifras(
            listOf(
                Cifra(stringResource(R.string.buscador_ingresos), conSigno(t.ingresos)),
                Cifra(stringResource(R.string.buscador_gastos), conSigno(-t.gastos)),
                Cifra(stringResource(R.string.buscador_neto), conSigno(t.neto)),
            ),
        )
        // Lo invertido no es un gasto: va aparte.
        if (t.invertido.centimos != 0L) {
            Text(
                stringResource(R.string.buscador_invertido_aparte, t.invertido.formatear()),
                Modifier.padding(top = Espacio.m),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (alEtiquetar != null) {
            BotonTexto(alEtiquetar, Modifier.offset(x = (-8).dp).heightIn(min = 48.dp)) {
                Text(
                    pluralStringResource(R.plurals.buscador_etiquetar, t.cantidad, t.cantidad),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.Underline,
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
            modifier = modifier.semantics { heading() },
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
