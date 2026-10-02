package es.carteraconjunta.app.analisis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.GastoRecurrente
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.YearMonth

/** Suscripciones, recibos y cuotas que se cobran cada mes en la vista, con su próximo cobro y lo que cuestan al año. */
@Composable
fun ListaSuscripciones(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier) {
    val mes = remember { YearMonth.from(AppConjunta.hoyMadridFecha()) }
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else ListaSuscripciones(analisis.recurrentes, modifier)
}

@Composable
fun ListaSuscripciones(recurrentes: List<GastoRecurrente>, modifier: Modifier = Modifier) {
    TarjetaAnalisis(stringResource(R.string.analisis_suscripciones_titulo), modifier) {
        if (recurrentes.isEmpty()) {
            Secundario(stringResource(R.string.analisis_sin_suscripciones))
        } else {
            val alMes = recurrentes.map { it.importe }.suma()
            val alAno = recurrentes.map { it.costeAnual }.suma()
            Text(
                stringResource(R.string.analisis_suscripciones_total, alMes.formatear(), alAno.formatear()),
                style = MaterialTheme.typography.titleSmall, color = ColoresAnalisis.peor(),
            )
            recurrentes.forEach { r -> FilaRecurrente(r, alMes) }
        }
    }
}

@Composable
private fun FilaRecurrente(r: GastoRecurrente, alMes: Dinero) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.nombre, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Secundario(
                    listOfNotNull(
                        r.categoria?.nombre,
                        stringResource(R.string.analisis_proximo_cobro, Fechas.corta(r.proximoCobro)),
                    ).joinToString(" · "),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(r.importe.formatear(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Secundario(stringResource(R.string.analisis_al_ano, r.costeAnual.formatear()))
            }
        }
        Barra(FormatoAnalisis.fraccion(r.importe, alMes), MaterialTheme.colorScheme.tertiary)
    }
}

/**
 * Todo el análisis del mes en una columna desplazable: resumen, ritmo de gasto, categorías, comercios, evolución
 * del año y suscripciones. Lista para usar como pestaña o como pantalla desde el resumen mensual. [antes] deja a
 * quien la usa poner tarjetas propias debajo del título (en Movimientos, los presupuestos y sus gráficos).
 */
@Composable
fun PantallaAnalisis(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    modifier: Modifier = Modifier,
    antes: (@Composable () -> Unit)? = null,
) {
    val analisis = recordarAnalisis(app, vista, mes).value
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.analisis_titulo_pantalla, FormatoAnalisis.mes(mes)),
            style = MaterialTheme.typography.headlineSmall,
        )
        antes?.invoke()
        if (analisis == null) {
            CargandoAnalisis()
        } else {
            ResumenMensual(analisis)
            GraficoGastoAcumulado(analisis.acumulado)
            RankingCategorias(analisis.resumen.categorias)
            TopComercios(analisis.comercios)
            EvolucionAnual(analisis.evolucion)
            ListaSuscripciones(app, vista)
        }
    }
}
