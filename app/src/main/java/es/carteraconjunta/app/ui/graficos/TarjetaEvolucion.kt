package es.carteraconjunta.app.ui.graficos

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.suma
import java.time.LocalDate

/**
 * Cómo se pinta cada serie de [TarjetaEvolucion].
 *
 * Con [deLoAportado], sus valores son lo aportado acumulado y la serie cuenta desde el primer día del periodo: la línea
 * sale del valor de la primera serie ese día y sube con lo aportado después, y la frase dice lo aportado en el periodo.
 * Así la distancia entre las dos líneas es lo que ha hecho la bolsa, con la misma base que «Cómo va la bolsa».
 */
@Immutable
data class SerieEvolucion(
    val nombre: String,
    val color: Color,
    val conArea: Boolean = true,
    val discontinua: Boolean = false,
    val deLoAportado: Boolean = false,
)

/**
 * Un día del gráfico: un valor por serie. [aportado] es lo que se metió en ETF ese día (o desde el punto anterior, si
 * faltan días): si no es cero, el día lleva un punto pequeño en la primera línea y, al elegirlo, se dice cuánto.
 */
@Immutable
data class PuntoEvolucion(val fecha: LocalDate, val valores: List<Dinero>, val aportado: Dinero = Dinero.CERO)

/**
 * El dibujo de la frase que lleva encima (lo que vale la cartera, el patrimonio): cuánto ha cambiado en el periodo, el
 * gráfico, la leyenda si hay varias series y el selector 1M / 3M / 1A / Todo. [puntos] van ordenados por fecha. Con los
 * importes ocultos se queda la forma del gráfico.
 *
 * Lo de hoy ya lo dice la frase, así que no se repite. Al elegir un día, encima sale ese día con lo que había; el sitio de
 * esa línea está guardado desde el principio, para que el gráfico no salte bajo el dedo. Sin día elegido, ese sitio es de
 * [pie] (con qué precios se cuenta, por ejemplo), si se dice.
 *
 * El periodo elegido se recuerda en este móvil si la tarjeta tiene [clavePeriodo] (ver [Graficas]). Los días con
 * aportación ([PuntoEvolucion.aportado]) llevan su punto en la línea y su leyenda debajo del gráfico.
 *
 * Lo que ha cambiado en el periodo va en una frase en tinta ([textoCambioEnPeriodo]), nunca en `ChipVariacion`: un saldo, un
 * patrimonio o el valor de la cartera cambian también con lo que entra, sale o se aporta, y eso no es ganar ni perder.
 * [detalleCambio] dice qué lleva dentro (las cuentas); si no se dice y hubo aportaciones, la frase dice cuánto se aportó.
 * Con [diceDesdeCuando], si los datos empiezan después del principio del periodo, la frase dice desde qué día cuenta
 * («Ha bajado 15,76 € desde el 14 oct 2026») en vez de «en este periodo». El [titulo] solo lo oye quien usa un lector de
 * pantalla.
 */
@Composable
fun TarjetaEvolucion(
    titulo: String,
    series: List<SerieEvolucion>,
    puntos: List<PuntoEvolucion>,
    hoy: LocalDate,
    modifier: Modifier = Modifier,
    clavePeriodo: String? = null,
    pie: String? = null,
    detalleCambio: String? = null,
    diceDesdeCuando: Boolean = false,
) {
    val (periodo, elegirPeriodo) = recordarPeriodo(clavePeriodo, Periodo.entries, Periodo.TRIMESTRE) { it.name }
    val visibles = remember(puntos, periodo, hoy) { periodo.recortar(puntos, hoy) { it.fecha } }
    var seleccion by remember(visibles) { mutableStateOf<Int?>(null) }
    val marcas = remember(visibles) { visibles.indices.filter { visibles[it].aportado.centimos > 0 } }
    val lineas = remember(visibles, series) {
        series.mapIndexed { s, serie ->
            val valores = if (serie.deLoAportado && visibles.isNotEmpty()) {
                // Del valor del primer día, subiendo con lo aportado después.
                val base = visibles.first().valores[0].centimos - visibles.first().valores[s].centimos
                visibles.map { base + it.valores[s].centimos }
            } else {
                visibles.map { it.valores[s].centimos }
            }
            Linea(serie.nombre, valores, serie.color, serie.conArea, serie.discontinua)
        }
    }

    Tarjeta(modifier) {
        if (visibles.size < 2) {
            EstadoVacio(
                stringResource(R.string.diseno_sin_datos_titulo),
                stringResource(R.string.diseno_sin_datos_periodo),
                compacto = true,
            )
        } else {
            // Los datos empiezan dentro del periodo: se dice desde cuándo cuenta.
            val empiezaDespues = diceDesdeCuando && periodo.desde(hoy)?.let { puntos.first().fecha.isAfter(it) } == true
            val encima: @Composable (Int?) -> Unit = { dia -> Encima(series, visibles, dia, hoy, pie, detalleCambio, empiezaDespues) }
            // Se le guarda el sitio de un día elegido (el que más ocupa: uno con aportación) y no encoge al arrastrar.
            SinEncoger(visibles, Modifier.fillMaxWidth(), reserva = { encima(marcas.lastOrNull() ?: visibles.lastIndex) }) { encima(seleccion) }
            GraficoLineas(
                fechas = visibles.map { it.fecha },
                lineas = lineas,
                seleccion = seleccion,
                alSeleccionar = { seleccion = it },
                descripcion = descripcion(titulo, periodo, visibles),
                marcas = marcas,
                alSoltar = { seleccion = null },
            )
            // Las fechas del eje, sin año salvo si el periodo cruza de año.
            val (desdeEje, hastaEje) = Formato.extremos(visibles.first().fecha, visibles.last().fecha)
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

/**
 * Lo de encima del gráfico: con un día elegido ([dia]), cuál es y lo que había; sin él, [pie]. Después, lo que ha cambiado
 * hasta entonces y qué es cada línea, sin sus cifras, que ya están en la frase.
 */
@Composable
private fun Encima(
    series: List<SerieEvolucion>,
    visibles: List<PuntoEvolucion>,
    dia: Int?,
    hoy: LocalDate,
    pie: String?,
    detalleCambio: String?,
    empiezaDespues: Boolean,
) {
    val i = dia ?: visibles.lastIndex
    val punto = visibles[i]
    val inicio = visibles.first()
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (dia != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(Formato.fecha(punto.fecha, hoy), style = MaterialTheme.typography.bodyMedium, color = gris)
                    Text(punto.valores[0].enPantalla(), style = MaterialTheme.typography.labelLarge)
                    // Lo aportado ese día, con el mismo punto que lo marca en la línea.
                    if (punto.aportado.centimos > 0) MarcaAportacion(stringResource(R.string.diseno_aportado_dia, punto.aportado.enPantalla()), series[0].color)
                }
            } else if (pie != null) {
                Text(pie, style = MaterialTheme.typography.bodySmall, color = gris)
            }
            // Lo aportado entre el primer día del periodo y el elegido, que va dentro de lo que ha cambiado. Si hay una serie
            // de lo aportado, manda ella.
            val deLoAportado = series.indexOfFirst { it.deLoAportado }.takeIf { it >= 0 }
            val aportado = deLoAportado?.let { punto.valores[it] - inicio.valores[it] } ?: visibles.subList(1, i + 1).map { it.aportado }.suma()
            val detalle = when {
                // Qué lleva dentro el cambio es siempre lo mismo: con un día elegido no se repite.
                detalleCambio != null -> detalleCambio.takeIf { dia == null }
                aportado.centimos > 0 -> stringResource(R.string.diseno_cambio_con_aportado, aportado.enPantalla())
                aportado.centimos < 0 -> stringResource(R.string.diseno_cambio_con_vuelto, Dinero(-aportado.centimos).enPantalla())
                else -> null
            }
            Text(
                // «En este periodo»: sus fechas van en el eje, y la portada tiene su propio «desde».
                if (empiezaDespues && dia == null) {
                    textoCambio(inicio.valores[0], punto.valores[0], inicio.fecha, detalle)
                } else {
                    textoCambioEnPeriodo(inicio.valores[0], punto.valores[0], inicio.fecha, hasta = punto.fecha.takeIf { dia != null }, detalle = detalle)
                },
                style = MaterialTheme.typography.bodySmall,
                color = gris,
            )
        }
        if (series.size > 1) {
            FilaDeLeyenda { series.forEach { LeyendaDeLinea(it.nombre, it.color, it.discontinua) } }
        }
    }
}

/** Las [leyendas] de un gráfico, una detrás de otra; las que no caben bajan a la línea siguiente. */
@Composable
internal fun FilaDeLeyenda(leyendas: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) { leyendas() }
}

/** Una línea del gráfico en la leyenda: un trozo de ella, dibujado igual (a trazos si va a trazos), su nombre y, si hace falta, su cifra. */
@Composable
internal fun LeyendaDeLinea(nombre: String, color: Color, discontinua: Boolean = false, valor: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(width = 14.dp, height = 4.dp)) {
            drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), grosorDeLinea(discontinua).toPx(), pathEffect = if (discontinua) trazos() else null)
        }
        Text(nombre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (valor != null) Text(valor, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * El punto pequeño de un día con aportación, como va en la línea (su color con un aro del de la tarjeta), y su texto
 * al lado.
 */
@Composable
private fun MarcaAportacion(texto: String, color: Color, modifier: Modifier = Modifier, estilo: TextStyle = MaterialTheme.typography.labelMedium) {
    val fondo = MaterialTheme.colorScheme.background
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
