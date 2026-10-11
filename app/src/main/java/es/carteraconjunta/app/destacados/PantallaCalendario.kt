package es.carteraconjunta.app.destacados

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.componentes.vistaElegida
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoLineas
import es.carteraconjunta.app.ui.graficos.Linea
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
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.l),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            BotonVolver(volverA, alVolver)
            Text(stringResource(R.string.calendario_titulo), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.calendario_ayuda), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, { app.preferencias.elegirVista(it) })
        val calendario = datos?.calendario
        when {
            // Mientras llega el primer cálculo no se dice que no hay nada: aún no se sabe.
            datos == null -> Cargando()
            calendario == null || !calendario.conSeries -> Tarjeta {
                EstadoVacio(
                    stringResource(R.string.calendario_vacio_titulo),
                    stringResource(R.string.calendario_vacio_texto),
                    icono = R.drawable.ic_calendario,
                )
            }
            else -> CalendarioDeVista(calendario, datos.cuentas, inicio?.get(Vista.TOTAL)?.cuentas ?: datos.cuentas, sujeto(app, vista))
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
        Text(stringResource(R.string.calendario_sin_saldo), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (conVariasCuentas) calendario.enNegativo.forEach { AvisoCuentaEnNegativo(it.tramo, cuentas[it.cuentaId], hoy) }

    Tarjeta(separacion = Espacio.s) {
        CabeceraMes(
            mes,
            anterior = meses.indexOf(mes).takeIf { it > 0 }?.let { i -> { mesTexto = meses[i - 1].toString() } },
            siguiente = meses.indexOf(mes).takeIf { it in 0 until meses.lastIndex }?.let { i -> { mesTexto = meses[i + 1].toString() } },
        )
        Cuadricula(mes, calendario, elegido, alElegir = elegir)
        if (calendario.futuros.any { (it.saldo ?: Dinero.CERO).esNegativo }) LeyendaNegativo()
    }
    DetalleDelDia(calendario.dia(elegido), elegido, calendario, cuentas, conVariasCuentas)
    if (calendario.total != null) {
        GraficoSaldo(calendario, cuentas, graficoTexto?.let(LocalDate::parse)) { fecha ->
            elegidoTexto = fecha.toString()
            graficoTexto = fecha.toString()
            mesTexto = YearMonth.from(fecha).toString()
        }
    }
    Text(
        stringResource(R.string.calendario_nota),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Espacio.xs),
    )
}

// ---- La frase de arriba ----

/**
 * La respuesta a «¿llega hasta la nómina?»: la frase, con lo que queda al llegar la nómina (o a los 60 días) y lo más
 * bajo. En verde si no baja de cero; en el rojo suave de los avisos si se quedaría en negativo.
 */
@Composable
private fun TarjetaResumen(resumen: ResumenCalendario, calendario: Calendario, todas: Map<String, Cuenta>, sujeto: String) {
    val hoy = calendario.hoy
    val frase = fraseDelResumen(resumen, sujeto, hoy)
    val final = calendario.hastaLaNomina?.final ?: calendario.total?.final ?: return
    val etiquetaFinal = stringResource(if (calendario.hastaLaNomina != null) R.string.calendario_al_llegar_nomina else R.string.calendario_dentro_de_60)
    val nominaFuera = calendario.nomina?.takeIf { !calendario.nominaEnLaVista }?.let { n ->
        stringResource(R.string.calendario_nomina_fuera, nombreDeCuenta(todas[n.cuentaId]))
    }
    val contenido: @Composable (Color, Color) -> Unit = { principal, secundario ->
        Text(frase, style = MaterialTheme.typography.titleMedium, color = principal)
        if (nominaFuera != null) Text(nominaFuera, style = MaterialTheme.typography.bodySmall, color = secundario)
        FlowRow(
            Modifier.fillMaxWidth().padding(top = Espacio.s),
            horizontalArrangement = Arrangement.spacedBy(Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            CifraResumen(etiquetaFinal, aproximado(final.formatear(), resumen.aproximado), null, principal, secundario)
            // Si lo más bajo es con lo que se llega, ya está dicho.
            if (resumen.minimo != final) {
                CifraResumen(
                    stringResource(R.string.calendario_lo_mas_bajo),
                    aproximado(resumen.minimo.formatear(), resumen.aproximado),
                    fechaCorta(resumen.diaMinimo, hoy).takeIf { resumen.diaMinimo != hoy } ?: stringResource(R.string.calendario_hoy),
                    principal,
                    secundario,
                )
            }
        }
    }
    if (resumen.enNegativo) {
        val c = Conjunta.colores
        Surface(color = c.negativoSuave, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(Espacio.xl), verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Icon(painterResource(R.drawable.ic_error_circulo), contentDescription = stringResource(R.string.destacados_gravedad_alerta), tint = c.negativo, modifier = Modifier.size(24.dp))
                contenido(MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    } else {
        TarjetaDestacada { contenido(Color.White, Color.White.copy(alpha = 0.8f)) }
    }
}

@Composable
private fun CifraResumen(etiqueta: String, valor: String, detalle: String?, principal: Color, secundario: Color) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = secundario)
        Text(valor, style = MaterialTheme.typography.titleLarge, color = principal, maxLines = 1)
        if (detalle != null) Text(detalle, style = MaterialTheme.typography.labelMedium, color = secundario)
    }
}

/** La frase de [resumen] con [sujeto] delante. */
@Composable
internal fun fraseDelResumen(resumen: ResumenCalendario, sujeto: String, hoy: LocalDate): String = when (resumen) {
    is ResumenCalendario.Llega -> if (resumen.minimoAlLlegar) {
        stringResource(R.string.calendario_llega_justo, sujeto, delDia(resumen.nomina, hoy), resumen.conCuanto.formatear())
    } else {
        stringResource(
            R.string.calendario_llega,
            sujeto,
            delDia(resumen.nomina, hoy),
            resumen.conCuanto.formatear(),
            resumen.minimo.formatear(),
            elDia(resumen.diaMinimo, hoy),
        )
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

/** `hoy`, `el 20` o, de otro mes, `el 3 de noviembre`. */
@Composable
@ReadOnlyComposable
internal fun elDia(fecha: LocalDate, hoy: LocalDate): String = when {
    fecha == hoy -> stringResource(R.string.calendario_hoy)
    YearMonth.from(fecha) == YearMonth.from(hoy) -> stringResource(R.string.calendario_el_dia, fecha.dayOfMonth)
    else -> stringResource(R.string.calendario_el_dia_mes, fecha.dayOfMonth, FormatoDestacados.mes(YearMonth.from(fecha)).lowercase())
}

/** `de hoy`, `del 28` o, de otro mes, `del 28 de noviembre`: para decir de qué nómina se habla. */
@Composable
@ReadOnlyComposable
internal fun delDia(fecha: LocalDate, hoy: LocalDate): String = when {
    !fecha.isAfter(hoy) -> stringResource(R.string.calendario_de_hoy)
    YearMonth.from(fecha) == YearMonth.from(hoy) -> stringResource(R.string.calendario_del_dia, fecha.dayOfMonth)
    else -> stringResource(R.string.calendario_del_dia_mes, fecha.dayOfMonth, FormatoDestacados.mes(YearMonth.from(fecha)).lowercase())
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
    val c = Conjunta.colores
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
    Surface(color = c.negativoSuave, contentColor = c.negativo, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(Espacio.m).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            Icon(painterResource(R.drawable.ic_error_circulo), contentDescription = stringResource(R.string.destacados_gravedad_alerta), modifier = Modifier.size(22.dp))
            Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

// ---- El mes ----

@Composable
private fun CabeceraMes(mes: YearMonth, anterior: (() -> Unit)?, siguiente: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { anterior?.invoke() }, enabled = anterior != null) {
            Icon(painterResource(R.drawable.ic_chevron_izquierda), contentDescription = stringResource(R.string.calendario_mes_anterior))
        }
        Text(
            Formato.mesLargo(mes).replaceFirstChar { it.uppercaseChar() },
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = { siguiente?.invoke() }, enabled = siguiente != null) {
            Icon(painterResource(R.drawable.ic_chevron_derecha), contentDescription = stringResource(R.string.calendario_mes_siguiente))
        }
    }
}

/** Las semanas de [mes], de lunes a domingo, con cada día en su casilla. */
@Composable
private fun Cuadricula(mes: YearMonth, calendario: Calendario, elegido: LocalDate, alElegir: (LocalDate) -> Unit) {
    val letras = stringResource(R.string.calendario_semana).split(',')
    val hueco = mes.atDay(1).dayOfWeek.value - 1
    val casillas: List<LocalDate?> = List(hueco) { null } + (1..mes.lengthOfMonth()).map { mes.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            letras.forEach { l ->
                Text(
                    l,
                    Modifier.weight(1f).padding(vertical = Espacio.xs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        casillas.chunked(7).forEach { semana ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                (0 until 7).forEach { i ->
                    val fecha = semana.getOrNull(i)
                    if (fecha == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        Casilla(fecha, calendario.dia(fecha), calendario.hoy, fecha == elegido, Modifier.weight(1f)) { alElegir(fecha) }
                    }
                }
            }
        }
    }
}

/**
 * Un día: su número (hoy, en un círculo verde), y debajo lo que cambia el saldo de la vista. Con el saldo previsto
 * en negativo, en rojo suave. Fuera de los 60 días, apagado y sin tocar.
 */
@Composable
private fun Casilla(fecha: LocalDate, dia: DiaDelCalendario?, hoy: LocalDate, elegida: Boolean, modifier: Modifier, alTocar: () -> Unit) {
    val c = Conjunta.colores
    val esquema = MaterialTheme.colorScheme
    val esHoy = fecha == hoy
    val pasado = fecha.isBefore(hoy)
    val negativo = dia?.saldo?.esNegativo == true
    val fondo = when {
        negativo -> c.negativoSuave
        else -> Color.Transparent
    }
    val descripcion = descripcionCasilla(fecha, dia, hoy)
    Column(
        modifier
            .heightIn(min = 54.dp)
            .clip(MaterialTheme.shapes.small)
            .background(fondo)
            .then(if (elegida) Modifier.border(BorderStroke(2.dp, esquema.primary), MaterialTheme.shapes.small) else Modifier)
            .then(if (dia != null) Modifier.clickable(role = Role.Button, onClick = alTocar) else Modifier)
            .clearAndSetSemantics {
                contentDescription = descripcion
                selected = elegida
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val colorNumero = when {
            esHoy -> esquema.onPrimary
            dia == null -> esquema.onSurfaceVariant.copy(alpha = 0.4f)
            negativo -> c.negativo
            pasado -> esquema.onSurfaceVariant
            else -> esquema.onSurface
        }
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(if (esHoy) esquema.primary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                fecha.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (esHoy || elegida) FontWeight.Bold else FontWeight.Normal,
                color = colorNumero,
            )
        }
        if (dia != null && !dia.vacio) {
            val neto = dia.neto
            val color = when {
                pasado -> esquema.onSurfaceVariant.copy(alpha = 0.75f)
                neto.centimos > 0 && dia.entra.centimos > 0 -> c.positivo
                neto.centimos < 0 && dia.sale.centimos > 0 -> esquema.onSurface
                else -> esquema.onSurfaceVariant
            }
            if (neto.centimos == 0L) {
                // Un traspaso entre cuentas de la vista: se mueve dinero, pero el saldo de la vista no cambia.
                Box(Modifier.padding(top = 4.dp).size(5.dp).clip(CircleShape).background(esquema.onSurfaceVariant))
            } else {
                Text(
                    (if (dia.aproximado && !pasado) "≈" else "") + CifraDeDia.corta(neto),
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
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
            else -> stringResource(R.string.calendario_casilla_neto, FormatoDestacados.conSigno(dia.neto))
        },
        dia?.saldo?.let { stringResource(R.string.calendario_casilla_saldo, it.formatear()) },
    )
    return stringResource(R.string.calendario_casilla, fechaLarga(fecha), partes.joinToString(", "))
}

@Composable
private fun LeyendaNegativo() {
    Row(Modifier.padding(top = Espacio.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Box(Modifier.size(12.dp).clip(MaterialTheme.shapes.extraSmall).background(Conjunta.colores.negativoSuave))
        Text(stringResource(R.string.calendario_leyenda_negativo), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---- El día elegido ----

/** El día elegido: su saldo previsto, lo que se espera y lo que ya llegó. */
@Composable
private fun DetalleDelDia(dia: DiaDelCalendario?, fecha: LocalDate, calendario: Calendario, cuentas: Map<String, Cuenta>, conVariasCuentas: Boolean) {
    val hoy = calendario.hoy
    Tarjeta(separacion = Espacio.m) {
        Text(
            fechaLarga(fecha).replaceFirstChar { it.uppercaseChar() },
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        if (dia == null) {
            Texto(stringResource(R.string.calendario_dia_fuera))
            return@Tarjeta
        }
        val saldo = dia.saldo
        if (saldo != null) {
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.calendario_dia_saldo),
                    Modifier.weight(1f).padding(end = Espacio.m),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val aproximado = calendario.futuros.takeWhile { !it.fecha.isAfter(fecha) }.any { it.aproximado }
                Text(
                    aproximado(saldo.formatear(), aproximado),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (saldo.esNegativo) Conjunta.colores.negativo else MaterialTheme.colorScheme.onSurface,
                )
            }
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
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(texto, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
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
        ClasePrevisto.INGRESO -> Conjunta.colores.positivo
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
        m.importe.centimos > 0 -> Conjunta.colores.positivo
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
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(categoria, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nombre, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (notas.isNotEmpty()) {
                Text(
                    notas,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (notasEnAmbar) Conjunta.colores.estimado else MaterialTheme.colorScheme.onSurfaceVariant,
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
private fun GraficoSaldo(calendario: Calendario, cuentas: Map<String, Cuenta>, elegido: LocalDate?, alElegir: (LocalDate) -> Unit) {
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
            listOf(Linea(suma, futuros.map { it.saldo?.centimos ?: 0L }, c.serie(0)))
        }
    }
    // El cero siempre dentro de la escala: su línea de la rejilla («0 €») dice cuánto falta para quedarse sin nada. Es
    // una línea sin color y de un solo valor, para que no se dibuje ni el día elegido le ponga un punto como a una cuenta.
    val lineas = remember(deSaldo) {
        if (deSaldo.any { l -> l.valores.any { it <= 0L } }) deSaldo else deSaldo + Linea("", listOf(0L), Color.Transparent, conArea = false)
    }
    val indiceMinimo = fechas.indexOf(total.diaMinimo).coerceAtLeast(0)
    val indice = elegido?.let { fechas.indexOf(it) }?.takeIf { it >= 0 } ?: indiceMinimo
    val dia = futuros.getOrNull(indice)
    val hoy = calendario.hoy
    Tarjeta(separacion = Espacio.m) {
        Text(stringResource(R.string.calendario_grafico_titulo), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (varias) {
            Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                ChipOpcion(suma, elegida = !porCuenta, alElegir = { porCuenta = false })
                ChipOpcion(stringResource(R.string.calendario_grafico_por_cuenta), elegida = porCuenta, alElegir = { porCuenta = true })
            }
        }
        val saldoDelDia = dia?.saldo
        if (dia != null && saldoDelDia != null) {
            val cuando = fechaCorta(dia.fecha, hoy).takeIf { dia.fecha != hoy } ?: stringResource(R.string.calendario_hoy)
            Text(
                if (indice == indiceMinimo) {
                    stringResource(R.string.calendario_grafico_minimo, cuando, saldoDelDia.formatear())
                } else {
                    stringResource(R.string.calendario_grafico_dia, cuando.replaceFirstChar { it.uppercaseChar() }, saldoDelDia.formatear())
                },
                style = MaterialTheme.typography.titleSmall,
                color = if (saldoDelDia.esNegativo) c.negativo else MaterialTheme.colorScheme.onSurface,
            )
        }
        GraficoLineas(
            fechas = fechas,
            lineas = lineas,
            seleccion = indice,
            alSeleccionar = { i -> fechas.getOrNull(i)?.let(alElegir) },
            descripcion = stringResource(
                R.string.calendario_grafico_descripcion,
                total.inicial.formatear(),
                total.minimo.formatear(),
                elDia(total.diaMinimo, hoy),
                total.final.formatear(),
            ),
            altura = 180.dp,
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

