package es.carteraconjunta.app.ui.graficos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.aSangre
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import es.carteraconjunta.core.Dinero
import java.time.LocalDate
import kotlin.math.abs

/** Una línea del gráfico: un valor en céntimos por cada fecha. Con [conArea], relleno liso debajo hasta el eje. */
@Immutable
data class Linea(
    val nombre: String,
    val valores: List<Long>,
    val color: Color,
    val conArea: Boolean = true,
    val discontinua: Boolean = false,
)

/**
 * Gráfico de evolución, de borde a borde de la pantalla: líneas con su área lisa sobre un eje de tinta, importes cortos a la
 * derecha y una guía vertical en el día elegido ([seleccion]). Tocar o arrastrar elige el día más cercano. Aparece dibujándose de izquierda a derecha.
 * Con los importes ocultos ([LocalImportesOcultos]) la rejilla va sin cifras: se ve la forma, no cuánto.
 *
 * [referencias] son importes que se marcan con una línea de lado a lado, más firme que la rejilla y sin punto (el cero
 * de un saldo previsto, por ejemplo): siempre entran en la escala, aunque ninguna línea llegue a ellos.
 *
 * [alSeleccionar] llega al tocar y, al arrastrar, solo cuando el dedo pasa a otro día. Con [alSoltar], tocar la guía del
 * día elegido (o cerca de ella, que con un año de días nadie acierta con el mismo) lo suelta en vez de elegir otro. [alArrastrar] dice cuándo empieza (true) y termina (false) un arrastre: para dejar quieto lo que hay encima
 * del gráfico mientras el dedo se mueve.
 *
 * [marcas] son los días (índices de [fechas]) que llevan un punto pequeño sobre la primera línea: los días con
 * aportaciones en la línea de la cartera, para ver qué subida es dinero nuevo y cuál es mercado. Van con el color de la
 * línea y un aro del papel, se dibujan con ella y no cambian nada al tocar ni al arrastrar.
 *
 * Para TalkBack es un control que se ajusta: dice su [descripcion] y, al subirlo o bajarlo, pasa de día y lee la fecha (o lo
 * que diga [leerDia]) y lo que marcaba la primera línea.
 */
@Composable
fun GraficoLineas(
    fechas: List<LocalDate>,
    lineas: List<Linea>,
    seleccion: Int?,
    alSeleccionar: (Int) -> Unit,
    descripcion: String,
    modifier: Modifier = Modifier,
    altura: Dp = 200.dp,
    referencias: List<Long> = emptyList(),
    alArrastrar: ((Boolean) -> Unit)? = null,
    marcas: List<Int> = emptyList(),
    alSoltar: (() -> Unit)? = null,
    leerDia: ((Int) -> String)? = null,
) {
    val posiciones = remember(fechas) { Escalas.posiciones(fechas) }
    val escala = remember(lineas, referencias) { Escalas.de(lineas.flatMap { it.valores } + referencias, objetivo = 3) }
    val medidor = rememberTextMeasurer()
    val estiloEje = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val rejilla = Conjunta.colores.trazo
    val guia = MaterialTheme.colorScheme.onSurfaceVariant
    val referencia = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    val eje = Conjunta.colores.raya
    // El aro del punto, del papel.
    val fondo = MaterialTheme.colorScheme.background
    val progreso = remember(fechas, lineas) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }

    // Tocar elige el día (o lo suelta, si se toca su guía). Arrastrar solo avisa cuando
    // el dedo pasa a otro día: antes avisaba en cada movimiento del dedo y, como volver a elegir el mismo día lo suelta,
    // la selección se encendía y se apagaba sin parar dentro de un mismo día y las cifras de la cabecera parpadeaban
    // entre el día tocado y el último (se veían borrosas). Cada día nuevo da un toque muy leve, como las muescas de una
    // rueda.
    val haptico = LocalHapticFeedback.current
    val enviado = remember { intArrayOf(-1) }
    val seleccionActual by rememberUpdatedState(seleccion)
    val tocarActual by rememberUpdatedState(alSeleccionar)
    val soltarActual by rememberUpdatedState(alSoltar)
    val arrastreActual by rememberUpdatedState(alArrastrar)
    val tocar: (Int) -> Unit = { i -> tocarActual(i) }
    val empezarArrastre: (Int) -> Unit = { i ->
        arrastreActual?.invoke(true)
        enviado[0] = i
        haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        // Si el dedo empieza en el día que ya estaba elegido, se queda elegido: arrastrar nunca suelta.
        if (i != seleccionActual) tocarActual(i)
    }
    val seguirArrastre: (Int) -> Unit = { i ->
        if (i != enviado[0]) {
            enviado[0] = i
            haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            tocarActual(i)
        }
    }
    val soltar: () -> Unit = { arrastreActual?.invoke(false) }
    // Quien no ve el gráfico lo recorre como un control que sube y baja: cada paso, unos días más allá.
    val ajustar: (Float) -> Boolean = { a ->
        val i = Escalas.diaAjustado(a, desde = seleccionActual ?: fechas.lastIndex, ultimo = fechas.lastIndex)
        if (i != null) tocarActual(i)
        i != null
    }
    // Los importes del eje se miden una vez, no en cada fotograma.
    val ocultos = LocalImportesOcultos.current
    val diaLeido = (seleccion ?: fechas.lastIndex).takeIf { it in fechas.indices }
    val leido = diaLeido?.let { i ->
        listOfNotNull(leerDia?.invoke(i) ?: Formato.fecha(fechas[i]), lineas.firstOrNull()?.valores?.getOrNull(i)?.takeIf { !ocultos }?.let { Dinero(it).formatear() }).joinToString(", ")
    }
    val medidas = remember(escala, estiloEje, ocultos) {
        if (ocultos) emptyList() else Formato.eje(escala.marcas).map { medidor.measure(it, estiloEje) }
    }
    // Sin cifras queda un margen pequeño, para que el punto del último día no toque el borde.
    val borde = with(LocalDensity.current) { Espacio.margen.toPx() }
    val aire = with(LocalDensity.current) { 10.dp.toPx() }
    val margen = remember(medidas, borde, aire) { (medidas.maxOfOrNull { it.size.width } ?: 0) + borde + aire }
    Canvas(
        modifier
            .fillMaxWidth()
            .aSangre()
            .height(altura)
            .semantics {
                contentDescription = descripcion
                if (diaLeido != null && leido != null && fechas.size > 1) {
                    stateDescription = leido
                    progressBarRangeInfo = ProgressBarRangeInfo(diaLeido.toFloat(), 0f..fechas.lastIndex.toFloat())
                    setProgress { ajustar(it) }
                }
            }
            .pointerInput(posiciones, margen) {
                detectTapGestures { o ->
                    val soltarDia = soltarActual
                    val guia = seleccionActual?.let(posiciones::getOrNull)?.let { it * (size.width - margen) }
                    if (soltarDia != null && guia != null && abs(o.x - guia) <= CERCA_DE_LA_GUIA.toPx()) {
                        soltarDia()
                    } else {
                        elegir(o.x, size.width.toFloat(), margen, posiciones, tocar)
                    }
                }
            }
            .pointerInput(posiciones, margen) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> elegir(o.x, size.width.toFloat(), margen, posiciones, empezarArrastre) },
                    onDragEnd = soltar,
                    onDragCancel = soltar,
                ) { cambio, _ ->
                    cambio.consume()
                    elegir(cambio.position.x, size.width.toFloat(), margen, posiciones, seguirArrastre)
                }
            },
    ) {
        if (posiciones.isEmpty()) return@Canvas
        val margenDerecho = margen
        val arriba = 8.dp.toPx()
        val abajo = size.height - 2.dp.toPx()
        val anchoPlano = size.width - margenDerecho
        fun x(i: Int) = posiciones[i] * anchoPlano
        fun y(v: Long) = arriba + (1f - escala.fraccion(v)) * (abajo - arriba)

        // Rejilla de líneas finísimas con sus importes: está para leer, no para mirarla.
        escala.marcas.forEachIndexed { i, marca ->
            val yy = y(marca)
            drawLine(rejilla, Offset(0f, yy), Offset(anchoPlano, yy), strokeWidth = 1.dp.toPx())
            val medida = medidas.getOrNull(i) ?: return@forEachIndexed
            // La de abajo del todo, encima de la raya y sin tocarla.
            val arribaDelTexto = (yy - medida.size.height / 2f).coerceIn(0f, abajo - 2.dp.toPx() - medida.size.height)
            drawText(medida, topLeft = Offset(size.width - borde - medida.size.width, arribaDelTexto))
        }

        // Las referencias, encima de la rejilla y debajo de las líneas: se leen sin tapar nada.
        referencias.forEach { valor ->
            val yy = y(valor)
            drawLine(referencia, Offset(0f, yy), Offset(anchoPlano, yy), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
        }

        clipRect(right = anchoPlano * progreso.value + 2.dp.toPx()) {
            lineas.forEach { linea -> dibujarLinea(linea, ::x, ::y, abajo) }
            val principal = lineas.firstOrNull()
            if (principal != null) {
                marcas.forEach { i ->
                    val v = principal.valores.getOrNull(i) ?: return@forEach
                    if (i in posiciones.indices) marca(Offset(x(i), y(v)), principal.color, fondo)
                }
            }
        }

        drawLine(eje, Offset(0f, abajo), Offset(size.width, abajo), strokeWidth = 1.5.dp.toPx())

        val elegido = seleccion?.takeIf { it in posiciones.indices }
        if (elegido != null) {
            val xx = x(elegido)
            drawLine(guia, Offset(xx, arriba), Offset(xx, abajo), strokeWidth = 1.dp.toPx())
            lineas.forEach { l -> l.valores.getOrNull(elegido)?.let { punto(Offset(xx, y(it)), l.color, fondo) } }
        } else if (progreso.value >= 1f) {
            val ultimo = posiciones.lastIndex
            lineas.firstOrNull()?.valores?.getOrNull(ultimo)?.let { punto(Offset(x(ultimo), y(it)), lineas.first().color, fondo) }
        }
    }
}

private fun DrawScope.dibujarLinea(linea: Linea, x: (Int) -> Float, y: (Long) -> Float, abajo: Float) {
    if (linea.valores.isEmpty()) return
    val camino = curva(linea.valores.indices.map { Offset(x(it), y(linea.valores[it])) })
    if (linea.conArea && linea.valores.size > 1) {
        val area = Path().apply {
            addPath(camino)
            lineTo(x(linea.valores.lastIndex), abajo)
            lineTo(x(0), abajo)
            close()
        }
        drawPath(area, linea.color.copy(alpha = linea.color.alpha * 0.12f))
    }
    drawPath(
        camino,
        linea.color,
        style = Stroke(
            width = grosorDeLinea(linea.discontinua).toPx(),
            cap = StrokeCap.Butt,
            join = StrokeJoin.Round,
            pathEffect = if (linea.discontinua) trazos() else null,
        ),
    )
}

/** Lo que mide de grueso una línea y cómo van los trazos de la discontinua: lo mismo en el gráfico que en su leyenda. */
internal fun grosorDeLinea(discontinua: Boolean): Dp = if (discontinua) 2.dp else 2.5.dp

internal fun DrawScope.trazos(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()))

/**
 * Un camino suave por [puntos]: cada tramo es una curva que pasa por el punto medio entre dos días y se apoya en el día,
 * así que la línea no se sale nunca por encima ni por debajo de lo que de verdad hubo.
 */
internal fun curva(puntos: List<Offset>): Path {
    val camino = Path()
    if (puntos.isEmpty()) return camino
    camino.moveTo(puntos[0].x, puntos[0].y)
    if (puntos.size < 3) {
        puntos.drop(1).forEach { camino.lineTo(it.x, it.y) }
        return camino
    }
    for (i in 1 until puntos.lastIndex) {
        val medio = Offset((puntos[i].x + puntos[i + 1].x) / 2f, (puntos[i].y + puntos[i + 1].y) / 2f)
        camino.quadraticTo(puntos[i].x, puntos[i].y, medio.x, medio.y)
    }
    camino.lineTo(puntos.last().x, puntos.last().y)
    return camino
}

/** El punto del día elegido. El del primer día, que cae en el canto de la pantalla, se mete lo justo para verse entero. */
private fun DrawScope.punto(dia: Offset, color: Color, fondo: Color) {
    val centro = Offset(dia.x.coerceAtLeast(7.dp.toPx()), dia.y)
    drawCircle(fondo, radius = 7.dp.toPx(), center = centro)
    drawCircle(color, radius = 5.dp.toPx(), center = centro)
}

/** El punto pequeño de un día con aportación: el color de la línea con un aro del papel, para que se despegue de ella. */
private fun DrawScope.marca(centro: Offset, color: Color, fondo: Color) {
    drawCircle(fondo, radius = RADIO_MARCA.toPx() + 1.25.dp.toPx(), center = centro)
    drawCircle(color, radius = RADIO_MARCA.toPx(), center = centro)
}

/** A cuánto de la guía del día elegido vale tocar para soltarlo: lo que ocupa la yema de un dedo. */
private val CERCA_DE_LA_GUIA = 20.dp

/** El radio del punto de una aportación: la mitad que el del día elegido, para que no se confundan. */
internal val RADIO_MARCA = 2.75.dp

private fun elegir(x: Float, anchoTotal: Float, margen: Float, posiciones: List<Float>, alSeleccionar: (Int) -> Unit) {
    if (posiciones.isEmpty()) return
    val plano = (anchoTotal - margen).coerceAtLeast(1f)
    alSeleccionar(Escalas.masCercano(posiciones, (x / plano).coerceIn(0f, 1f)))
}

/**
 * Lo que va encima de un gráfico y cambia con el día elegido (la fecha, la cifra, la variación, la leyenda): crece si
 * lo necesita, pero no vuelve a encoger mientras no cambie [clave] (los datos del gráfico). Si encogiera, al arrastrar
 * el dedo por un día cuya variación cabe en una línea y luego por otro que necesita dos, el gráfico subiría y bajaría
 * bajo el dedo. Con [reserva] (lo mismo, con un día elegido), le guarda el sitio desde el principio sin pintarlo: así el
 * gráfico tampoco salta la primera vez que se toca.
 */
@Composable
fun SinEncoger(clave: Any?, modifier: Modifier = Modifier, reserva: (@Composable () -> Unit)? = null, contenido: @Composable () -> Unit) {
    val maximo = remember(clave) { intArrayOf(0) }
    Layout(
        content = {
            Box { contenido() }
            if (reserva != null) Box(Modifier.clearAndSetSemantics {}) { reserva() }
        },
        modifier = modifier,
    ) { medibles, restricciones ->
        val colocables = medibles.map { it.measure(restricciones.copy(minHeight = 0)) }
        val alto = maxOf(colocables.maxOf { it.height }, maximo[0]).coerceIn(restricciones.minHeight, restricciones.maxHeight)
        maximo[0] = alto
        layout(colocables.first().width, alto) { colocables.first().place(0, 0) }
    }
}
