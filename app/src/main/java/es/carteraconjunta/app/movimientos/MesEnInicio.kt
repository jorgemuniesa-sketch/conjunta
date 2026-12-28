package es.carteraconjunta.app.movimientos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.bancos.diaSinLeer
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.BotonPequeno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Pastilla
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.app.ui.graficos.curvaSuave
import es.carteraconjunta.app.ui.graficos.puntoDeHoy
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.GastoAcumulado
import es.carteraconjunta.core.analisis.RitmoHabitual
import es.carteraconjunta.core.categorias.TotalesMes
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/*
 * El mes en la primera pantalla: lo gastado, cuánto es frente a lo habitual y su curva. Todo sale de lo mismo: lo gastado
 * hasta hoy (los gastos de *Totales*) y lo que se suele llevar gastado a estas alturas.
 */

/** Antes de este día no hay mes que comparar: una compra grande el día 2 no dice que se esté gastando de más. */
private const val DIA_PARA_COMPARAR = 5

/** Lo que se aparta como mucho para seguir siendo «lo habitual»: un 5 %, o 20 € si es más. */
private const val PARECIDO_POR_CIENTO = 5
private val PARECIDO = Dinero(2_000)

/** Cómo va lo gastado frente a lo habitual a estas alturas. */
private enum class Frente { MENOS, PARECIDO, MAS }

/**
 * Lo gastado en el mes y su curva, que se recorre con el dedo: al dejarla pulsada (o al arrastrar de lado) la cifra de encima
 * pasa a ser lo gastado hasta el día que marca la guía, con lo de ese día, y al soltar vuelve a hoy. Un toque abre los gastos
 * del mes ([alTocar], que se anuncia con [accion]). Sin nada gastado no hay curva.
 */
@Composable
internal fun GastoDelMes(
    gastado: Dinero,
    acumulado: GastoAcumulado?,
    habitual: RitmoHabitual?,
    dia: Int,
    cerrado: YearMonth? = null,
    deCategorias: Dinero = gastado,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
) {
    var elegido by remember(acumulado) { mutableStateOf<Int?>(null) }
    val marcado = elegido?.takeIf { acumulado != null && it in 1..acumulado.actual.size }
    // La cifra y su pastilla no encogen al recorrer la curva: si no, la curva subiría y bajaría bajo el dedo.
    SinEncoger(acumulado) {
        if (acumulado != null && marcado != null) {
            val hasta = acumulado.actual[marcado - 1]
            val eseDia = hasta - (acumulado.actual.getOrNull(marcado - 2) ?: Dinero.CERO)
            LoGastado(hasta, habitual, marcado, cerrado = cerrado, titulo = tituloHasta(acumulado.mes.atDay(marcado), eseDia))
        } else {
            LoGastado(gastado, habitual, dia, cerrado = cerrado, deCategorias = deCategorias)
        }
    }
    if (acumulado != null && gastado.centimos > 0) {
        DibujoDelMes(
            acumulado,
            habitual,
            if (alTocar == null) Modifier else Modifier.clickable(interactionSource = null, indication = null, onClickLabel = accion, role = Role.Button, onClick = alTocar),
            elegido = marcado,
            alElegir = { elegido = it },
        )
    }
}

/** «Gastado hasta el 12 dic · 54 € ese día»; con los importes ocultos, solo hasta cuándo. */
@Composable
private fun tituloHasta(fecha: LocalDate, eseDia: Dinero): String {
    val dia = Formato.fechaCorta(fecha)
    return when {
        LocalImportesOcultos.current -> stringResource(R.string.mes_gastado_hasta_oculto, dia)
        eseDia.centimos == 0L -> stringResource(R.string.mes_gastado_hasta_nada, dia)
        else -> stringResource(R.string.mes_gastado_hasta, dia, FormatoAnalisis.eurosRedondos(eseDia))
    }
}

/**
 * Lo gastado en el mes de una vista: la cifra, en euros redondos (los céntimos están en la lista), y una pastilla que dice si
 * es más o menos de lo habitual a estas alturas. Con los importes ocultos la pastilla lo dice en tanto por ciento, que no
 * dice cuánto se gasta. Con [cerrado], un mes que ya acabó.
 *
 * [deCategorias] es lo gastado sin restar lo recibido por Bizum ([es.carteraconjunta.core.categorias.TotalesMes.gastosDeCategorias]):
 * si lo recibido lo cubre todo, los gastos son cero pero sí se ha gastado, y se dice así. [titulo], si no es lo de hoy.
 */
@Composable
internal fun LoGastado(
    gastado: Dinero,
    habitual: RitmoHabitual?,
    dia: Int,
    modifier: Modifier = Modifier,
    cerrado: YearMonth? = null,
    deCategorias: Dinero = gastado,
    titulo: String? = null,
) {
    val deSiempre = habitual?.medio?.getOrNull(dia - 1)?.takeIf { dia >= DIA_PARA_COMPARAR && it.centimos > 0 }
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(
            titulo ?: if (cerrado == null) stringResource(R.string.mes_gastado) else stringResource(R.string.mes_gastado_en, mesEnFrase(cerrado)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextoImporte(importeEnPantalla(FormatoAnalisis.eurosRedondos(gastado)), estilo = MaterialTheme.typography.displayMedium)
        if (gastado.centimos == 0L && deCategorias.centimos > 0) {
            Pastilla(stringResource(R.string.mes_cubierto), Modifier.padding(top = Espacio.s), fondo = Conjunta.colores.menta)
        } else if (deSiempre != null && gastado.centimos > 0) {
            val diferencia = gastado - deSiempre
            val tamano = Dinero(Math.abs(diferencia.centimos))
            val frente = if (seParece(tamano, deSiempre)) Frente.PARECIDO else if (diferencia.centimos > 0) Frente.MAS else Frente.MENOS
            PastillaDeFrente(frente, tamano, deSiempre, Modifier.padding(top = Espacio.s))
        }
    }
}

@Composable
private fun PastillaDeFrente(frente: Frente, tamano: Dinero, deSiempre: Dinero, modifier: Modifier) {
    val c = Conjunta.colores
    val cuanto = if (LocalImportesOcultos.current) {
        Analisis.porcentaje(tamano, deSiempre)?.let { FormatoAnalisis.entero(it) }.orEmpty()
    } else {
        FormatoAnalisis.eurosRedondos(tamano)
    }
    when (frente) {
        Frente.PARECIDO -> Pastilla(stringResource(R.string.mes_como_siempre), modifier, fondo = colorBaldosa(), tinta = MaterialTheme.colorScheme.onSurface)
        Frente.MENOS -> Pastilla(stringResource(R.string.mes_menos, cuanto), modifier, R.drawable.ic_flecha_bajada, c.menta)
        Frente.MAS -> Pastilla(stringResource(R.string.mes_mas, cuanto), modifier, R.drawable.ic_flecha_subida, c.dos)
    }
}

/**
 * De un mes sin leer no se sabe si se ha gastado algo: se dice eso y no «no se ha gastado nada». [desde] es el día de la
 * última lectura; null si ya lo dice otra cosa al lado.
 */
@Composable
internal fun fraseSinLeer(mes: YearMonth, desde: LocalDate?): String =
    if (desde == null) stringResource(R.string.mes_sin_leer, mesEnFrase(mes)) else stringResource(R.string.mes_sin_leer_desde, mesEnFrase(mes), diaSinLeer(desde))

/** Lo que se puede hacer con lo que dice una frase, justo debajo y alineado con ella. */
@Composable
internal fun BotonDeFrase(texto: String, alPulsar: () -> Unit) {
    BotonPequeno(texto, onClick = alPulsar)
}

/** Un mes sin nada: ni gastos, ni ingresos, ni inversión. */
internal val TotalesMes.sinNada: Boolean
    get() = gastosDeCategorias.centimos == 0L && ingresos.centimos == 0L && invertido.centimos == 0L

private fun seParece(diferencia: Dinero, deSiempre: Dinero): Boolean =
    diferencia <= PARECIDO || diferencia.centimos * 100 <= deSiempre.centimos * PARECIDO_POR_CIENTO

/**
 * El dibujo del mes, de borde a borde de su tarjeta: la curva de lo gastado hasta hoy en el color de la vista y, a puntos, la
 * de lo que se suele llevar. Desde hoy, más tenue, hacia dónde va ([GastoAcumulado.proyeccion]), con la forma que suele tener
 * el resto del mes. Sin cifras en los ejes: las que importan están encima.
 *
 * Con [alElegir], al dejarlo pulsado o arrastrar de lado se elige un día de los que han pasado (del 1 al de hoy), que se marca
 * con una guía, su punto y su fecha en vez de los de hoy ([elegido]); al levantar el dedo llega null. Para TalkBack es un
 * control que se ajusta: cada paso, un día.
 */
@Composable
internal fun DibujoDelMes(
    acumulado: GastoAcumulado,
    habitual: RitmoHabitual?,
    modifier: Modifier = Modifier,
    elegido: Int? = null,
    alElegir: ((Int?) -> Unit)? = null,
) {
    val hoy = acumulado.actual.size
    if (hoy == 0) return
    val color = Conjunta.colores.acento
    val fondo = colorTarjeta()
    val tinta = MaterialTheme.colorScheme.onSurface
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelSmall
    val textoFin = Formato.fechaCorta(acumulado.mes.atEndOfMonth())
    // De un mes que ya acabó, el último día no es hoy.
    val enCurso = YearMonth.from(AppConjunta.hoyMadridFecha()) == acumulado.mes
    val textoHoy = if (enCurso) stringResource(R.string.mes_hoy) else textoFin
    val textoHabitual = stringResource(R.string.mes_lo_habitual)
    val textos = remember(textoHoy, textoFin, textoHabitual, estilo, tinta, gris) {
        listOf(
            medidor.measure(Formato.fechaCorta(acumulado.mes.atDay(1)), estilo.copy(color = gris)),
            medidor.measure(textoHoy, estilo.copy(color = tinta, fontWeight = FontWeight.SemiBold)),
            medidor.measure(textoFin, estilo.copy(color = gris)),
            medidor.measure(textoHabitual, estilo.copy(color = gris)),
        )
    }
    val progreso = remember(acumulado) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val ocultos = LocalImportesOcultos.current
    val ultimo = acumulado.actual.last()
    val estimada = acumulado.proyeccion?.estimada ?: ultimo
    val descripcion = when {
        ocultos -> stringResource(R.string.mes_dibujo_oculto)
        habitual != null -> stringResource(R.string.mes_dibujo, hoy, ultimo.formatear(), habitual.medio[hoy - 1].formatear(), estimada.formatear())
        else -> stringResource(R.string.mes_dibujo_sin_habitual, hoy, ultimo.formatear(), estimada.formatear())
    }

    val textoElegido = remember(elegido, estilo, tinta) {
        elegido?.let { medidor.measure(Formato.fechaCorta(acumulado.mes.atDay(it)), estilo.copy(color = tinta, fontWeight = FontWeight.SemiBold)) }
    }
    val haptico = LocalHapticFeedback.current
    val elegidoActual by rememberUpdatedState(elegido)
    val elegirActual by rememberUpdatedState(alElegir)
    val margenPx = with(LocalDensity.current) { Espacio.margen.toPx() }
    val recorrer = if (alElegir == null) {
        Modifier
    } else {
        // Del punto que toca el dedo al día más cercano de los que ya han pasado. Cada día nuevo da un toque muy leve.
        fun PointerInputScope.elegir(x: Float) {
            val nuevo = (x / (size.width - margenPx) * acumulado.diasMes).roundToInt().coerceIn(1, hoy)
            if (nuevo == elegidoActual) return
            haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            elegirActual?.invoke(nuevo)
        }
        val soltar = { elegirActual?.invoke(null) ?: Unit }
        Modifier
            .pointerInput(acumulado, margenPx) {
                detectHorizontalDragGestures(onDragStart = { elegir(it.x) }, onDragEnd = soltar, onDragCancel = soltar) { cambio, _ ->
                    cambio.consume()
                    elegir(cambio.position.x)
                }
            }
            // Dejarlo pulsado va por delante: con el dedo quieto ya enseña el día, y al levantarlo no cuenta como un toque.
            .pointerInput(acumulado, margenPx) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptico.performHapticFeedback(HapticFeedbackType.LongPress)
                        elegir(it.x)
                    },
                    onDragEnd = soltar,
                    onDragCancel = soltar,
                ) { cambio, _ ->
                    cambio.consume()
                    elegir(cambio.position.x)
                }
            }
    }
    val leido = elegido?.let { d ->
        val dia = Formato.fechaCorta(acumulado.mes.atDay(d))
        if (ocultos) dia else dia + ", " + acumulado.actual[d - 1].formatear()
    }

    Canvas(
        modifier.fillMaxWidth().aSangre().height(ALTO).then(recorrer).clearAndSetSemantics {
            contentDescription = descripcion
            if (alElegir != null && hoy > 1) {
                if (leido != null) stateDescription = leido
                progressBarRangeInfo = ProgressBarRangeInfo((elegido ?: hoy).toFloat(), 1f..hoy.toFloat())
                setProgress { a ->
                    val actual = elegidoActual ?: hoy
                    // TalkBack salta de cinco en cinco por ciento: aquí cada paso es un día.
                    val nuevo = if (a > actual) actual + 1 else if (a < actual) actual - 1 else actual
                    if (nuevo in 1..hoy) elegirActual?.invoke(nuevo.takeIf { it != hoy })
                    nuevo in 1..hoy
                }
            }
        },
    ) {
        val dias = acumulado.diasMes
        val margen = Espacio.margen.toPx()
        val abajo = size.height - textos[0].size.height - 10.dp.toPx()
        val arriba = 14.dp.toPx()
        val maximo = maxOf(ultimo.centimos, estimada.centimos, habitual?.medio?.last()?.centimos ?: 0L, 1L).toFloat()
        // El último día cae dentro: si hoy es el último, su punto no se corta.
        val fin = size.width - margen
        fun x(dia: Int) = dia.toFloat() / dias * fin
        fun y(centimos: Long) = abajo - centimos / maximo * (abajo - arriba)

        if (habitual != null) {
            val curva = curvaSuave(listOf(Offset(0f, y(0))) + habitual.medio.mapIndexed { i, v -> Offset(x(i + 1), y(v.centimos)) })
            drawPath(curva, gris, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 7.dp.toPx()))))
        }

        val gasto = curvaSuave(listOf(Offset(0f, y(0))) + acumulado.actual.mapIndexed { i, v -> Offset(x(i + 1), y(v.centimos)) })
        val punto = Offset(x(hoy), y(ultimo.centimos))
        val area = Path().apply {
            addPath(gasto)
            lineTo(punto.x, abajo)
            lineTo(0f, abajo)
            close()
        }
        // Hacia dónde va, con la forma de lo habitual en lo que queda de mes; sin él, en línea recta.
        if (progreso.value >= 1f && hoy < dias) {
            val base = habitual?.medio?.get(hoy - 1)?.centimos ?: 0L
            val quedaba = (habitual?.medio?.last()?.centimos ?: 0L) - base
            val previsto = curvaSuave(
                listOf(punto) + (hoy + 1..dias).map { d ->
                    val parte = if (habitual != null && quedaba > 0) (habitual.medio[d - 1].centimos - base).toFloat() / quedaba else (d - hoy).toFloat() / (dias - hoy)
                    Offset(x(d), y(ultimo.centimos + ((estimada.centimos - ultimo.centimos) * parte).toLong()))
                },
            )
            drawPath(previsto, color.copy(alpha = 0.45f), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
        clipRect(right = punto.x * progreso.value) {
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.34f), color.copy(alpha = 0.02f)), startY = punto.y, endY = abajo))
        }
        clipRect(right = punto.x * progreso.value + 2.dp.toPx(), bottom = size.height + 4.dp.toPx()) {
            drawPath(gasto, color, style = Stroke(4.5.dp.toPx(), cap = StrokeCap.Round))
        }
        val marcado = elegido?.let { Offset(x(it), y(acumulado.actual[it - 1].centimos)) }
        if (marcado != null) {
            drawLine(gris, Offset(marcado.x, 0f), Offset(marcado.x, abajo), strokeWidth = 1.dp.toPx())
            puntoDeHoy(marcado, color, fondo)
        } else if (progreso.value >= 1f) {
            puntoDeHoy(punto, color, fondo)
        }

        // El nombre de lo habitual, encima de su curva hacia la mitad, si no pisa lo gastado.
        if (habitual != null) {
            val nombre = textos[3]
            val d = (dias * 0.62f).toInt().coerceIn(1, dias)
            val sitio = Offset(x(d) - nombre.size.width - 8.dp.toPx(), y(habitual.medio[d - 1].centimos) - nombre.size.height - 6.dp.toPx())
            val enEseDia = acumulado.actual.getOrElse(d - 1) { ultimo }
            if (sitio.y >= 0f && enEseDia < habitual.medio[d - 1]) drawText(nombre, topLeft = sitio)
        }

        val pie = abajo + 8.dp.toPx()
        val nombreHoy = textoElegido ?: textos[1]
        val xNombre = ((marcado?.x ?: punto.x) - nombreHoy.size.width / 2f).coerceIn(margen, size.width - margen - nombreHoy.size.width)
        drawText(nombreHoy, topLeft = Offset(xNombre, pie))
        val aire = 10.dp.toPx()
        if (xNombre > margen + textos[0].size.width + aire) drawText(textos[0], topLeft = Offset(margen, pie))
        val xFin = size.width - margen - textos[2].size.width
        if (xNombre + nombreHoy.size.width + aire < xFin) drawText(textos[2], topLeft = Offset(xFin, pie))
    }
}

private val ALTO = 172.dp
