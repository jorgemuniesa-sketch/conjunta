package es.carteraconjunta.app.analisis

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.componentes.TextoImporte
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.EvolucionAnual as DatosEvolucion
import es.carteraconjunta.core.analisis.GastoAcumulado
import es.carteraconjunta.core.modelo.Vista
import java.time.YearMonth

/** Gasto acumulado del mes frente al mes anterior, con la previsión a fin de mes punteada. */
@Composable
fun GraficoGastoAcumulado(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else GraficoGastoAcumulado(analisis.acumulado, modifier)
}

@Composable
fun GraficoGastoAcumulado(acumulado: GastoAcumulado, modifier: Modifier = Modifier) {
    val actualColor = MaterialTheme.colorScheme.primary
    val anteriorColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val rejilla = Conjunta.colores.trazo
    val proyeccion = acumulado.proyeccion?.takeIf { acumulado.actual.size < acumulado.diasMes }
    val maximo = listOfNotNull(acumulado.actual.lastOrNull(), acumulado.anterior.lastOrNull(), proyeccion?.estimada)
        .maxOrNull()?.takeIf { it.centimos > 0 } ?: Dinero(1)
    val descripcion = stringResource(
        R.string.analisis_grafico_acumulado_desc,
        (acumulado.actual.lastOrNull() ?: Dinero.CERO).formatear(),
        (acumulado.anterior.lastOrNull() ?: Dinero.CERO).formatear(),
    )
    val progreso = remember(acumulado) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Animacion.GRAFICO, easing = Animacion.Llegada)) }
    TarjetaAnalisis(stringResource(R.string.analisis_ritmo_titulo), modifier, icono = R.drawable.ic_grafico) {
        Text(FormatoAnalisis.eurosRedondos(maximo), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = descripcion }) {
            rejillaHorizontal(rejilla)
            val dias = acumulado.diasMes
            // Se dibuja de izquierda a derecha al aparecer, como los demás gráficos de la app.
            clipRect(right = size.width * progreso.value + 4.dp.toPx()) {
                linea(acumulado.anterior.take(dias), dias, maximo, anteriorColor, ancho = 1.75.dp.toPx())
                area(acumulado.actual, dias, maximo, actualColor)
                linea(acumulado.actual, dias, maximo, actualColor, ancho = 2.25.dp.toPx())
            }
            if (proyeccion != null && acumulado.actual.isNotEmpty()) {
                val desde = punto(acumulado.actual.size - 1, dias, acumulado.actual.last(), maximo)
                val hasta = punto(dias - 1, dias, proyeccion.estimada, maximo)
                drawLine(
                    actualColor, desde, hasta, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
                )
                drawCircle(actualColor, 4.dp.toPx(), desde)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("1", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(acumulado.diasMes.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Leyenda(actualColor, stringResource(R.string.analisis_este_mes))
            Leyenda(anteriorColor, stringResource(R.string.analisis_mes_anterior))
            if (proyeccion != null) Leyenda(actualColor, stringResource(R.string.analisis_prevision), punteada = true)
        }
    }
}

/** Barras de ingresos y gastos de los últimos 12 meses y la línea del ahorro. */
@Composable
fun EvolucionAnual(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val analisis = recordarAnalisis(app, vista, mes).value
    if (analisis == null) CargandoAnalisis(modifier) else EvolucionAnual(analisis.evolucion, modifier)
}

@Composable
fun EvolucionAnual(evolucion: DatosEvolucion, modifier: Modifier = Modifier) {
    val verde = ColoresAnalisis.mejor()
    val rojo = ColoresAnalisis.peor()
    // La línea del ahorro en tinta: el pino se confundía con el verde de los ingresos.
    val linea = MaterialTheme.colorScheme.onSurface
    val eje = Conjunta.colores.trazo
    val progreso = remember(evolucion) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Animacion.GRAFICO, easing = Animacion.Llegada)) }
    val meses = evolucion.meses
    val maximo = meses.flatMap { listOf(it.ingresos, it.gastos) }.maxOrNull()?.takeIf { it.centimos > 0 } ?: Dinero(1)
    val descripcion = stringResource(
        R.string.analisis_evolucion_desc, evolucion.ingresos.formatear(), evolucion.gastos.formatear(),
    )
    TarjetaAnalisis(stringResource(R.string.analisis_evolucion_titulo), modifier, icono = R.drawable.ic_grafico) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.l)) {
            // Con su signo, como «Este mes»: lo que entra con «+» y lo que sale con «−».
            Cifra(stringResource(R.string.analisis_ingresos), FormatoAnalisis.eurosRedondosConSigno(evolucion.ingresos), ColoresAnalisis.deSigno(evolucion.ingresos))
            Cifra(stringResource(R.string.analisis_gastos), FormatoAnalisis.eurosRedondosConSigno(-evolucion.gastos), ColoresAnalisis.deSigno(-evolucion.gastos))
            Cifra(
                stringResource(R.string.analisis_tasa_ahorro),
                evolucion.tasaAhorro?.let(FormatoAnalisis::porcentaje) ?: stringResource(R.string.analisis_sin_dato),
                ColoresAnalisis.deTono(FormatoAnalisis.tono(evolucion.ahorro, masEsMejor = true)),
            )
        }
        Text(FormatoAnalisis.eurosRedondos(maximo), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = descripcion }) {
            val hueco = size.width / meses.size
            val barra = hueco * 0.3f
            val radio = CornerRadius(barra / 2f)
            val crece = progreso.value
            // El cero va abajo; un ahorro negativo se queda pegado al eje.
            meses.forEachIndexed { i, p ->
                val x = i * hueco + hueco * 0.16f
                val hIngresos = FormatoAnalisis.fraccion(p.ingresos, maximo) * size.height * crece
                val hGastos = FormatoAnalisis.fraccion(p.gastos, maximo) * size.height * crece
                drawRoundRect(verde, Offset(x, size.height - hIngresos), Size(barra, hIngresos), radio)
                drawRoundRect(rojo, Offset(x + barra + 1.5.dp.toPx(), size.height - hGastos), Size(barra, hGastos), radio)
            }
            drawLine(eje, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val camino = Path()
            meses.forEachIndexed { i, p ->
                val y = size.height * (1f - FormatoAnalisis.fraccion(p.ahorro, maximo))
                val x = i * hueco + hueco / 2f
                if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
            }
            if (crece >= 1f) {
                drawPath(camino, linea, style = Stroke(width = 2.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                meses.forEachIndexed { i, p ->
                    drawCircle(linea, 3.dp.toPx(), Offset(i * hueco + hueco / 2f, size.height * (1f - FormatoAnalisis.fraccion(p.ahorro, maximo))))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            meses.forEach {
                Text(
                    FormatoAnalisis.inicialMes(it.mes), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Leyenda(verde, stringResource(R.string.analisis_ingresos))
            Leyenda(rojo, stringResource(R.string.analisis_gastos))
            Leyenda(linea, stringResource(R.string.analisis_ahorro))
        }
        evolucion.mesMasCaro?.let {
            Text(
                stringResource(R.string.analisis_mes_mas_caro, FormatoAnalisis.mes(it.mes), it.gastos.formatear()),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun Leyenda(color: Color, texto: String, punteada: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (punteada) {
            Canvas(Modifier.size(width = 16.dp, height = 10.dp)) {
                drawLine(
                    color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                )
            }
        } else {
            Box(Modifier.size(10.dp).background(color, CircleShape))
        }
        Text(texto, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Cifra(titulo: String, valor: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(valor, estilo = MaterialTheme.typography.titleMedium, color = color, proporcion = 1f)
    }
}

private fun DrawScope.rejillaHorizontal(color: Color) {
    for (i in 1..3) {
        val y = size.height * i / 3f
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

private fun DrawScope.punto(indice: Int, dias: Int, valor: Dinero, maximo: Dinero): Offset {
    val x = if (dias <= 1) 0f else size.width * indice / (dias - 1).toFloat()
    return Offset(x, size.height * (1f - FormatoAnalisis.fraccion(valor, maximo)))
}

/** El área de una serie, con un degradado de su color hacia abajo (del 22 % a nada), como en los gráficos de la app. */
private fun DrawScope.area(serie: List<Dinero>, dias: Int, maximo: Dinero, color: Color) {
    if (serie.size < 2) return
    val camino = Path()
    serie.forEachIndexed { i, valor ->
        val p = punto(i, dias, valor, maximo)
        if (i == 0) camino.moveTo(p.x, p.y) else camino.lineTo(p.x, p.y)
    }
    camino.lineTo(punto(serie.lastIndex, dias, Dinero.CERO, maximo).x, size.height)
    camino.lineTo(0f, size.height)
    camino.close()
    drawPath(camino, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
}

private fun DrawScope.linea(serie: List<Dinero>, dias: Int, maximo: Dinero, color: Color, ancho: Float) {
    if (serie.isEmpty()) return
    val camino = Path()
    serie.forEachIndexed { i, valor ->
        val p = punto(i, dias, valor, maximo)
        if (i == 0) camino.moveTo(p.x, p.y) else camino.lineTo(p.x, p.y)
    }
    drawPath(
        camino, color,
        style = Stroke(width = ancho, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}
