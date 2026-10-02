package es.carteraconjunta.app.cartera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Decimales
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate

/** Pestaña Inicio: patrimonio y cartera de la vista elegida, por ETF, y evolución con las fotos diarias. */
@Composable
internal fun PanelInicio(app: AppConjunta, modifier: Modifier = Modifier) {
    val datos by app.panel.datos.collectAsStateWithLifecycle(DatosPanel())
    var vista by rememberSaveable { mutableStateOf(Vista.TOTAL) }
    var conEstimaciones by rememberSaveable { mutableStateOf(true) }
    val hoy = remember { AppConjunta.hoyMadridFecha() }

    LaunchedEffect(Unit) { ProgramacionCartera.alAbrir(app) }

    val valoracion = remember(datos, conEstimaciones) { Panel.valorar(datos, hoy, conEstimaciones) }
    val cifras = remember(valoracion, datos.cuentas, vista) { Panel.cifras(valoracion, datos.cuentas, vista, datos.nombres) }
    val serie = remember(datos.fotos, vista) { Panel.serie(datos.fotos, vista) }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SelectorVista(vista, { app.preferencias.nombre(it) }) { vista = it }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.panel_patrimonio), style = MaterialTheme.typography.labelLarge)
                Text(cifras.patrimonio.formatear(), style = MaterialTheme.typography.headlineMedium)
                Cifra(stringResource(R.string.panel_cuentas), cifras.efectivo.formatear())
                if (cifras.conCartera) {
                    Cifra(stringResource(R.string.panel_cartera), cifras.valor.formatear())
                    Cifra(stringResource(R.string.panel_invertido), cifras.invertido.formatear())
                    Cifra(stringResource(R.string.panel_ganancia), Panel.conSigno(cifras.ganancia), cifras.ganancia)
                    Cifra(stringResource(R.string.panel_rentabilidad), Panel.porcentaje(cifras.rentabilidad), cifras.ganancia)
                }
                if (cifras.estimada) {
                    Text(
                        stringResource(R.string.panel_estimado),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.panel_con_estimaciones), Modifier.weight(1f))
            Switch(checked = conEstimaciones, onCheckedChange = { conEstimaciones = it })
        }

        Text(stringResource(R.string.panel_por_etf), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        when {
            !cifras.conCartera -> Apagado(stringResource(R.string.panel_sin_cartera))
            cifras.etfs.isEmpty() && cifras.sinAsignar == Dinero.CERO -> Apagado(stringResource(R.string.panel_sin_etf))
        }
        cifras.etfs.forEach { FilaPanelEtf(it) }
        if (cifras.sinAsignar != Dinero.CERO) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.panel_sin_asignar), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(cifras.sinAsignar.formatear(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (cifras.conCartera) {
            Text(stringResource(R.string.panel_evolucion), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (serie.size < 2) Apagado(stringResource(R.string.panel_sin_fotos)) else Grafico(serie)
        }
    }
}

@Composable
private fun SelectorVista(actual: Vista, nombre: (Persona) -> String, alElegir: (Vista) -> Unit) {
    val etiquetas = mapOf(
        Vista.P1 to nombre(Persona.P1),
        Vista.P2 to nombre(Persona.P2),
        Vista.CONJUNTA to stringResource(R.string.panel_conjunta),
        Vista.TOTAL to stringResource(R.string.panel_total),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Vista.entries.forEach { v ->
            FilterChip(selected = actual == v, onClick = { alElegir(v) }, label = { Text(etiquetas.getValue(v)) })
        }
    }
}

@Composable
private fun Cifra(etiqueta: String, valor: String, signo: Dinero? = null) {
    Row(Modifier.fillMaxWidth()) {
        Text(etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        ConSigno(valor, signo)
    }
}

/** Verde si gana, rojo si pierde. */
@Composable
private fun ConSigno(valor: String, signo: Dinero?) {
    val color = when {
        signo == null || signo.centimos == 0L -> MaterialTheme.colorScheme.onSurface
        signo.centimos > 0 -> VERDE
        else -> MaterialTheme.colorScheme.error
    }
    Text(valor, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
private fun FilaPanelEtf(fila: FilaEtf) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                Text(fila.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(fila.valor.formatear(), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                stringResource(R.string.panel_etf_detalle, Decimales.formatear(fila.participaciones), fila.invertido.formatear()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                val marcas = listOfNotNull(
                    stringResource(R.string.panel_a_coste).takeIf { fila.sinPrecio },
                    stringResource(R.string.panel_estimada).takeIf { fila.estimada },
                ).joinToString(" · ")
                Text(marcas, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                ConSigno("${Panel.conSigno(fila.ganancia)} (${Panel.porcentaje(fila.rentabilidad)})", fila.ganancia)
            }
        }
    }
}

@Composable
private fun Grafico(serie: List<Pair<LocalDate, Dinero>>) {
    val puntos = remember(serie) { Panel.puntos(serie) }
    val color = MaterialTheme.colorScheme.primary
    val descripcion = stringResource(R.string.panel_grafico, Fechas.corta(serie.first().first), Fechas.corta(serie.last().first))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(serie.maxOf { it.second }.formatear(), style = MaterialTheme.typography.labelSmall)
            Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = descripcion }) {
                val camino = Path()
                puntos.forEachIndexed { i, (x, y) ->
                    val p = Offset(x * size.width, (1f - y) * size.height)
                    if (i == 0) camino.moveTo(p.x, p.y) else camino.lineTo(p.x, p.y)
                }
                drawPath(camino, color, style = Stroke(width = 2.dp.toPx()))
            }
            Text(serie.minOf { it.second }.formatear(), style = MaterialTheme.typography.labelSmall)
            Row {
                Text(Fechas.corta(serie.first().first), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                Text(Fechas.corta(serie.last().first), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Apagado(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val VERDE = Color(0xFF2E7D32)
