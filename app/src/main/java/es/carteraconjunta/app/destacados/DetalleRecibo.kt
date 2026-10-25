package es.carteraconjunta.app.destacados

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorCategoria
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
    alVolver: () -> Unit,
    alQuitar: () -> Unit,
    alVolverAContar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = alVolver)
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            BotonVolver(stringResource(R.string.recibos_volver), alVolver)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
                IconoCategoria(recibo.categoria, tamano = 48.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        nombreDeRecibo(recibo),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        listOfNotNull(nombreDeTipo(recibo.tipo), cuenta?.let { nombreDeCuenta(it) }, titular).distinct().joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Estado(recibo, oculto, hoy)
        Importes(recibo, hoy)
        recibo.cambio?.let { Cambio(recibo) }
        Cargos(recibo, hoy)
        if (recibo.segunElBanco != null || cuenta != null) {
            Tarjeta(separacion = Espacio.m) {
                cuenta?.let { FilaDato(stringResource(R.string.recibos_cuenta), nombreDeCuenta(it)) }
                if (cuenta != null && recibo.segunElBanco != null) Separador()
                recibo.segunElBanco?.let { FilaDato(stringResource(R.string.recibos_segun_el_banco), it) }
            }
        }
        Accion(oculto, alQuitar, alVolverAContar)
    }
}

/** Lo que hay que saber antes que nada: que parece cancelado o va con retraso (en ámbar), que es nuevo o que no cuenta. */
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

/**
 * Lo que se espera (la cifra de la pantalla, grande y al aire), cada cuánto y cuándo llega; debajo, en dos baldosas, lo
 * que cuesta al mes y al año.
 */
@Composable
private fun Importes(recibo: Recibo, hoy: LocalDate) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = Espacio.xs).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(cadaCuanto(recibo.cadaMeses), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(aproximado(recibo.importe.formatear(), recibo.variable), estilo = MaterialTheme.typography.displaySmall)
        if (recibo.activo && !recibo.retrasado) {
            Text(
                stringResource(R.string.recibos_proximo_cargo) + ": " + Formato.dia(recibo.siguiente).replaceFirstChar { it.lowercaseChar() }.let {
                    if (recibo.siguiente.year == hoy.year) it else it + " de " + recibo.siguiente.year
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Tarjeta {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Cifra(stringResource(R.string.recibos_al_mes), aproximado(recibo.alMes.formatear(), recibo.variable), Modifier.weight(1f))
            Cifra(stringResource(R.string.recibos_al_ano), aproximado(recibo.alAno.formatear(), recibo.variable), Modifier.weight(1f))
        }
    }
}

/** Una cifra en su baldosa: la etiqueta arriba y el importe debajo, con los céntimos pequeños. */
@Composable
private fun Cifra(etiqueta: String, valor: String, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall)
    }
}

/** De cuánto a cuánto ha cambiado, desde cuándo y lo que supone al mes y al año. */
@Composable
private fun Cambio(recibo: Recibo) {
    val cambio = recibo.cambio ?: return
    val c = Conjunta.colores
    val color = if (cambio.sube) c.negativo else c.positivo
    fun conSigno(importe: Dinero) = (if (cambio.sube) "+" else "") + importe.formatear()
    // Lo que supone al mes: la diferencia en uno de cada mes; en los demás, la del año entre doce.
    val alMes = conSigno(Analisis.escalar(cambio.alAno, 1, 12))
    val alAno = conSigno(cambio.alAno)
    Tarjeta {
        Row(
            Modifier.semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            IconoCirculo(if (cambio.sube) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada, color, tamano = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(
                        if (cambio.sube) R.string.recibos_cambio_sube else R.string.recibos_cambio_baja,
                        cambio.antes.formatear(),
                        cambio.ahora.formatear(),
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = color,
                )
                Text(
            if (recibo.cadaMeses == 12) {
                stringResource(R.string.recibos_cambio_detalle_ano, Formato.fecha(cambio.desde), alAno)
            } else {
                stringResource(R.string.recibos_cambio_detalle_mes, Formato.fecha(cambio.desde), alMes, alAno)
            },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Los cargos: el gráfico si hay unos cuantos y la lista, del más reciente al más antiguo. */
@Composable
private fun Cargos(recibo: Recibo, hoy: LocalDate) {
    val cobros = recibo.cobros
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.recibos_cargos),
            icono = R.drawable.ic_grafico,
            subtitulo = pluralStringResource(R.plurals.recibos_cargos_desde, cobros.size, cobros.size, fechaLarga(recibo.primero.fecha, hoy)),
        )
        if (cobros.size >= BARRAS_MINIMAS) BarrasDeCargos(cobros.takeLast(BARRAS), recibo.cadaMeses, colorCategoria(recibo.categoria))
        Column {
            cobros.asReversed().forEachIndexed { i, cobro ->
                if (i > 0) Separador()
                val nuevo = recibo.cambio?.desde == cobro.fecha
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = Espacio.xs).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Formato.fecha(cobro.fecha), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    if (nuevo) {
                        Text(
                            stringResource(R.string.recibos_precio_nuevo),
                            Modifier.padding(end = Espacio.s),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (recibo.cambio?.sube == true) Conjunta.colores.negativo else Conjunta.colores.positivo,
                        )
                    }
                    Text(cobro.importe.formatear(), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/**
 * Una barra por cargo, del color de su categoría, con la rejilla y los importes a la derecha como en los demás gráficos.
 * Tocar una barra la elige y dice debajo su fecha e importe; de entrada, la del último.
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
    val margenEje = remember(etiquetas) { (etiquetas.maxOfOrNull { it.size.width } ?: 0).toFloat() }
    val rejilla = Conjunta.colores.trazo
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

    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(132.dp)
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
            val arriba = 6.dp.toPx()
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
                    val radio = CornerRadius(ancho / 2f)
                    val camino = Path().apply {
                        addRoundRect(
                            RoundRect(
                                left = centro - ancho / 2f, top = cero - alto, right = centro + ancho / 2f, bottom = cero,
                                topLeftCornerRadius = radio, topRightCornerRadius = radio,
                                bottomLeftCornerRadius = CornerRadius.Zero, bottomRightCornerRadius = CornerRadius.Zero,
                            ),
                        )
                    }
                    drawPath(camino, color.copy(alpha = if (i == elegida) 1f else 0.3f))
                }
                if ((cobros.lastIndex - i) % salto == 0 || i == elegida) {
                    val m = if (i == elegida) nombresElegidos[i] else nombres[i]
                    drawText(m, topLeft = Offset(centro - m.size.width / 2f, size.height - m.size.height))
                }
            }
        }
        cobros.getOrNull(elegida)?.let { c ->
            Text(
                stringResource(R.string.recibos_grafico_cargo, Formato.fecha(c.fecha), c.importe.formatear()),
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** «No es un recibo», con lo que supone; o, si ya se dijo, volver a contarlo. */
@Composable
private fun Accion(oculto: Boolean, alQuitar: () -> Unit, alVolverAContar: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        if (oculto) {
            FilledTonalButton(onClick = alVolverAContar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.recibos_volver_a_contar))
            }
        } else {
            BotonContorno(onClick = alQuitar, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_quitar), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.recibos_no_es), Modifier.padding(start = Espacio.s))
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
