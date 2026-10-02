package es.carteraconjunta.app.analisis

import androidx.compose.foundation.Canvas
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
    val anteriorColor = MaterialTheme.colorScheme.outline
    val rejilla = MaterialTheme.colorScheme.outlineVariant
    val proyeccion = acumulado.proyeccion?.takeIf { acumulado.actual.size < acumulado.diasMes }
    val maximo = listOfNotNull(acumulado.actual.lastOrNull(), acumulado.anterior.lastOrNull(), proyeccion?.estimada)
        .maxOrNull()?.takeIf { it.centimos > 0 } ?: Dinero(1)
    val descripcion = stringResource(
        R.string.analisis_grafico_acumulado_desc,
        (acumulado.actual.lastOrNull() ?: Dinero.CERO).formatear(),
        (acumulado.anterior.lastOrNull() ?: Dinero.CERO).formatear(),
    )
    TarjetaAnalisis(stringResource(R.string.analisis_ritmo_titulo), modifier) {
        Text(FormatoAnalisis.eurosRedondos(maximo), style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = descripcion }) {
            rejillaHorizontal(rejilla)
            val dias = acumulado.diasMes
            linea(acumulado.anterior, dias, maximo, anteriorColor, ancho = 2.dp.toPx())
            linea(acumulado.actual, dias, maximo, actualColor, ancho = 3.dp.toPx())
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
            Text("1", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            Text(acumulado.diasMes.toString(), style = MaterialTheme.typography.labelSmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
    val linea = MaterialTheme.colorScheme.primary
    val eje = MaterialTheme.colorScheme.outlineVariant
    val meses = evolucion.meses
    val maximo = meses.flatMap { listOf(it.ingresos, it.gastos) }.maxOrNull()?.takeIf { it.centimos > 0 } ?: Dinero(1)
    val descripcion = stringResource(
        R.string.analisis_evolucion_desc, evolucion.ingresos.formatear(), evolucion.gastos.formatear(),
    )
    TarjetaAnalisis(stringResource(R.string.analisis_evolucion_titulo), modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cifra(stringResource(R.string.analisis_ingresos), FormatoAnalisis.eurosRedondos(evolucion.ingresos), verde)
            Cifra(stringResource(R.string.analisis_gastos), FormatoAnalisis.eurosRedondos(evolucion.gastos), rojo)
            Cifra(
                stringResource(R.string.analisis_tasa_ahorro),
                evolucion.tasaAhorro?.let(FormatoAnalisis::porcentaje) ?: stringResource(R.string.analisis_sin_dato),
                ColoresAnalisis.deTono(FormatoAnalisis.tono(evolucion.ahorro, masEsMejor = true)),
            )
        }
        Text(FormatoAnalisis.eurosRedondos(maximo), style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = descripcion }) {
            val hueco = size.width / meses.size
            val barra = hueco * 0.32f
            val radio = CornerRadius(barra / 3f)
            // El cero va abajo; un ahorro negativo se queda pegado al eje.
            meses.forEachIndexed { i, p ->
                val x = i * hueco + hueco * 0.16f
                val hIngresos = FormatoAnalisis.fraccion(p.ingresos, maximo) * size.height
                val hGastos = FormatoAnalisis.fraccion(p.gastos, maximo) * size.height
                drawRoundRect(verde, Offset(x, size.height - hIngresos), Size(barra, hIngresos), radio)
                drawRoundRect(rojo, Offset(x + barra, size.height - hGastos), Size(barra, hGastos), radio)
            }
            drawLine(eje, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val camino = Path()
            meses.forEachIndexed { i, p ->
                val y = size.height * (1f - FormatoAnalisis.fraccion(p.ahorro, maximo))
                val x = i * hueco + hueco / 2f
                if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
            }
            drawPath(camino, linea, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            meses.forEachIndexed { i, p ->
                drawCircle(linea, 3.dp.toPx(), Offset(i * hueco + hueco / 2f, size.height * (1f - FormatoAnalisis.fraccion(p.ahorro, maximo))))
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
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
        Text(texto, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun Cifra(titulo: String, valor: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

private fun DrawScope.rejillaHorizontal(color: Color) {
    for (i in 0..3) {
        val y = size.height * i / 3f
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
}

private fun DrawScope.punto(indice: Int, dias: Int, valor: Dinero, maximo: Dinero): Offset {
    val x = if (dias <= 1) 0f else size.width * indice / (dias - 1).toFloat()
    return Offset(x, size.height * (1f - FormatoAnalisis.fraccion(valor, maximo)))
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
        style = Stroke(width = ancho, cap = StrokeCap.Round),
    )
}
