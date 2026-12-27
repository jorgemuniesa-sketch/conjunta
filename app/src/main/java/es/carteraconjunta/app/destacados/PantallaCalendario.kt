package es.carteraconjunta.app.destacados

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.componentes.BandaAviso
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.Gravedad
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
import es.carteraconjunta.app.ui.graficos.SinEncoger
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.Comercios
import es.carteraconjunta.core.analisis.DiaDelCalendario
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import java.time.LocalDate
import java.time.YearMonth

/*
 * La pantalla «Calendario», dentro de Inicio: lo que se espera que entre y salga en los próximos 60 días en las cuentas
 * de la vista elegida, mes a mes en una cuadrícula, con el saldo previsto de cada día en un gráfico y, arriba, si el
 * saldo llega a la próxima nómina. Pinta lo que ya calcula [RepositorioDestacados] (el calendario de cada vista va con
 * su previsión del mes). Tocar un día enseña lo previsto y lo que ya llegó; tocar el gráfico elige ese día.
 */

/**
 * El calendario de la vista elegida. [volverA] es el nombre de la pantalla a la que lleva [alVolver] (Inicio, o los
 * recibos si se abrió desde allí).
 */
@Composable
internal fun ContenidoCalendario(app: AppConjunta, volverA: String, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val inicio by recordarDestacadosDeInicio(app)
    val vista = vistaElegida(app)
    val datos = inicio?.get(vista)
    BackHandler(onBack = alVolver)
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.s, bottom = Espacio.xxl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
            BotonVolver(volverA, alVolver)
            TituloPantalla(stringResource(R.string.calendario_titulo), descripcion = stringResource(R.string.calendario_ayuda))
        }
        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, { app.preferencias.elegirVista(it) })
        val calendario = datos?.calendario
        when {
            // Mientras llega el primer cálculo no se dice que no hay nada: aún no se sabe.
            datos == null -> EsqueletoCalendario()
            calendario == null || !calendario.conSeries -> Tarjeta {
                EstadoVacio(
                    stringResource(R.string.calendario_vacio_titulo),
                    stringResource(R.string.calendario_vacio_texto),
                )
            }
            else -> CalendarioDeVista(calendario, datos.cuentas, inicio?.get(Vista.TOTAL)?.cuentas ?: datos.cuentas, sujeto(app, vista))
        }
    }
}

/** El esqueleto mientras se calcula: el panel de la frase, el mes con sus semanas y la tarjeta del día. */
@Composable
private fun EsqueletoCalendario() {
    Esqueleto {
        Hueso(Modifier.fillMaxWidth().height(184.dp), MaterialTheme.shapes.extraLarge)
        Tarjeta(separacion = Espacio.s) {
            Hueso(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.4f).height(20.dp))
            repeat(5) {
                Row(horizontalArrangement = Arrangement.spacedBy(ESPACIO_CASILLAS)) {
                    repeat(7) { Hueso(Modifier.weight(1f).height(52.dp), MaterialTheme.shapes.small) }
                }
            }
        }
    }
}

/** Quién llega o no a la nómina en la frase de arriba: la conjunta, la persona de la vista o el total. */
@Composable
@ReadOnlyComposable
private fun sujeto(app: AppConjunta, vista: Vista): String = when (vista) {
    Vista.CONJUNTA -> stringResource(R.string.calendario_sujeto_conjunta)
    Vista.P1 -> app.preferencias.nombre(Persona.P1)
    Vista.P2 -> app.preferencias.nombre(Persona.P2)
    Vista.TOTAL -> stringResource(R.string.calendario_sujeto_total)
}

/** Lo de una vista con algo previsto: la frase, el mes, el día elegido, el gráfico y la nota. */
@Composable
private fun CalendarioDeVista(calendario: Calendario, cuentas: Map<String, Cuenta>, todas: Map<String, Cuenta>, sujeto: String) {
    val hoy = calendario.hoy
    val meses = calendario.meses
    // El día elegido y el mes a la vista se recuerdan por su texto; al cambiar de vista siguen siendo los mismos días.
    var elegidoTexto by rememberSaveable { mutableStateOf(hoy.toString()) }
    var mesTexto by rememberSaveable { mutableStateOf(YearMonth.from(hoy).toString()) }
    val elegido = LocalDate.parse(elegidoTexto).takeIf { calendario.dia(it) != null } ?: hoy
    val mes = YearMonth.parse(mesTexto).takeIf { it in meses } ?: YearMonth.from(hoy)
    // El día del gráfico: el más bajo hasta que se elige otro, en el gráfico o en el mes.
    var graficoTexto by rememberSaveable { mutableStateOf<String?>(null) }
    val elegir = { fecha: LocalDate ->
        elegidoTexto = fecha.toString()
        if (!fecha.isBefore(hoy)) graficoTexto = fecha.toString()
    }
    val resumen = remember(calendario) { ResumenCalendario.de(calendario) }
    // Con varias cuentas, una que se quedaría en negativo se dice aparte: la suma puede no verlo.
    val conVariasCuentas = calendario.cuentas.size > 1

    if (resumen != null) {
        TarjetaResumen(resumen, calendario, todas, sujeto)
    } else {
        BandaAviso(stringResource(R.string.calendario_sin_saldo), gravedad = Gravedad.INFORMACION)
    }
    if (conVariasCuentas) calendario.enNegativo.forEach { AvisoCuentaEnNegativo(it.tramo, cuentas[it.cuentaId], hoy) }

    Tarjeta(separacion = Espacio.m, relleno = Espacio.l) {
        CabeceraMes(
            mes,
            anterior = meses.indexOf(mes).takeIf { it > 0 }?.let { i -> { mesTexto = meses[i - 1].toString() } },
            siguiente = meses.indexOf(mes).takeIf { it in 0 until meses.lastIndex }?.let { i -> { mesTexto = meses[i + 1].toString() } },
        )
        Cuadricula(mes, calendario, elegido, alElegir = elegir)
        LeyendaMes(conNegativo = calendario.futuros.any { (it.saldo ?: Dinero.CERO).esNegativo })
    }
    DetalleDelDia(calendario.dia(elegido), elegido, calendario, cuentas, conVariasCuentas)
    if (calendario.total != null) {
        GraficoSaldo(
            calendario,
            cuentas,
            graficoTexto?.let(LocalDate::parse),
            alMarcar = { fecha -> graficoTexto = fecha.toString() },
        ) { fecha ->
            elegidoTexto = fecha.toString()
            graficoTexto = fecha.toString()
            mesTexto = YearMonth.from(fecha).toString()
        }
    }
    Text(
        stringResource(R.string.calendario_nota),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---- La frase de arriba ----

/**
 * La respuesta a «¿llega hasta la nómina?»: con lo que queda al llegar la nómina (o a los 60 días), grande; la frase; el
 * saldo de hoy y lo más bajo ([FilasDelSaldo]). Si no baja de cero, en el panel de tinta; si se quedaría en negativo, en
 * una tarjeta con el aviso en rojo y la cifra con su signo: se ve sin leer, y se entiende leyendo.
 */
@Composable
private fun TarjetaResumen(resumen: ResumenCalendario, calendario: Calendario, todas: Map<String, Cuenta>, sujeto: String) {
    val hoy = calendario.hoy
    val frase = fraseDelResumen(resumen, sujeto, hoy)
    val final = calendario.hastaLaNomina?.final ?: calendario.total?.final ?: return
    // Sin nómina, la cifra es el saldo del último día, con su fecha: sin ella se leía como lo más bajo de la frase.
    val etiquetaFinal = if (calendario.hastaLaNomina != null) {
        stringResource(R.string.calendario_al_llegar_nomina)
    } else {
        stringResource(R.string.calendario_dentro_de_60, fechaCorta(calendario.hasta, hoy))
    }
    val nominaFuera = calendario.nomina?.takeIf { !calendario.nominaEnLaVista }?.let { n ->
        stringResource(R.string.calendario_nomina_fuera, nombreDeCuenta(todas[n.cuentaId]))
    }
    // Debajo, el saldo de hoy y, si cae otro día que el de la cifra grande, lo más bajo con su día (decidido por el
    // dueño el 25 de octubre de 2026): sin el de hoy no se sabía de dónde se parte.
    val filas = FilasDelSaldo.de(calendario)
    val etiquetaHoy = stringResource(R.string.calendario_resumen_hoy)
    val etiquetaMinimo = stringResource(R.string.calendario_lo_mas_bajo)
    val diaMinimo = filas?.diaMinimo?.let { dia -> if (dia == hoy) stringResource(R.string.calendario_hoy) else fechaCorta(dia, hoy) }
    val contenido: @Composable (Color, Color, Color, Color) -> Unit = { principal, secundario, cifra, raya ->
        Text(etiquetaFinal, style = MaterialTheme.typography.labelLarge, color = secundario)
        TextoImporte(aproximado(final.formatear(), resumen.aproximado), estilo = MaterialTheme.typography.displaySmall, color = cifra)
        Text(frase, style = MaterialTheme.typography.bodyMedium, color = principal, modifier = Modifier.padding(top = Espacio.xs))
        if (nominaFuera != null) Text(nominaFuera, style = MaterialTheme.typography.bodySmall, color = secundario)
        if (filas != null) {
            Box(Modifier.padding(top = Espacio.s).fillMaxWidth().height(1.dp).background(raya))
            // En la tarjeta roja, el saldo de hoy va en rojo solo si ya es negativo.
            val colorHoy = if (resumen.enNegativo && !filas.hoy.esNegativo) principal else cifra
            FilaDelResumen(etiquetaHoy, null, filas.hoy.formatear(), secundario, colorHoy)
            if (filas.minimo != null && diaMinimo != null) {
                FilaDelResumen(etiquetaMinimo, diaMinimo, aproximado(filas.minimo.formatear(), resumen.aproximado), secundario, cifra)
            }
        }
    }
    if (resumen.enNegativo) {
        val c = Conjunta.colores
        Tarjeta(separacion = Espacio.xs, relleno = Espacio.xl) {
            Row(
                Modifier.padding(bottom = Espacio.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            ) {
                IconoCirculo(R.drawable.ic_error_circulo, c.negativo, tamano = 32.dp, descripcion = stringResource(R.string.destacados_gravedad_alerta))
                Text(stringResource(R.string.calendario_aviso_negativo), style = MaterialTheme.typography.titleSmall, color = c.negativo)
            }
            contenido(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.onSurfaceVariant, c.negativo, Conjunta.colores.trazo)
        }
    } else {
        val blanco = MaterialTheme.colorScheme.onSurface
        TarjetaDestacada { contenido(blanco.copy(alpha = 0.92f), blanco.copy(alpha = 0.75f), blanco, blanco.copy(alpha = 0.14f)) }
    }
}

/** Una fila bajo la cifra grande: la etiqueta (y, debajo, su día) a la izquierda y el importe a la derecha. */
@Composable
private fun FilaDelResumen(etiqueta: String, detalle: String?, importe: String, secundario: Color, colorImporte: Color) {
    Row(
        Modifier.fillMaxWidth().padding(top = Espacio.xs).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Espacio.m)) {
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = secundario)
            if (detalle != null) Text(detalle, style = MaterialTheme.typography.bodySmall, color = secundario)
        }
        Text(importe, style = MaterialTheme.typography.titleMedium, color = colorImporte)
    }
}

/**
 * La frase de [resumen] con [sujeto] delante. Si llega a la nómina, sin cifras: con cuánto llega es la cifra grande de
 * encima y lo más bajo, si es otro día, la fila de debajo («El total llega a la nómina del 28 con 10.613,63 €» repetía la
 * cifra grande).
 */
@Composable
internal fun fraseDelResumen(resumen: ResumenCalendario, sujeto: String, hoy: LocalDate): String = when (resumen) {
    is ResumenCalendario.Llega -> if (resumen.minimoDesdeAntes) {
        stringResource(R.string.calendario_llega_desde, sujeto, delDia(resumen.nomina, hoy), elDia(resumen.diaMinimo, hoy))
    } else if (resumen.minimoAlLlegar) {
        stringResource(R.string.calendario_llega_justo, sujeto, delDia(resumen.nomina, hoy))
    } else {
        stringResource(R.string.calendario_llega, sujeto, delDia(resumen.nomina, hoy))
    }
    is ResumenCalendario.NoLlega -> when {
        resumen.yaEnNegativo && resumen.diaMinimo == hoy ->
            stringResource(R.string.calendario_ya_negativo_sin_mas, sujeto, resumen.minimo.formatear(), delDia(resumen.nomina, hoy))
        resumen.yaEnNegativo -> stringResource(
            R.string.calendario_ya_negativo,
            sujeto,
            resumen.saldoHoy.formatear(),
            delDia(resumen.nomina, hoy),
            resumen.minimo.formatear(),
            elDia(resumen.diaMinimo, hoy),
        )
        resumen.unSoloDia -> stringResource(R.string.calendario_no_llega, sujeto, resumen.minimo.formatear(), elDia(resumen.diaMinimo, hoy), diasAntes(resumen.diasAntes))
        else -> stringResource(
            R.string.calendario_no_llega_y_baja,
            sujeto,
            elDia(resumen.primerDia, hoy),
            diasAntes(resumen.diasAntes),
            resumen.minimo.formatear(),
            elDia(resumen.diaMinimo, hoy),
        )
    }
    is ResumenCalendario.SinNomina -> stringResource(R.string.calendario_sin_nomina, sujeto, resumen.minimo.formatear(), elDia(resumen.diaMinimo, hoy))
    is ResumenCalendario.SinNominaEnNegativo -> when {
        resumen.yaEnNegativo -> stringResource(
            R.string.calendario_sin_nomina_ya_negativo,
            sujeto,
            resumen.saldoHoy.formatear(),
            resumen.minimo.formatear(),
            elDia(resumen.diaMinimo, hoy),
        )
        resumen.primerDia == resumen.diaMinimo ->
            stringResource(R.string.calendario_sin_nomina_negativo_justo, sujeto, resumen.minimo.formatear(), elDia(resumen.diaMinimo, hoy))
        else -> stringResource(
            R.string.calendario_sin_nomina_negativo,
            sujeto,
            elDia(resumen.primerDia, hoy),
            resumen.minimo.formatear(),
            elDia(resumen.diaMinimo, hoy),
        )
    }
}

/** `hoy`, `el 20` o, de otro mes, `el 3 nov` (con el año si no es este). */
@Composable
@ReadOnlyComposable
internal fun elDia(fecha: LocalDate, hoy: LocalDate): String = when {
    fecha == hoy -> stringResource(R.string.calendario_hoy)
    YearMonth.from(fecha) == YearMonth.from(hoy) -> stringResource(R.string.calendario_el_dia, fecha.dayOfMonth)
    else -> stringResource(R.string.calendario_el_dia_mes, Formato.fecha(fecha, hoy))
}

/** `de hoy`, `del 28` o, de otro mes, `del 28 nov`: para decir de qué nómina se habla. */
@Composable
@ReadOnlyComposable
internal fun delDia(fecha: LocalDate, hoy: LocalDate): String = when {
    !fecha.isAfter(hoy) -> stringResource(R.string.calendario_de_hoy)
    YearMonth.from(fecha) == YearMonth.from(hoy) -> stringResource(R.string.calendario_del_dia, fecha.dayOfMonth)
    else -> stringResource(R.string.calendario_del_dia_mes, Formato.fecha(fecha, hoy))
}

/** `el día antes de la nómina`, `dos días antes de la nómina`… con letra hasta diez. */
@Composable
private fun diasAntes(dias: Int): String {
    val numeros = stringArrayResource(R.array.calendario_numeros)
    return pluralStringResource(R.plurals.calendario_dias_antes, dias, numeros.getOrNull(dias) ?: dias.toString())
}

/** Una cuenta de la vista que se quedaría en negativo, con varias cuentas en la vista: como el aviso de «Próximos cargos». */
@Composable
private fun AvisoCuentaEnNegativo(tramo: es.carteraconjunta.core.analisis.TramoDeSaldo, cuenta: Cuenta?, hoy: LocalDate) {
    val nombre = nombreDeCuenta(cuenta)
    val texto = if (tramo.inicial.esNegativo) {
        stringResource(R.string.calendario_cuenta_ya_negativo, nombre, tramo.inicial.formatear())
    } else {
        stringResource(
            R.string.calendario_cuenta_negativo,
            nombre,
            elDia(tramo.primerDiaEnNegativo ?: tramo.diaMinimo, hoy),
            tramo.minimo.formatear(),
            elDia(tramo.diaMinimo, hoy),
        )
    }
    BandaAviso(texto, gravedad = Gravedad.NEGATIVO)
}

// ---- El mes ----

/** El mes a la vista, como título de su tarjeta, con las flechas para ir al anterior y al siguiente (si los hay). */
@Composable
private fun CabeceraMes(mes: YearMonth, anterior: (() -> Unit)?, siguiente: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FlechaMes(R.drawable.ic_chevron_izquierda, stringResource(R.string.calendario_mes_anterior), anterior)
        Text(
            Formato.mesLargo(mes).replaceFirstChar { it.uppercaseChar() },
            Modifier.weight(1f).semantics { heading() },
            // Título de la tarjeta, no de la pantalla: no compite con la cifra de arriba.
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        FlechaMes(R.drawable.ic_chevron_derecha, stringResource(R.string.calendario_mes_siguiente), siguiente)
    }
}

/** Una flecha del mes: un círculo del color de las baldosas, 48 dp para el dedo; sin mes al que ir, apagada. */
@Composable
private fun FlechaMes(@DrawableRes icono: Int, descripcion: String, alPulsar: (() -> Unit)?) {
    val haptico = LocalHapticFeedback.current
    IconButton(
        onClick = {
            haptico.performHapticFeedback(HapticFeedbackType.SegmentTick)
            alPulsar?.invoke()
        },
        enabled = alPulsar != null,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = colorBaldosa(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        ),
    ) {
        Icon(painterResource(icono), contentDescription = descripcion, modifier = Modifier.size(20.dp))
    }
}

/** Lo que separa una casilla de otra, en las dos direcciones. */
private val ESPACIO_CASILLAS = 4.dp

/** Las semanas de [mes], de lunes a domingo, con cada día en su baldosa. */
@Composable
private fun Cuadricula(mes: YearMonth, calendario: Calendario, elegido: LocalDate, alElegir: (LocalDate) -> Unit) {
    val letras = stringResource(R.string.calendario_semana).split(',')
    val hueco = mes.atDay(1).dayOfWeek.value - 1
    val casillas: List<LocalDate?> = List(hueco) { null } + (1..mes.lengthOfMonth()).map { mes.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(ESPACIO_CASILLAS)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(ESPACIO_CASILLAS)) {
            letras.forEachIndexed { i, l ->
                Text(
                    l,
                    Modifier.weight(1f).padding(bottom = Espacio.xs),
                    style = MaterialTheme.typography.labelMedium,
                    // El fin de semana, un poco más apagado: ayuda a leer la semana de un vistazo.
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (i >= 5) 0.7f else 1f),
                    textAlign = TextAlign.Center,
                )
            }
        }
        casillas.chunked(7).forEach { semana ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ESPACIO_CASILLAS)) {
                (0 until 7).forEach { i ->
                    val fecha = semana.getOrNull(i)
                    if (fecha == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        Casilla(fecha, calendario.dia(fecha), calendario.hoy, fecha == elegido, Modifier.weight(1f).fillMaxHeight()) { alElegir(fecha) }
                    }
                }
            }
        }
    }
}

/**
 * Un día en su baldosa: el número y, debajo, lo que cambia el saldo de la vista. Hoy lleva un aro del verde de la marca;
 * el día elegido, la baldosa entera en ese verde. Los días que vienen van sobre el color de las baldosas; los pasados,
 * al aire y más apagados; con el saldo previsto en negativo, en rojo suave y con el número en rojo. Fuera de los 60
 * días, apagado y sin tocar.
 */
@Composable
private fun Casilla(fecha: LocalDate, dia: DiaDelCalendario?, hoy: LocalDate, elegida: Boolean, modifier: Modifier, alTocar: () -> Unit) {
    val c = Conjunta.colores
    val esquema = MaterialTheme.colorScheme
    val esHoy = fecha == hoy
    val pasado = fecha.isBefore(hoy)
    val negativo = dia?.saldo?.esNegativo == true
    val fuera = dia == null
    val forma = MaterialTheme.shapes.small
    val fondo by animateColorAsState(
        when {
            elegida -> esquema.primary
            negativo -> c.negativoSuave
            fuera || pasado -> Color.Transparent
            else -> colorBaldosa()
        },
        tween(Animacion.CORTO),
        label = "casilla",
    )
    val descripcion = descripcionCasilla(fecha, dia, hoy)
    val haptico = LocalHapticFeedback.current
    Column(
        modifier
            .heightIn(min = 56.dp)
            .clip(forma)
            .background(fondo)
            // Hoy, siempre con su aro: del verde de la marca o, si además es el elegido, claro sobre el verde.
            .then(if (esHoy) Modifier.border(BorderStroke(1.5.dp, if (elegida) esquema.onPrimary.copy(alpha = 0.6f) else esquema.primary), forma) else Modifier)
            .then(
                if (dia != null) {
                    Modifier.clickable(role = Role.Button) {
                        if (!elegida) haptico.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        alTocar()
                    }
                } else {
                    Modifier
                },
            )
            .clearAndSetSemantics {
                contentDescription = descripcion
                // Solo el día elegido dice «seleccionado»: con el estado en todos, cada día se leía como algo que se
                // marca y se desmarca («no seleccionado»), cuando es un botón que enseña lo de ese día.
                if (elegida) selected = true
            }
            .padding(vertical = Espacio.s, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        val colorNumero = when {
            elegida -> esquema.onPrimary
            fuera -> esquema.onSurfaceVariant.copy(alpha = 0.4f)
            negativo -> c.negativo
            esHoy -> esquema.primary
            pasado -> esquema.onSurfaceVariant
            else -> esquema.onSurface
        }
        Text(
            fecha.dayOfMonth.toString(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (esHoy || elegida) FontWeight.Bold else FontWeight.Medium,
            color = colorNumero,
        )
        if (dia != null && !dia.vacio) {
            val neto = dia.neto
            val color = when {
                elegida -> esquema.onPrimary.copy(alpha = 0.9f)
                pasado -> esquema.onSurfaceVariant.copy(alpha = 0.75f)
                neto.centimos > 0 && dia.entra.centimos > 0 -> MaterialTheme.colorScheme.onSurface
                neto.centimos < 0 && dia.sale.centimos > 0 -> esquema.onSurface
                else -> esquema.onSurfaceVariant
            }
            if (neto.centimos == 0L) {
                // Un traspaso entre cuentas de la vista: se mueve dinero, pero el saldo de la vista no cambia.
                Box(Modifier.padding(top = 4.dp).size(5.dp).clip(CircleShape).background(color))
            } else {
                // Se encoge si no cabe (miles con la letra grande): nunca se corta.
                TextoImporte(
                    (if (dia.aproximado && !pasado) "≈" else "") + CifraDeDia.corta(neto),
                    estilo = MaterialTheme.typography.labelSmall,
                    color = color,
                )
            }
        }
    }
}

/** Lo que se lee de una casilla: el día, lo que cambia y el saldo previsto. */
@Composable
private fun descripcionCasilla(fecha: LocalDate, dia: DiaDelCalendario?, hoy: LocalDate): String {
    val partes = listOfNotNull(
        stringResource(R.string.calendario_casilla_hoy).takeIf { fecha == hoy },
        when {
            dia == null -> null
            dia.vacio -> stringResource(R.string.calendario_casilla_nada)
            // Antes de hoy, lo que llegó; después, lo previsto; hoy, las dos cosas.
            fecha.isBefore(hoy) -> stringResource(R.string.calendario_casilla_llegado, FormatoDestacados.conSigno(dia.neto))
            fecha.isAfter(hoy) -> stringResource(R.string.calendario_casilla_previsto, FormatoDestacados.conSigno(dia.neto))
            else -> stringResource(R.string.calendario_casilla_neto, FormatoDestacados.conSigno(dia.neto))
        },
        dia?.saldo?.let { stringResource(R.string.calendario_casilla_saldo, it.formatear()) },
    )
    return stringResource(R.string.calendario_casilla, fechaLarga(fecha), partes.joinToString(", "))
}

/**
 * Qué es cada marca de la cuadrícula: los días pasados (lo que llegó, sin fondo) y los que vienen (lo previsto, con el
 * fondo de las baldosas), con el mismo estilo que los días; hoy, el día elegido y, si lo hay, el saldo en negativo.
 * Decorativa para TalkBack: cada casilla ya lo dice.
 */
@Composable
private fun LeyendaMes(conNegativo: Boolean) {
    val esquema = MaterialTheme.colorScheme
    FlowRow(
        Modifier.fillMaxWidth().padding(top = Espacio.xs).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(Espacio.l),
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        MarcaLeyenda(stringResource(R.string.calendario_leyenda_llego)) { MuestraDia(pasado = true) }
        MarcaLeyenda(stringResource(R.string.calendario_leyenda_previsto)) { MuestraDia(pasado = false) }
        MarcaLeyenda(stringResource(R.string.calendario_casilla_hoy)) {
            Box(Modifier.size(12.dp).border(1.5.dp, esquema.primary, MaterialTheme.shapes.extraSmall))
        }
        MarcaLeyenda(stringResource(R.string.calendario_leyenda_elegido)) {
            Box(Modifier.size(12.dp).clip(MaterialTheme.shapes.extraSmall).background(esquema.primary))
        }
        if (conNegativo) {
            MarcaLeyenda(stringResource(R.string.calendario_leyenda_negativo)) {
                Box(Modifier.size(12.dp).clip(MaterialTheme.shapes.extraSmall).background(Conjunta.colores.negativoSuave))
            }
        }
    }
}

/**
 * Un día en pequeño para la leyenda, con el estilo de [Casilla]: la forma de la baldosa, su fondo solo si el día está
 * por venir, y una cifra (el €) con la letra y el color de los importes de ese día.
 */
@Composable
private fun MuestraDia(pasado: Boolean) {
    val esquema = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (pasado) Color.Transparent else colorBaldosa())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "€",
            style = MaterialTheme.typography.labelSmall,
            color = if (pasado) esquema.onSurfaceVariant.copy(alpha = 0.75f) else esquema.onSurface,
        )
    }
}

@Composable
private fun MarcaLeyenda(texto: String, marca: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        marca()
        Text(texto, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- El día elegido ----

/** El día elegido: su saldo previsto, lo que se espera y lo que ya llegó. */
@Composable
private fun DetalleDelDia(dia: DiaDelCalendario?, fecha: LocalDate, calendario: Calendario, cuentas: Map<String, Cuenta>, conVariasCuentas: Boolean) {
    val hoy = calendario.hoy
    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(fechaLarga(fecha).replaceFirstChar { it.uppercaseChar() }, icono = R.drawable.ic_calendario)
        if (dia == null) {
            Texto(stringResource(R.string.calendario_dia_fuera))
            return@Tarjeta
        }
        val saldo = dia.saldo
        if (saldo != null) {
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                verticalArrangement = Arrangement.spacedBy(Espacio.xs),
            ) {
                val aproximado = calendario.futuros.takeWhile { !it.fecha.isAfter(fecha) }.any { it.aproximado }
                FilaDato(
                    stringResource(R.string.calendario_dia_saldo),
                    aproximado(saldo.formatear(), aproximado),
                    color = if (saldo.esNegativo) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurface,
                    destacada = true,
                )
                if (conVariasCuentas) {
                    dia.saldos.forEach { (id, importe) ->
                        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                            Text(
                                nombreDeCuenta(cuentas[id]),
                                Modifier.weight(1f).padding(end = Espacio.m),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                importe.formatear(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (importe.esNegativo) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (dia.previstos.isNotEmpty()) {
            Seccion(stringResource(R.string.calendario_dia_previsto))
            dia.previstos.forEach { FilaPrevisto(it, cuentas[it.cuentaId].takeIf { cuentas.size > 1 }) }
        }
        if (dia.llegados.isNotEmpty()) {
            Seccion(stringResource(R.string.calendario_dia_llegado))
            dia.llegados.forEach { FilaLlegado(it, cuentas[it.cuentaId].takeIf { cuentas.size > 1 }) }
        }
        if (dia.vacio) {
            Texto(stringResource(if (fecha.isBefore(hoy)) R.string.calendario_dia_nada_pasado else R.string.calendario_dia_nada_futuro))
        }
    }
}

@Composable
private fun Seccion(texto: String) {
    Text(
        texto,
        Modifier.padding(top = Espacio.xs).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Texto(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Algo previsto: su categoría, el concepto, de qué cuenta y cada cuánto, y el importe con su signo (≈ si varía). */
@Composable
private fun FilaPrevisto(previsto: Previsto, cuenta: Cuenta?) {
    val notas = listOfNotNull(
        previsto.categoria?.nombre,
        cuenta?.let { nombreDeCuenta(it) },
        when (previsto.cadaMeses) {
            0, 1 -> null
            12 -> stringResource(R.string.proximos_cada_ano)
            else -> pluralStringResource(R.plurals.proximos_cada_meses, previsto.cadaMeses, previsto.cadaMeses)
        },
        stringResource(R.string.proximos_con_retraso).takeIf { previsto.atrasado },
    )
    val nombre = when {
        previsto.clave.startsWith("plan:") -> stringResource(R.string.calendario_plan)
        else -> FormatoDestacados.concepto(previsto.nombre)
            ?: stringResource(if (previsto.entra) R.string.proximos_ingreso_sin_concepto else R.string.proximos_cargo_sin_concepto)
    }
    val color = when (previsto.clase) {
        ClasePrevisto.INGRESO -> MaterialTheme.colorScheme.onSurface
        ClasePrevisto.CARGO -> MaterialTheme.colorScheme.onSurface
        // Un traspaso o una inversión no es gasto ni ingreso: sin color.
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val importe = FormatoDestacados.conSigno(previsto.efecto)
    FilaDelDia(
        previsto.categoria,
        nombre,
        notas.joinToString(" · "),
        aproximado(importe, previsto.variable),
        color,
        notasEnAmbar = previsto.atrasado,
        leido = if (previsto.variable) stringResource(R.string.proximos_aproximado_descripcion, importe) else importe,
    )
}

/** Un movimiento que ya llegó ese día. */
@Composable
private fun FilaLlegado(m: Movimiento, cuenta: Cuenta?) {
    val nombre = FormatoDestacados.concepto(Comercios.texto(m))
        ?: stringResource(if (m.importe.centimos > 0) R.string.proximos_ingreso_sin_concepto else R.string.proximos_cargo_sin_concepto)
    val notas = listOfNotNull(m.categoria?.nombre, cuenta?.let { nombreDeCuenta(it) })
    val color = when {
        Totales.cambiaDeSitio(m) -> MaterialTheme.colorScheme.onSurfaceVariant
        m.importe.centimos > 0 -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface
    }
    val importe = FormatoDestacados.conSigno(m.importe)
    FilaDelDia(m.categoria, nombre, notas.joinToString(" · "), importe, color, notasEnAmbar = false, leido = importe)
}

@Composable
private fun FilaDelDia(
    categoria: es.carteraconjunta.core.modelo.Categoria?,
    nombre: String,
    notas: String,
    importe: String,
    color: Color,
    notasEnAmbar: Boolean,
    leido: String,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(categoria, tamano = 40.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (notas.isNotEmpty()) {
                Text(
                    notas,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (notasEnAmbar) Conjunta.colores.atencion else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(importe, Modifier.semantics { contentDescription = leido }, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1)
    }
}

// ---- El gráfico ----

/**
 * El saldo previsto de hoy al último día, con la línea del cero. Marca lo más bajo hasta que se elige otro día; en la
 * vista total, la suma o cada cuenta. Tocar el gráfico elige ese día también en el mes.
 */
@Composable
private fun GraficoSaldo(
    calendario: Calendario,
    cuentas: Map<String, Cuenta>,
    elegido: LocalDate?,
    alMarcar: (LocalDate) -> Unit,
    alElegir: (LocalDate) -> Unit,
) {
    val total = calendario.total ?: return
    val futuros = calendario.futuros
    val fechas = remember(futuros) { futuros.map { it.fecha } }
    var porCuenta by rememberSaveable { mutableStateOf(false) }
    val varias = calendario.cuentas.size > 1
    val c = Conjunta.colores
    val nombres = calendario.cuentas.map { nombreDeCuenta(cuentas[it.cuentaId]) }
    val suma = stringResource(R.string.calendario_grafico_suma)
    val deSaldo = remember(futuros, porCuenta && varias, nombres, c) {
        if (porCuenta && varias) {
            calendario.cuentas.mapIndexed { i, s -> Linea(nombres[i], futuros.map { it.saldos[s.cuentaId]?.centimos ?: 0L }, c.serie(i), conArea = false) }
        } else {
            listOf(Linea(suma, futuros.map { it.saldo?.centimos ?: 0L }, c.acento))
        }
    }
    // El cero, siempre marcado con su línea de referencia: dice de un vistazo cuánto falta para quedarse sin nada.
    val lineas = deSaldo
    val indiceMinimo = fechas.indexOf(total.diaMinimo).coerceAtLeast(0)
    val indice = elegido?.let { fechas.indexOf(it) }?.takeIf { it >= 0 } ?: indiceMinimo
    val dia = futuros.getOrNull(indice)
    val hoy = calendario.hoy
    // Mientras el dedo se arrastra por el gráfico solo cambia el día del gráfico; el mes y el día de arriba se ponen al
    // soltar. Si cambiaran con cada día, la cuadrícula y el detalle (que van encima) crecerían y encogerían y el gráfico
    // subiría y bajaría bajo el dedo.
    var arrastrando by remember { mutableStateOf(false) }
    val marcado = remember { arrayOfNulls<LocalDate>(1) }
    Tarjeta(separacion = Espacio.m) {
        CabeceraSeccion(stringResource(R.string.calendario_grafico_titulo), icono = R.drawable.ic_grafico)
        if (varias) {
            Segmentado(
                opciones = listOf(suma, stringResource(R.string.calendario_grafico_por_cuenta)),
                elegida = if (porCuenta) 1 else 0,
                alElegir = { porCuenta = it == 1 },
            )
        }
        val saldoDelDia = dia?.saldo
        if (dia != null && saldoDelDia != null) SinEncoger(fechas, Modifier.fillMaxWidth()) {
            val cuando = fechaCorta(dia.fecha, hoy).takeIf { dia.fecha != hoy } ?: stringResource(R.string.calendario_hoy)
            Text(
                if (indice == indiceMinimo) {
                    stringResource(R.string.calendario_grafico_minimo, cuando, saldoDelDia.formatear())
                } else {
                    stringResource(R.string.calendario_grafico_dia, cuando.replaceFirstChar { it.uppercaseChar() }, saldoDelDia.formatear())
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (saldoDelDia.esNegativo) c.negativo else MaterialTheme.colorScheme.onSurface,
            )
        }
        GraficoLineas(
            fechas = fechas,
            lineas = lineas,
            seleccion = indice,
            alSeleccionar = { i ->
                fechas.getOrNull(i)?.let { fecha ->
                    marcado[0] = fecha
                    if (arrastrando) alMarcar(fecha) else alElegir(fecha)
                }
            },
            alArrastrar = { empieza ->
                arrastrando = empieza
                if (!empieza) marcado[0]?.let(alElegir)
            },
            descripcion = stringResource(
                R.string.calendario_grafico_descripcion,
                total.inicial.formatear(),
                total.minimo.formatear(),
                elDia(total.diaMinimo, hoy),
                total.final.formatear(),
            ),
            altura = 180.dp,
            referencias = listOf(0L),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(fechaCorta(fechas.first(), hoy), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(fechaCorta(fechas.last(), hoy), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (deSaldo.size > 1) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Espacio.l), verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                deSaldo.forEach { l -> Leyenda(l.nombre, l.color) }
            }
        }
    }
}

@Composable
private fun Leyenda(texto: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(texto, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- Textos ----

/** `martes, 20 de octubre`. */
private fun fechaLarga(fecha: LocalDate): String =
    FormatoDestacados.diaDeLaSemana(fecha) + ", " + fecha.dayOfMonth + " de " + FormatoDestacados.mes(YearMonth.from(fecha)).lowercase()

