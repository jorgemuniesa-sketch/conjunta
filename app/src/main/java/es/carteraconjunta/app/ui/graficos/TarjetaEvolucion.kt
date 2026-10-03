package es.carteraconjunta.app.ui.graficos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.MarcaEstimado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import java.time.LocalDate

/** Cómo se pinta cada serie de [TarjetaEvolucion]. */
@Immutable
data class SerieEvolucion(val nombre: String, val color: Color, val conArea: Boolean = true, val discontinua: Boolean = false)

/** Un día del gráfico: un valor por serie y si alguno incluye participaciones estimadas. */
@Immutable
data class PuntoEvolucion(val fecha: LocalDate, val valores: List<Dinero>, val estimado: Boolean)

/**
 * Tarjeta con un gráfico de evolución: el valor del día elegido (el último si no se toca), su variación desde el principio
 * del periodo, el gráfico, la leyenda y el selector de periodo 1M / 3M / 1A / Todo. [puntos] van ordenados por fecha.
 * Con los importes ocultos se quedan la forma del gráfico y los porcentajes.
 */
@Composable
fun TarjetaEvolucion(
    titulo: String,
    series: List<SerieEvolucion>,
    puntos: List<PuntoEvolucion>,
    hoy: LocalDate,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    extra: (@Composable () -> Unit)? = null,
) {
    var periodo by rememberSaveable { mutableStateOf(Periodo.TRIMESTRE) }
    val visibles = remember(puntos, periodo, hoy) { periodo.recortar(puntos, hoy) { it.fecha } }
    var seleccion by remember(visibles) { mutableStateOf<Int?>(null) }
    val lineas = remember(visibles, series) {
        series.mapIndexed { s, serie ->
            Linea(serie.nombre, visibles.map { it.valores[s].centimos }, serie.color, serie.conArea, serie.discontinua)
        }
    }

    Tarjeta(modifier) {
        CabeceraSeccion(titulo, icono = R.drawable.ic_grafico, subtitulo = subtitulo)
        extra?.invoke()
        if (visibles.size < 2) {
            EstadoVacio(
                stringResource(R.string.diseno_sin_datos_titulo),
                stringResource(R.string.diseno_sin_datos_periodo),
                compacto = true,
            )
        } else {
            val i = seleccion ?: visibles.lastIndex
            val punto = visibles[i]
            val inicio = visibles.first()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    if (seleccion == null) stringResource(R.string.diseno_ultimo_dato, Formato.fecha(punto.fecha)) else Formato.fecha(punto.fecha),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Text(punto.valores[0].enPantalla(), style = MaterialTheme.typography.headlineSmall)
                    if (punto.estimado) MarcaEstimado()
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val v = Variacion.de(inicio.valores[0], punto.valores[0])
                    ChipVariacion(v.importe, v.porcentaje)
                    Text(
                        stringResource(R.string.diseno_desde, Formato.fecha(inicio.fecha)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (series.size > 1) Leyenda(series, punto)
            GraficoLineas(
                fechas = visibles.map { it.fecha },
                lineas = lineas,
                seleccion = seleccion,
                alSeleccionar = { seleccion = if (seleccion == it) null else it },
                descripcion = descripcion(titulo, periodo, visibles),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(Formato.fecha(inicio.fecha), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Formato.fecha(visibles.last().fecha), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SelectorPeriodo(periodo) { periodo = it }
        if (visibles.any { it.estimado }) {
            Text(stringResource(R.string.diseno_grafico_estimado), style = MaterialTheme.typography.bodySmall, color = Conjunta.colores.estimado)
        }
    }
}

@Composable
private fun Leyenda(series: List<SerieEvolucion>, punto: PuntoEvolucion) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        series.forEachIndexed { s, serie ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(serie.color))
                Text(serie.nombre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(punto.valores[s].enPantalla(), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** 1M / 3M / 1A / Todo; cada botón se anuncia con su nombre completo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectorPeriodo(actual: Periodo, alElegir: (Periodo) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Periodo.entries.forEachIndexed { i, p ->
            SegmentedButton(
                selected = actual == p,
                onClick = { alElegir(p) },
                shape = SegmentedButtonDefaults.itemShape(i, Periodo.entries.size),
                icon = {},
                modifier = Modifier.semantics { contentDescription = p.nombre },
            ) { Text(p.etiqueta, maxLines = 1) }
        }
    }
}

/** Resumen para lectores de pantalla: inicio, fin, máximo y mínimo de la primera serie. */
@Composable
private fun descripcion(titulo: String, periodo: Periodo, puntos: List<PuntoEvolucion>): String {
    if (LocalImportesOcultos.current) {
        return stringResource(
            R.string.diseno_grafico_resumen_oculto,
            titulo, periodo.nombre, Formato.fecha(puntos.first().fecha), Formato.fecha(puntos.last().fecha),
        )
    }
    val valores = puntos.map { it.valores[0] }
    return stringResource(
        R.string.diseno_grafico_resumen,
        titulo, periodo.nombre,
        valores.first().formatear(), Formato.fecha(puntos.first().fecha),
        valores.last().formatear(), Formato.fecha(puntos.last().fecha),
        valores.max().formatear(), valores.min().formatear(),
    )
}
