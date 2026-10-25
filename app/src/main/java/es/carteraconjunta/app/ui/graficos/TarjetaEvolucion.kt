package es.carteraconjunta.app.ui.graficos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.suma
import java.time.LocalDate

/** Cómo se pinta cada serie de [TarjetaEvolucion]. */
@Immutable
data class SerieEvolucion(val nombre: String, val color: Color, val conArea: Boolean = true, val discontinua: Boolean = false)

/**
 * Un día del gráfico: un valor por serie. [aportado] es lo que se metió en ETF ese día (o desde el punto anterior, si
 * faltan días): si no es cero, el día lleva un punto pequeño en la primera línea y, al elegirlo, se dice cuánto.
 */
@Immutable
data class PuntoEvolucion(val fecha: LocalDate, val valores: List<Dinero>, val aportado: Dinero = Dinero.CERO)

/**
 * Tarjeta con un gráfico de evolución: el valor del día elegido (el último si no se toca), su variación desde el principio
 * del periodo, el gráfico, la leyenda y el selector de periodo 1M / 3M / 1A / Todo. [puntos] van ordenados por fecha.
 * Con los importes ocultos se quedan la forma del gráfico y los porcentajes.
 *
 * El periodo elegido se recuerda en este móvil si la tarjeta tiene [clavePeriodo] (ver [Graficas]). Los días con
 * aportación ([PuntoEvolucion.aportado]) llevan su punto en la línea y su leyenda debajo del gráfico.
 *
 * Lo que ha cambiado en el periodo va en una frase en tinta ([textoCambioEnPeriodo]), nunca en `ChipVariacion`: un saldo, un
 * patrimonio o el valor de la cartera cambian también con lo que entra, sale o se aporta, y eso no es ganar ni perder.
 * [detalleCambio] dice qué lleva dentro (las cuentas); si no se dice y hubo aportaciones, la frase dice cuánto se aportó.
 * Con [cifraGrande] a false (cuando la cifra del último día ya está grande encima, en la portada), el valor va pequeño.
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
    clavePeriodo: String? = null,
    cifraGrande: Boolean = true,
    detalleCambio: String? = null,
) {
    val (periodo, elegirPeriodo) = recordarPeriodo(clavePeriodo, Periodo.entries, Periodo.TRIMESTRE) { it.name }
    val visibles = remember(puntos, periodo, hoy) { periodo.recortar(puntos, hoy) { it.fecha } }
    var seleccion by remember(visibles) { mutableStateOf<Int?>(null) }
    val marcas = remember(visibles) { visibles.indices.filter { visibles[it].aportado.centimos > 0 } }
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
            // Lo de encima del gráfico no encoge al arrastrar: el gráfico no se mueve bajo el dedo.
            SinEncoger(visibles, Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                    Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (seleccion == null) stringResource(R.string.diseno_ultimo_dato, Formato.fecha(punto.fecha, hoy)) else Formato.fecha(punto.fecha, hoy),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // Lo aportado ese día, con el mismo punto que lo marca en la línea.
                            if (punto.aportado.centimos > 0) {
                                MarcaAportacion(stringResource(R.string.diseno_aportado_dia, punto.aportado.enPantalla()), series[0].color)
                            }
                        }
                        when {
                            cifraGrande -> TextoImporte(punto.valores[0].enPantalla(), estilo = MaterialTheme.typography.headlineMedium)
                            // Pequeña: la grande ya está en la portada. Con varias series la dice la leyenda.
                            series.size == 1 -> Text(punto.valores[0].enPantalla(), style = MaterialTheme.typography.titleMedium)
                        }
                        // Lo aportado entre el primer día del periodo y el elegido, que va dentro de lo que ha cambiado.
                        val aportado = visibles.subList(1, i + 1).map { it.aportado }.suma()
                        Text(
                            // «En este periodo»: sus fechas van en el eje, y la portada tiene su propio «desde».
                            textoCambioEnPeriodo(
                                inicio.valores[0],
                                punto.valores[0],
                                inicio.fecha,
                                hasta = punto.fecha.takeIf { seleccion != null },
                                detalle = detalleCambio ?: if (aportado.centimos > 0) stringResource(R.string.diseno_cambio_con_aportado, aportado.enPantalla()) else null,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (series.size > 1) Leyenda(series, punto)
                }
            }
            GraficoLineas(
                fechas = visibles.map { it.fecha },
                lineas = lineas,
                seleccion = seleccion,
                alSeleccionar = { seleccion = if (seleccion == it) null else it },
                descripcion = descripcion(titulo, periodo, visibles),
                marcas = marcas,
            )
            // Las fechas del eje, sin año salvo si el periodo cruza de año.
            val (desdeEje, hastaEje) = Formato.extremos(inicio.fecha, visibles.last().fecha)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(desdeEje, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Qué es el punto pequeño de la línea, solo si hay alguno (y la descripción del gráfico dice cuántos hay).
                if (marcas.isNotEmpty()) {
                    MarcaAportacion(
                        stringResource(R.string.diseno_aportacion_leyenda),
                        series[0].color,
                        Modifier.padding(horizontal = Espacio.s),
                        estilo = MaterialTheme.typography.labelSmall,
                    )
                }
                Text(
                    hastaEje,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                )
            }
        }
        SelectorPeriodo(periodo, elegirPeriodo)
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

/**
 * El punto pequeño de un día con aportación, como va en la línea (su color con un aro del de la tarjeta), y su texto
 * al lado.
 */
@Composable
private fun MarcaAportacion(texto: String, color: Color, modifier: Modifier = Modifier, estilo: TextStyle = MaterialTheme.typography.labelMedium) {
    val fondo = colorTarjeta()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.xs)) {
        Box(
            Modifier
                .size(RADIO_MARCA * 2 + 2.5.dp)
                .clip(CircleShape)
                .background(fondo)
                .padding(1.25.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(texto, style = estilo, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 1M / 3M / 1A / Todo, en un [Segmentado]; cada opción se anuncia con su nombre completo. */
@Composable
fun SelectorPeriodo(actual: Periodo, alElegir: (Periodo) -> Unit) {
    Segmentado(
        opciones = Periodo.entries.map { it.etiqueta },
        elegida = Periodo.entries.indexOf(actual),
        alElegir = { alElegir(Periodo.entries[it]) },
        descripciones = Periodo.entries.map { it.nombre },
    )
}

/**
 * Resumen para lectores de pantalla: inicio, fin, máximo y mínimo de la primera serie y, si los hay, cuántos días hubo
 * aportaciones y cuánto sumaron (los puntos pequeños de la línea).
 */
@Composable
private fun descripcion(titulo: String, periodo: Periodo, puntos: List<PuntoEvolucion>): String {
    val ocultos = LocalImportesOcultos.current
    val conAportacion = puntos.filter { it.aportado.centimos > 0 }
    val aportaciones = when {
        conAportacion.isEmpty() -> null
        ocultos -> pluralStringResource(R.plurals.diseno_grafico_aportaciones_oculto, conAportacion.size, conAportacion.size)
        else -> pluralStringResource(
            R.plurals.diseno_grafico_aportaciones,
            conAportacion.size,
            conAportacion.size,
            conAportacion.map { it.aportado }.suma().formatear(),
        )
    }
    val resumen = if (ocultos) {
        stringResource(
            R.string.diseno_grafico_resumen_oculto,
            titulo, periodo.nombre, Formato.fecha(puntos.first().fecha), Formato.fecha(puntos.last().fecha),
        )
    } else {
        val valores = puntos.map { it.valores[0] }
        stringResource(
            R.string.diseno_grafico_resumen,
            titulo, periodo.nombre,
            valores.first().formatear(), Formato.fecha(puntos.first().fecha),
            valores.last().formatear(), Formato.fecha(puntos.last().fecha),
            valores.max().formatear(), valores.min().formatear(),
        )
    }
    return listOfNotNull(resumen, aportaciones).joinToString(" ")
}
