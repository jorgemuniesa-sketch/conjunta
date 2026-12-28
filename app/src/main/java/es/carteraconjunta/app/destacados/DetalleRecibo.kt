package es.carteraconjunta.app.destacados

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.Noche
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BloqueDeColor
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.Dato
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.PantallaInterior
import es.carteraconjunta.app.ui.componentes.Pastilla
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.componentes.colorTarjeta
import es.carteraconjunta.app.ui.graficos.Escalas
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.CobroRecibo
import es.carteraconjunta.core.analisis.EstadoRecibo
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.modelo.Cuenta
import java.time.LocalDate

/** Cuántos cargos pinta el gráfico como mucho: los últimos, para que las barras no queden como hilos. */
private const val BARRAS = 13

/** Los cargos que salen en la lista antes de pedirlos todos. */
private const val COBROS_A_LA_VISTA = 3

/** Con menos cargos que estos, el gráfico no dice más que la lista. */
private const val BARRAS_MINIMAS = 3

/**
 * El detalle de un recibo: de qué es y de qué cuenta, lo que se espera y cuándo, lo que cuesta al mes y al año, si ha
 * cambiado de precio, sus cargos (con un gráfico si son unos cuantos) y la acción «No es un recibo», o la de volver a
 * contarlo si ya se dijo.
 */
@Composable
internal fun DetalleRecibo(
    recibo: Recibo,
    oculto: Boolean,
    cuenta: Cuenta?,
    titular: String?,
    hoy: LocalDate,
    volverA: String,
    alVolver: () -> Unit,
    alQuitar: () -> Unit,
    alVolverAContar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PantallaInterior(volverA, alVolver, modifier, titulo = nombreDeRecibo(recibo), separacion = Espacio.entreSecciones) {
        Estado(recibo, oculto, hoy)
        Importes(recibo, hoy)
        recibo.cambio?.let { Cambio(recibo) }
        Cargos(recibo, hoy)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            Dato(stringResource(R.string.recibos_tipo), nombreDeTipo(recibo.tipo))
            cuenta?.let { Dato(stringResource(R.string.recibos_cuenta), listOfNotNull(nombreDeCuenta(it), titular).distinct().joinToString(" · ")) }
            recibo.segunElBanco?.let { Dato(stringResource(R.string.recibos_segun_el_banco), it) }
        }
        Accion(oculto, alQuitar, alVolverAContar)
    }
}

/** Lo que hay que saber antes que nada: que parece cancelado o va con retraso (en rosa), que es nuevo o que no cuenta. */
@Composable
private fun Estado(recibo: Recibo, oculto: Boolean, hoy: LocalDate) {
    val (texto, gravedad) = when {
        oculto -> stringResource(R.string.recibos_estado_oculto) to Gravedad.INFORMACION
        recibo.estado == EstadoRecibo.PARECE_CANCELADO ->
            stringResource(R.string.recibos_estado_cancelado, fechaLarga(recibo.siguiente, hoy)) to Gravedad.ATENCION
        recibo.retrasado -> stringResource(R.string.recibos_estado_retraso, fechaLarga(recibo.siguiente, hoy)) to Gravedad.ATENCION
        recibo.estado == EstadoRecibo.NUEVO ->
            stringResource(R.string.recibos_estado_nuevo, fechaLarga(recibo.primero.fecha, hoy)) to Gravedad.INFORMACION
        else -> return
    }
    BandaAviso(texto, gravedad = gravedad)
}

/** Lo que cuesta cada vez, del color de lo que es, lo que sale al mes o al año y cuándo llega el próximo. */
@Composable
private fun Importes(recibo: Recibo, hoy: LocalDate) {
    val alMes = stringResource(R.string.recibos_al_mes_corto, aproximado(recibo.alMes.formatear(), recibo.variable))
    val alAno = stringResource(R.string.recibos_portada_al_ano, aproximado(recibo.alAno.formatear(), recibo.variable))
    BloqueDeColor(VisualCategoria.bloque(recibo.categoria)) {
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            Text(
                when (recibo.cadaMeses) {
                    1 -> stringResource(R.string.recibos_cada_mes)
                    12 -> stringResource(R.string.proximos_cada_ano)
                    else -> pluralStringResource(R.plurals.proximos_cada_meses, recibo.cadaMeses, recibo.cadaMeses)
                }.replaceFirstChar { it.uppercaseChar() },
                style = MaterialTheme.typography.titleSmall,
                color = Noche.copy(alpha = 0.76f),
            )
            TextoImporte(aproximado(recibo.importe.formatear(), recibo.variable), Modifier.padding(top = 2.dp), estilo = MaterialTheme.typography.displayLarge, proporcion = 0.52f)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.s), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            if (recibo.cadaMeses != 1) Pastilla(alMes)
            if (recibo.cadaMeses != 12) Pastilla(alAno)
        }
        if (recibo.activo && !recibo.retrasado) {
            Text(
                stringResource(R.string.recibos_proximo_cargo) + ": " + Formato.dia(recibo.siguiente).replaceFirstChar { it.lowercaseChar() }.let {
                    if (recibo.siguiente.year == hoy.year) it else it + " de " + recibo.siguiente.year
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** De cuánto a cuánto ha cambiado, desde cuándo y lo que supone al mes y al año. */
@Composable
private fun Cambio(recibo: Recibo) {
    val cambio = recibo.cambio ?: return
    fun conSigno(importe: Dinero) = (if (cambio.sube) "+" else "") + importe.formatear()
    // Lo que supone al mes: la diferencia en uno de cada mes; en los demás, la del año entre doce.
    val alMes = conSigno(Analisis.escalar(cambio.alAno, 1, 12))
    val alAno = conSigno(cambio.alAno)
    BandaAviso(
        if (recibo.cadaMeses == 12) {
            stringResource(R.string.recibos_cambio_detalle_ano, Formato.fecha(cambio.desde), alAno)
        } else {
            stringResource(R.string.recibos_cambio_detalle_mes, Formato.fecha(cambio.desde), alMes, alAno)
        },
        titulo = stringResource(
            if (cambio.sube) R.string.recibos_cambio_sube else R.string.recibos_cambio_baja,
            cambio.antes.formatear(),
            cambio.ahora.formatear(),
        ),
        gravedad = if (cambio.sube) Gravedad.ATENCION else Gravedad.INFORMACION,
        icono = if (cambio.sube) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada,
    )
}

/** Los cargos: el gráfico si hay unos cuantos y la lista, del más reciente al más antiguo. */
@Composable
private fun Cargos(recibo: Recibo, hoy: LocalDate) {
    val cobros = recibo.cobros
    Seccion(
        stringResource(R.string.recibos_cargos),
        subtitulo = pluralStringResource(R.plurals.recibos_cargos_desde, cobros.size, cobros.size, fechaLarga(recibo.primero.fecha, hoy)),
    ) {
        if (cobros.size >= BARRAS_MINIMAS) {
            Column(Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.m)) {
                BarrasDeCargos(cobros.takeLast(BARRAS), recibo.cadaMeses, Conjunta.colores.acento)
            }
        }
        // Los del gráfico ya están dibujados: a la vista, los últimos.
        var todos by rememberSaveable { mutableStateOf(cobros.size <= COBROS_A_LA_VISTA + 1) }
        cobros.asReversed().let { if (todos) it else it.take(COBROS_A_LA_VISTA) }.forEach { cobro ->
            FilaLibro(
                titulo = Formato.fecha(cobro.fecha),
                importe = cobro.importe.formatear(),
                detalle = if (recibo.cambio?.desde == cobro.fecha) stringResource(R.string.recibos_precio_nuevo) else null,
            )
        }
        if (!todos) {
            BotonTexto(onClick = { todos = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.recibos_ver_cargos, cobros.size))
            }
        }
    }
}

/**
 * Una barra por cargo, en el color de la vista, con la rejilla y los importes a la derecha como en los demás gráficos.
 * Tocar una barra la elige y dice encima su importe (la fecha está debajo); de entrada, la del último.
 */
@Composable
private fun BarrasDeCargos(cobros: List<CobroRecibo>, cadaMeses: Int, color: Color) {
    var elegida by rememberSaveable(cobros.size) { mutableIntStateOf(cobros.lastIndex) }
    val valores = remember(cobros) { cobros.map { it.importe.centimos } }
    val escala = remember(valores) { Escalas.de(valores, objetivo = 3, desdeCero = true) }
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val estiloElegido = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    val etiquetas = remember(escala, estilo) { escala.marcas.map { medidor.measure(Formato.compacto(Dinero(it)), estilo) } }
    fun nombre(c: CobroRecibo) = if (cadaMeses == 12) c.fecha.year.toString() else Formato.mesCorto(java.time.YearMonth.from(c.fecha))
    val nombres = remember(cobros, estilo) { cobros.map { medidor.measure(nombre(it), estilo) } }
    val nombresElegidos = remember(cobros, estiloElegido) { cobros.map { medidor.measure(nombre(it), estiloElegido) } }
    val importeElegido = cobros.getOrNull(elegida)?.importe?.formatear().orEmpty()
    val etiquetaElegida = remember(importeElegido, estiloElegido) { medidor.measure(importeElegido, estiloElegido.copy(fontWeight = FontWeight.SemiBold)) }
    val margenEje = remember(etiquetas) { (etiquetas.maxOfOrNull { it.size.width } ?: 0).toFloat() }
    val rejilla = Conjunta.colores.trazo
    val papel = colorTarjeta()
    val progreso = remember(cobros) { Animatable(0f) }
    LaunchedEffect(progreso) { progreso.animateTo(1f, tween(Movimiento.GRAFICO, easing = Movimiento.Llegada)) }
    val haptico = LocalHapticFeedback.current
    val elegir by rememberUpdatedState<(Int) -> Unit> {
        if (it != elegida) haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
        elegida = it
    }
    val unCargo = stringResource(R.string.recibos_grafico_cargo)
    val descripcion = stringResource(
        R.string.recibos_grafico,
        cobros.joinToString("; ") { unCargo.format(Formato.fecha(it.fecha), it.importe.formatear()) },
    )

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(146.dp)
            .clearAndSetSemantics { contentDescription = descripcion }
            .pointerInput(cobros, margenEje) {
                detectTapGestures { o ->
                    val ancho = (size.width - margenEje - 8.dp.toPx()) / cobros.size
                    val i = (o.x / ancho).toInt()
                    if (i in cobros.indices) elegir(i)
                }
            },
    ) {
        val margen = margenEje + 8.dp.toPx()
        val altoNombre = (nombres.maxOfOrNull { it.size.height } ?: 0) + 6.dp.toPx()
        // Encima de la barra más alta cabe su importe.
        val arriba = etiquetaElegida.size.height + 4.dp.toPx()
        val abajo = size.height - altoNombre
        val plano = size.width - margen
        val hueco = plano / cobros.size
        fun y(v: Long) = arriba + (1f - escala.fraccion(v)) * (abajo - arriba)
        escala.marcas.forEachIndexed { i, marca ->
            drawLine(rejilla, Offset(0f, y(marca)), Offset(plano, y(marca)), strokeWidth = 1.dp.toPx())
            val m = etiquetas[i]
            drawText(m, topLeft = Offset(size.width - m.size.width, y(marca) - m.size.height / 2f))
        }
        val ancho = (hueco * 0.55f).coerceAtMost(22.dp.toPx())
        val cero = y(0)
        val anchoNombre = nombres.maxOf { it.size.width }
        val salto = if (anchoNombre > hueco * 0.95f) 2 else 1
        cobros.indices.forEach { i ->
            val centro = hueco * i + hueco / 2f
            val alto = (cero - y(valores[i])) * progreso.value
            if (alto > 0.5f) {
                drawRoundRect(color.copy(alpha = if (i == elegida) 1f else 0.35f), Offset(centro - ancho / 2f, cero - alto), Size(ancho, alto), CornerRadius(ancho / 2))
            }
            if ((cobros.lastIndex - i) % salto == 0 || i == elegida) {
                val m = if (i == elegida) nombresElegidos[i] else nombres[i]
                drawText(m, topLeft = Offset(centro - m.size.width / 2f, size.height - m.size.height))
            }
        }
        if (elegida in cobros.indices) {
            val izquierda = (hueco * elegida + hueco / 2f - etiquetaElegida.size.width / 2f).coerceIn(0f, plano - etiquetaElegida.size.width)
            val sitio = Offset(izquierda, y(valores[elegida]) - etiquetaElegida.size.height - 2.dp.toPx())
            // Con el papel detrás: una línea de la rejilla no la tacha.
            drawRect(papel, sitio, Size(etiquetaElegida.size.width.toFloat(), etiquetaElegida.size.height.toFloat()))
            drawText(etiquetaElegida, topLeft = sitio)
        }
    }
}

/** «No es un recibo», con lo que supone; o, si ya se dijo, volver a contarlo. */
@Composable
private fun Accion(oculto: Boolean, alQuitar: () -> Unit, alVolverAContar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        if (oculto) {
            BotonContorno(onClick = alVolverAContar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recibos_volver_a_contar))
            }
        } else {
            BotonContorno(onClick = alQuitar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recibos_no_es))
            }
            Text(
                stringResource(R.string.recibos_no_es_ayuda),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * `4 nov`, con el año si no es este: como cualquier otra fecha de la app (`Fechas.corta`). Antes decía «11 de octubre de
 * 2025», el único sitio con el mes entero fuera de un encabezado con día de la semana.
 */
internal fun fechaLarga(fecha: LocalDate, hoy: LocalDate): String = Fechas.corta(fecha, hoy)
