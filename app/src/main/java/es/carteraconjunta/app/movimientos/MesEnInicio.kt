package es.carteraconjunta.app.movimientos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.PROPORCION
import es.carteraconjunta.app.ui.componentes.aSangre
import es.carteraconjunta.app.ui.componentes.dosCirculos
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.GastoAcumulado
import es.carteraconjunta.core.analisis.RitmoHabitual
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/*
 * El mes en la primera pantalla: la frase que dice cómo va y, debajo, el dibujo de la frase. Las dos salen de lo mismo:
 * lo gastado hasta hoy (los gastos de *Totales*) y lo que se suele llevar gastado a estas alturas.
 */

/** Antes de este día no hay mes que comparar: una compra grande el día 2 no dice que se esté gastando de más. */
private const val DIA_PARA_COMPARAR = 5

/** Lo que se aparta como mucho para seguir siendo «lo habitual»: un 5 %, o 20 € si es más. */
private const val PARECIDO_POR_CIENTO = 5
private val PARECIDO = Dinero(2_000)

/**
 * La frase del mes de una vista: «Lleváis gastados **1.410 €** este mes, **132 € menos** de lo habitual.». En la vista de
 * una persona, con su nombre. En euros redondos: los céntimos están en la lista. Con los importes ocultos se queda la
 * comparación en tanto por ciento, que no dice cuánto se gasta. Con [cerrado], un mes que ya acabó: «En noviembre gastasteis…».
 *
 * [deCategorias] es lo gastado sin restar lo recibido por Bizum ([es.carteraconjunta.core.categorias.TotalesMes.gastosDeCategorias]):
 * si lo recibido lo cubre todo, los gastos son cero pero sí se ha gastado, y se dice así.
 */
@Composable
internal fun fraseDelMes(
    vista: Vista,
    nombre: String,
    gastado: Dinero,
    habitual: RitmoHabitual?,
    dia: Int,
    cerrado: YearMonth? = null,
    deCategorias: Dinero = gastado,
): String {
    val ocultos = LocalImportesOcultos.current
    val deSiempre = habitual?.medio?.getOrNull(dia - 1)?.takeIf { dia >= DIA_PARA_COMPARAR && it.centimos > 0 }
    val sujeto = when (vista) {
        Vista.TOTAL -> stringResource(R.string.mes_sujeto_total)
        Vista.CONJUNTA -> stringResource(R.string.mes_sujeto_conjunta)
        else -> stringResource(R.string.mes_sujeto_persona, nombre)
    }
    val cuanto = FormatoAnalisis.eurosRedondos(gastado)
    if (gastado.centimos == 0L && deCategorias.centimos > 0) {
        return if (cerrado == null) stringResource(R.string.mes_cubierto) else stringResource(R.string.mes_cerrado_cubierto, mesEnFrase(cerrado))
    }
    if (cerrado != null) return fraseDeMesCerrado(vista, nombre, cuanto, gastado, deSiempre.takeUnless { ocultos }, cerrado)
    if (gastado.centimos == 0L) {
        return when (vista) {
            Vista.TOTAL -> stringResource(R.string.mes_sin_gastos_total)
            Vista.CONJUNTA -> stringResource(R.string.mes_sin_gastos_conjunta)
            else -> stringResource(R.string.mes_sin_gastos_persona, nombre)
        }
    }
    if (deSiempre == null) return if (ocultos) stringResource(R.string.mes_oculto) else stringResource(R.string.mes_gastado, sujeto, cuanto)
    val diferencia = gastado - deSiempre
    val tamano = Dinero(Math.abs(diferencia.centimos))
    val parecido = seParece(tamano, deSiempre)
    if (ocultos) {
        val porCiento = Analisis.porcentaje(tamano, deSiempre)?.let { FormatoAnalisis.entero(it) }.orEmpty()
        return when {
            parecido -> stringResource(R.string.mes_oculto_como_siempre)
            diferencia.centimos > 0 -> stringResource(R.string.mes_oculto_mas, porCiento)
            else -> stringResource(R.string.mes_oculto_menos, porCiento)
        }
    }
    return when {
        parecido -> stringResource(R.string.mes_como_siempre, sujeto, cuanto)
        diferencia.centimos > 0 -> stringResource(R.string.mes_mas, sujeto, cuanto, FormatoAnalisis.eurosRedondos(tamano))
        else -> stringResource(R.string.mes_menos, sujeto, cuanto, FormatoAnalisis.eurosRedondos(tamano))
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
    BotonTexto(alPulsar, Modifier.offset(x = (-8).dp).heightIn(min = 48.dp)) {
        Text(texto, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** Un mes sin nada: ni gastos, ni ingresos, ni inversión. */
internal val TotalesMes.sinNada: Boolean
    get() = gastosDeCategorias.centimos == 0L && ingresos.centimos == 0L && invertido.centimos == 0L

private fun seParece(diferencia: Dinero, deSiempre: Dinero): Boolean =
    diferencia <= PARECIDO || diferencia.centimos * 100 <= deSiempre.centimos * PARECIDO_POR_CIENTO

/** La frase de un mes que ya acabó: «En noviembre gastasteis **2.627 €**, **132 € menos** de lo habitual.». */
@Composable
private fun fraseDeMesCerrado(vista: Vista, nombre: String, cuanto: String, gastado: Dinero, deSiempre: Dinero?, mes: YearMonth): String {
    val enElMes = mesEnFrase(mes)
    val sujeto = when (vista) {
        Vista.TOTAL -> stringResource(R.string.mes_cerrado_total, enElMes)
        Vista.CONJUNTA -> stringResource(R.string.mes_cerrado_conjunta, enElMes)
        else -> stringResource(R.string.mes_cerrado_persona, enElMes, nombre)
    }
    if (LocalImportesOcultos.current) return stringResource(R.string.mes_oculto)
    if (gastado.centimos == 0L) return stringResource(R.string.mes_cerrado_sin_gastos, enElMes)
    if (deSiempre == null) return stringResource(R.string.mes_cerrado, sujeto, cuanto)
    val diferencia = gastado - deSiempre
    val tamano = Dinero(Math.abs(diferencia.centimos))
    return when {
        seParece(tamano, deSiempre) -> stringResource(R.string.mes_cerrado_como_siempre, sujeto, cuanto)
        diferencia.centimos > 0 -> stringResource(R.string.mes_cerrado_mas, sujeto, cuanto, FormatoAnalisis.eurosRedondos(tamano))
        else -> stringResource(R.string.mes_cerrado_menos, sujeto, cuanto, FormatoAnalisis.eurosRedondos(tamano))
    }
}

/**
 * El dibujo del mes, de borde a borde: en escalera, lo gastado cada día hasta hoy; detrás, la franja en la que se mueve lo
 * habitual, y desde hoy, a puntos, hacia dónde va ([GastoAcumulado.proyeccion]), con la forma que suele tener el resto del
 * mes. Hoy lleva los dos círculos de la vista. Sin cifras en los ejes: las que importan están en la frase.
 */
@Composable
internal fun DibujoDelMes(acumulado: GastoAcumulado, habitual: RitmoHabitual?, vista: Vista, modifier: Modifier = Modifier) {
    val hoy = acumulado.actual.size
    if (hoy == 0) return
    val c = Conjunta.colores
    val papel = MaterialTheme.colorScheme.background
    val tinta = MaterialTheme.colorScheme.onSurface
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val medidor = rememberTextMeasurer()
    val estilo = MaterialTheme.typography.labelSmall
    val textoFin = Formato.fechaCorta(acumulado.mes.atEndOfMonth())
    // De un mes que ya acabó, el último día no es hoy.
    val textoHoy = if (YearMonth.from(AppConjunta.hoyMadridFecha()) == acumulado.mes) stringResource(R.string.mes_hoy, hoy) else textoFin
    val textoHabitual = stringResource(R.string.mes_lo_habitual)
    val ejes = remember(textoHoy, textoFin, textoHabitual, estilo, tinta, gris) {
        listOf(
            medidor.measure("1", estilo.copy(color = gris)),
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

    Canvas(modifier.fillMaxWidth().aSangre().height(ALTO).clearAndSetSemantics { contentDescription = descripcion }) {
        val dias = acumulado.diasMes
        val alEje = ejes[0].size.height + 8.dp.toPx()
        val abajo = size.height - alEje
        val arriba = 22.dp.toPx()
        val maximo = maxOf(ultimo.centimos, estimada.centimos, habitual?.alto?.last()?.centimos ?: 0L, 1L).toFloat()
        fun x(dia: Float) = dia / dias * size.width
        fun y(centimos: Long) = abajo - centimos / maximo * (abajo - arriba)

        // La franja de lo habitual: al final de cada día, entre lo poco y lo mucho de otros meses.
        if (habitual != null) {
            val franja = Path().apply {
                moveTo(0f, y(0))
                habitual.alto.forEachIndexed { i, v -> lineTo(x(i + 1f), y(v.centimos)) }
                for (i in habitual.bajo.indices.reversed()) lineTo(x(i + 1f), y(habitual.bajo[i].centimos))
                lineTo(0f, y(0))
                close()
            }
            drawPath(franja, c.hueco.copy(alpha = 0.55f))
        }

        // Hacia dónde va, con la forma de lo habitual en lo que queda de mes; sin él, en línea recta.
        val previsto = Path().apply {
            moveTo(x(hoy.toFloat()), y(ultimo.centimos))
            val base = habitual?.medio?.get(hoy - 1)?.centimos ?: 0L
            val quedaba = (habitual?.medio?.last()?.centimos ?: 0L) - base
            for (d in hoy + 1..dias) {
                val parte = if (habitual != null && quedaba > 0) (habitual.medio[d - 1].centimos - base).toFloat() / quedaba else (d - hoy).toFloat() / (dias - hoy)
                lineTo(x(d.toFloat()), y(ultimo.centimos + ((estimada.centimos - ultimo.centimos) * parte).toLong()))
            }
        }
        if (progreso.value >= 1f) {
            drawPath(previsto, gris, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 6.dp.toPx()))))
        }

        // Lo gastado, en escalera: cada gasto es un escalón.
        val linea = Path().apply {
            moveTo(0f, y(0))
            acumulado.actual.forEachIndexed { i, v ->
                lineTo(x(i.toFloat()), y(v.centimos))
                lineTo(x(i + 1f), y(v.centimos))
            }
        }
        val area = Path().apply {
            addPath(linea)
            lineTo(x(hoy.toFloat()), abajo)
            close()
        }
        clipRect(right = x(hoy.toFloat()) * progreso.value) {
            drawPath(area, papel)
            drawPath(area, c.acento.copy(alpha = 0.14f))
            drawPath(linea, c.acento, style = Stroke(2.5.dp.toPx()))
        }

        // El nombre de la franja, encima de su final o, si ahí está lo que se lleva gastado, debajo. Si tampoco cabe sin pisar
        // hoy ni la previsión, no va: la frase de arriba ya habla de lo habitual.
        if (habitual != null) {
            val nombre = ejes[3]
            val aire = 3.dp.toPx()
            val izquierda = size.width - Espacio.margen.toPx() - nombre.size.width
            val puntos = (hoy..dias).map { d ->
                val previstoEseDia = if (hoy == dias) ultimo.centimos else ultimo.centimos + (estimada.centimos - ultimo.centimos) * (d - hoy) / (dias - hoy)
                Offset(x(d.toFloat()), y(previstoEseDia))
            }
            val encima = (y(habitual.alto.last().centimos) - nombre.size.height - 4.dp.toPx()).coerceAtLeast(0f)
            val debajo = y(habitual.bajo.last().centimos) + 4.dp.toPx()
            fun libre(arribaDelTexto: Float): Boolean {
                val sitio = Rect(Offset(izquierda, arribaDelTexto), Size(nombre.size.width.toFloat(), nombre.size.height.toFloat()))
                return sitio.bottom <= abajo && puntos.withIndex().none { (i, p) ->
                    // Hoy lleva sus círculos, que ocupan más que un punto de la previsión.
                    sitio.inflate(if (i == 0) 11.dp.toPx() else aire).contains(p)
                }
            }
            val sitio = if (libre(encima)) encima else debajo.takeIf { libre(it) && izquierda > x(hoy.toFloat()) + aire }
            if (sitio != null) drawText(nombre, topLeft = Offset(izquierda, sitio))
        }

        // El eje, y hoy: su línea, su nombre y los dos círculos.
        drawRect(c.raya, Offset(0f, abajo), Size(size.width, 1.5.dp.toPx()))
        val xHoy = x(hoy.toFloat())
        drawRect(tinta, Offset(xHoy - 0.5.dp.toPx(), y(ultimo.centimos)), Size(1.dp.toPx(), abajo - y(ultimo.centimos) + 5.dp.toPx()))
        val alto = 13.dp.toPx()
        val ancho = if (vista == Vista.TOTAL || vista == Vista.CONJUNTA) alto * PROPORCION else alto
        val aro = 2.dp.toPx()
        val centro = Offset(xHoy.coerceIn(ancho / 2 + 2 * aro, size.width - ancho / 2 - 2 * aro), y(ultimo.centimos))
        drawRoundRect(papel, centro - Offset(ancho / 2 + aro, alto / 2 + aro), Size(ancho + 2 * aro, alto + 2 * aro), CornerRadius(alto))
        when (vista) {
            Vista.TOTAL -> dosCirculos(c.uno, c.dos, c.ambos, centro = centro, alto = alto)
            Vista.CONJUNTA -> dosCirculos(c.hueco, c.hueco, c.ambos, centro = centro, alto = alto)
            else -> drawCircle(c.acento, alto / 2, centro)
        }
        val pie = abajo + 7.dp.toPx()
        val margen = Espacio.margen.toPx()
        val nombreHoy = ejes[1]
        val xNombre = (xHoy - nombreHoy.size.width / 2f).coerceIn(margen, size.width - margen - nombreHoy.size.width)
        drawText(nombreHoy, topLeft = Offset(xNombre, pie))
        val aire = 10.dp.toPx()
        if (xNombre > margen + ejes[0].size.width + aire) drawText(ejes[0], topLeft = Offset(margen, pie))
        val xFin = size.width - margen - ejes[2].size.width
        if (xNombre + nombreHoy.size.width + aire < xFin) drawText(ejes[2], topLeft = Offset(xFin, pie))
    }
}

private val ALTO = 176.dp
