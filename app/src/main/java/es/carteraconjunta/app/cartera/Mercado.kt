package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.recordarPeriodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.inversiones.EtfEnMercado
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import java.math.BigDecimal
import java.time.LocalDate

/*
 * «Cómo va la bolsa»: lo que han hecho los ETF de la cartera de la vista, sin contar lo aportado (ver *Cómo va la
 * bolsa* en docs/PLAN.md). Las cuentas son de core ([es.carteraconjunta.core.inversiones.Mercado]) y llegan ya hechas
 * en el estado de cada pestaña; aquí solo se pintan. Las firmas no se cambian: las usan `PantallaCartera` y
 * `PantallaPanel`.
 */

/**
 * La tarjeta de la pestaña Cartera: el periodo que se elige, lo que ha hecho el mercado con la cartera en euros y en
 * tanto por ciento, la línea del periodo y una fila por ETF. Sin nada que contar ([CarteraDeVista.mercado] vacío) no
 * pinta nada.
 */
@Composable
internal fun ComoVaLaBolsa(cartera: CarteraDeVista, nombreVista: String, modifier: Modifier = Modifier, hoy: LocalDate = AppConjunta.hoyMadridFecha()) {
    val mercado = cartera.mercado
    val deFabrica = TextosMercado.periodoDeFabrica(mercado) ?: return
    // El periodo elegido se recuerda en este móvil. Si la vista a la que se cambia no lo puede contar, vale el de fábrica.
    val (periodo, elegir) = recordarPeriodo(Graficas.MERCADO, PeriodoMercado.entries.filter { it in mercado }, deFabrica) { it.name }
    val datos = mercado.getValue(periodo)
    val (desde, hasta) = TextosMercado.extremos(datos.desde, datos.hasta)

    Tarjeta(modifier, relleno = 0.dp, separacion = 0.dp) {
        CabeceraSeccion(
            stringResource(R.string.mercado_titulo),
            Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.relleno),
            icono = R.drawable.ic_cat_intereses,
            subtitulo = subtituloMercado(nombreVista),
        )
        // Los periodos llegan hasta el borde de la tarjeta: así se ve que la fila sigue y se desplaza.
        val fila = rememberScrollState()
        var elegido by remember { mutableStateOf<IntRange?>(null) }
        Row(
            Modifier.fillMaxWidth().padding(top = Espacio.m).horizontalScroll(fila).padding(horizontal = Espacio.relleno),
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
        ) {
            PeriodoMercado.entries.filter { it in mercado }.forEach { p ->
                val modificador = if (p == periodo) {
                    Modifier.onPlaced { c -> c.positionInParent().x.toInt().let { x -> elegido = x..(x + c.size.width) } }
                } else {
                    Modifier
                }
                ChipOpcion(nombrePeriodo(p, mercado.getValue(p), hoy), p == periodo, { elegir(p) }, modificador)
            }
        }
        // El periodo elegido, a la vista: el recordado («Este año», «Todo») quedaba fuera, a la derecha de la fila.
        PeriodoALaVista(fila, elegido)
        Column(
            Modifier.padding(start = Espacio.relleno, end = Espacio.relleno, top = Espacio.l, bottom = Espacio.relleno),
            verticalArrangement = Arrangement.spacedBy(Espacio.m),
        ) {
            CifrasDelPeriodo(datos)
            if (datos.recortado) Aviso(stringResource(R.string.mercado_recortado, desde))
            LineaDeMercado(datos.serie)
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                val valia = if (periodo == PeriodoMercado.DIA) R.string.mercado_valor_anterior else R.string.mercado_valor_inicial
                Detalle(stringResource(valia, datos.valorInicial.formatear()))
                // Lo aportado de vuestro bolsillo, o lo que ha vuelto con las ventas si pasa de lo comprado, y aparte lo que
                // regaló Trade Republic: con todo eso, el valor de hoy es el inicial más lo aportado más la ganancia.
                val vuestro = datos.aportadoVuestro
                if (vuestro.centimos > 0) Detalle(stringResource(R.string.mercado_aportado, vuestro.formatear()))
                if (vuestro.centimos < 0) Detalle(stringResource(R.string.mercado_sacado, (-vuestro).formatear()))
                if (datos.regalado.centimos > 0) Detalle(stringResource(R.string.mercado_saveback, datos.regalado.formatear()))
            }
            Separador()
            val filas = cartera.filas.associateBy { it.etf.isin }
            val colores = Conjunta.colores
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                datos.etfs.forEach { etf ->
                    val fila = filas[etf.isin]
                    // Un ETF que tuvo participaciones en el periodo y ya no tiene no está entre las filas de la cartera.
                    val sinPosicion = cartera.sinPosicion.firstOrNull { it.isin == etf.isin }
                    FilaDeMercado(
                        etf = etf,
                        nombre = fila?.etf?.nombre ?: sinPosicion?.nombre ?: etf.isin,
                        ticker = fila?.fondo?.ticker ?: sinPosicion?.ticker,
                        color = fila?.let { colores.serie(it.color) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        periodoEntero = datos.recortado,
                    )
                }
            }
            Separador()
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Detalle(stringResource(R.string.mercado_cierres, hasta))
                // Cómo se cuentan los porcentajes: la misma explicación siempre, plegada detrás de su (i).
                AyudaPlegada(stringResource(R.string.mercado_nota))
            }
        }
    }
}

/**
 * La tarjeta de Inicio: de un vistazo, el último día, el mes y el año. [alAbrir] lleva a la pestaña Cartera. Sin nada
 * que contar no pinta nada.
 */
@Composable
internal fun TarjetaMercado(
    mercado: Map<PeriodoMercado, MercadoDePeriodo>,
    nombreVista: String,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
    hoy: LocalDate = AppConjunta.hoyMadridFecha(),
) {
    val celdas = PERIODOS_DE_INICIO.mapNotNull { mercado[it] }
    if (celdas.isEmpty()) return
    val flecha: (@Composable () -> Unit)? = if (alAbrir == null) {
        null
    } else {
        {
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    Tarjeta(modifier, alTocar = alAbrir) {
        // La misma cabecera que en Cartera: su icono y de quién son los ETF.
        CabeceraSeccion(
            stringResource(R.string.mercado_titulo),
            icono = R.drawable.ic_cat_intereses,
            subtitulo = subtituloMercado(nombreVista),
            accion = flecha,
        )
        // Con una o dos celdas, cada una se queda con su parte del ancho; todas miden lo mismo de alto.
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            celdas.forEach { CeldaDeMercado(it, hoy, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** De quién son los ETF de los que se habla, lo mismo en Inicio y en Cartera: en el total son los dos. */
@Composable
private fun subtituloMercado(nombreVista: String): String =
    if (nombreVista == stringResource(R.string.diseno_vista_total)) {
        stringResource(R.string.mercado_subtitulo_vuestros)
    } else {
        stringResource(R.string.mercado_subtitulo_de, nombreVista)
    }

/** Lo que Inicio enseña de un vistazo, por su orden. */
private val PERIODOS_DE_INICIO = listOf(PeriodoMercado.DIA, PeriodoMercado.MES, PeriodoMercado.ANO_EN_CURSO)

/**
 * Desplaza [fila] lo justo para que se vea entero el chip que ocupa [elegido] (en píxeles, dentro del relleno de la fila),
 * con el relleno de la tarjeta de aire. La primera vez sin animación: no responde a ningún gesto.
 */
@Composable
private fun PeriodoALaVista(fila: ScrollState, elegido: IntRange?) {
    val aire = with(LocalDensity.current) { Espacio.relleno.roundToPx() }
    var primera by remember { mutableStateOf(true) }
    LaunchedEffect(elegido, fila.viewportSize) {
        val chip = elegido ?: return@LaunchedEffect
        if (fila.viewportSize == 0) return@LaunchedEffect
        // Las posiciones de los chips van dentro del relleno de la fila, que también se desplaza.
        val izquierda = chip.first + aire
        val derecha = chip.last + aire
        val destino = when {
            derecha + aire > fila.value + fila.viewportSize -> derecha + aire - fila.viewportSize
            izquierda - aire < fila.value -> izquierda - aire
            else -> null
        }?.coerceIn(0, fila.maxValue)
        if (destino != null) {
            if (primera) fila.scrollTo(destino) else fila.animateScrollTo(destino)
        }
        primera = false
    }
}

@Composable
private fun nombrePeriodo(periodo: PeriodoMercado, datos: MercadoDePeriodo, hoy: LocalDate): String = anoPasado(datos, hoy) ?: stringResource(
    when (periodo) {
        PeriodoMercado.DIA -> R.string.mercado_periodo_dia
        PeriodoMercado.SEMANA -> R.string.mercado_periodo_semana
        PeriodoMercado.MES -> R.string.mercado_periodo_mes
        PeriodoMercado.TRES_MESES -> R.string.mercado_periodo_tres_meses
        PeriodoMercado.ANO_EN_CURSO -> R.string.mercado_periodo_ano
        PeriodoMercado.DOCE_MESES -> R.string.mercado_periodo_doce_meses
        PeriodoMercado.TODO -> R.string.mercado_periodo_todo
    },
)

/** «2026» si [datos] es «Este año» y el año ya ha cambiado (ver [TextosMercado.anoPasado]); si no, null. */
private fun anoPasado(datos: MercadoDePeriodo, hoy: LocalDate): String? =
    if (datos.periodo == PeriodoMercado.ANO_EN_CURSO) TextosMercado.anoPasado(datos.hasta, hoy)?.toString() else null

/**
 * De cuándo a cuándo va la cuenta: «Del 2 sept al 2 oct» ([dicho], con los meses enteros, para la voz); en el día, el del
 * cierre y el anterior, con el día de la semana y el mes entero como los encabezados de día: «Viernes, 2 de octubre,
 * frente al cierre del 1 de octubre».
 */
@Composable
private fun cuando(datos: MercadoDePeriodo, dicho: Boolean = false): String {
    val (desde, hasta) = TextosMercado.extremos(datos.desde, datos.hasta, dicho = dicho || datos.periodo == PeriodoMercado.DIA)
    return if (datos.periodo == PeriodoMercado.DIA) {
        stringResource(R.string.mercado_cuando_dia, Formato.dia(datos.hasta), desde)
    } else {
        stringResource(R.string.mercado_cuando, desde, hasta)
    }
}

/** Lo que ha hecho el mercado con la cartera en el periodo: los euros, grandes, y al lado el tanto por ciento. */
@Composable
private fun CifrasDelPeriodo(datos: MercadoDePeriodo) {
    val cuando = cuando(datos)
    val voz = stringResource(R.string.mercado_voz_periodo, cuando(datos, dicho = true), vozPorcentaje(datos.rentabilidad), vozImporte(datos.ganancia))
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = voz },
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(cuando, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Espacio.s),
            verticalArrangement = Arrangement.spacedBy(Espacio.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TextoImporte(
                Panel.conSigno(datos.ganancia),
                estilo = MaterialTheme.typography.headlineMedium,
                color = colorDeSigno(java.lang.Long.signum(datos.ganancia.centimos)),
            )
            ChipPorcentaje(datos.rentabilidad)
        }
    }
}

/**
 * Un tanto por ciento con flecha y signo, como [es.carteraconjunta.app.ui.componentes.ChipVariacion] pero sin el
 * importe, que aquí va al lado y en grande, y con dos decimales.
 */
@Composable
private fun ChipPorcentaje(valor: BigDecimal) {
    val c = Conjunta.colores
    val signo = valor.signum()
    val (fondo, tinta) = when {
        signo > 0 -> c.positivoSuave to c.positivo
        signo < 0 -> c.negativoSuave to c.negativo
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = fondo, contentColor = tinta, shape = CircleShape) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (signo != 0) {
                Icon(
                    painterResource(if (signo > 0) R.drawable.ic_flecha_subida else R.drawable.ic_flecha_bajada),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Box(Modifier.size(4.dp))
            }
            Text(Panel.porcentaje(valor), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/**
 * Una fila por ETF: su marca, lo que ha supuesto en euros para la cartera y, debajo, lo que ha cambiado su precio. Sin
 * [ticker] (uno que aún no está dado de alta), un punto de su color.
 */
@Composable
private fun FilaDeMercado(etf: EtfEnMercado, nombre: String, ticker: String?, color: Color, periodoEntero: Boolean) {
    val variacion = etf.variacion
    val cambio = Panel.porcentaje(variacion)
    val tinta = colorDeSigno(variacion?.signum() ?: 0)
    val textoPrecio = stringResource(if (periodoEntero) R.string.mercado_etf_precio_periodo else R.string.mercado_etf_precio, cambio)
    val voz = if (variacion == null) {
        stringResource(R.string.mercado_voz_etf_sin_precio, nombre, vozImporte(etf.ganancia))
    } else {
        stringResource(R.string.mercado_voz_etf, nombre, vozPorcentaje(variacion), vozImporte(etf.ganancia))
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = voz },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        if (ticker != null) {
            MarcaEtf(ticker, color, tamano = 36.dp)
        } else {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(10.dp).clip(CircleShape).background(color)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    Panel.conSigno(etf.ganancia),
                    style = MaterialTheme.typography.titleSmall,
                    color = colorDeSigno(java.lang.Long.signum(etf.ganancia.centimos)),
                    maxLines = 1,
                )
            }
            // El tanto por ciento va con su color y su signo; lo de antes, en el gris del detalle.
            val corte = textoPrecio.lastIndexOf(cambio).coerceAtLeast(0)
            Text(
                buildAnnotatedString {
                    append(textoPrecio.substring(0, corte))
                    withStyle(SpanStyle(color = tinta, fontWeight = FontWeight.Medium)) { append(textoPrecio.substring(corte)) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Una celda de la tarjeta de Inicio: el tanto por ciento del periodo, grande, y debajo los euros y desde cuándo. */
@Composable
private fun CeldaDeMercado(datos: MercadoDePeriodo, hoy: LocalDate, modifier: Modifier) {
    val signo = datos.rentabilidad.signum()
    val etiqueta = anoPasado(datos, hoy) ?: stringResource(
        when (datos.periodo) {
            PeriodoMercado.DIA -> R.string.mercado_inicio_dia
            PeriodoMercado.MES -> R.string.mercado_inicio_mes
            else -> R.string.mercado_inicio_ano
        },
    )
    // El día se dice con su fecha; los demás, desde cuándo cuentan (que es más tarde si la cartera empieza después).
    val fecha = if (datos.periodo == PeriodoMercado.DIA) {
        TextosMercado.diaCorto(datos.hasta)
    } else {
        stringResource(R.string.mercado_inicio_desde, Formato.fecha(datos.desde, datos.hasta))
    }
    val voz = if (LocalImportesOcultos.current) {
        stringResource(R.string.mercado_voz_celda_oculta, etiqueta, fecha, vozPorcentaje(datos.rentabilidad))
    } else {
        stringResource(R.string.mercado_voz_celda, etiqueta, fecha, vozPorcentaje(datos.rentabilidad), vozImporte(datos.ganancia))
    }
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) { contentDescription = voz },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        TextoImporte(Panel.porcentaje(datos.rentabilidad), estilo = MaterialTheme.typography.headlineSmall, color = colorDeSigno(signo))
        TextoImporte(importeEnPantalla(Panel.conSigno(datos.ganancia)), estilo = MaterialTheme.typography.bodySmall, proporcion = 1f)
        // En dos líneas si hace falta: en una, con tres baldosas a lo ancho, «desde el 23 sept» se cortaba en «desde el 23».
        Text(fecha, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/** Algo que hay que saber para leer bien las cifras: con su icono, para que no pase por un detalle más. */
@Composable
private fun Aviso(texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Icon(
            painterResource(R.drawable.ic_info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
        )
        Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Detalle(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Verde si sube, rojo si baja y, si no se mueve, el color del texto: el cero no es ni lo uno ni lo otro. */
@Composable
private fun colorDeSigno(signo: Int): Color = when {
    signo > 0 -> Conjunta.colores.positivo
    signo < 0 -> Conjunta.colores.negativo
    else -> MaterialTheme.colorScheme.onSurface
}

/** «sube un 1,46 %», «baja un 0,30 %» o «no cambia»: el color y el signo, dichos con palabras. */
@Composable
private fun vozPorcentaje(valor: BigDecimal): String = when (valor.signum()) {
    1 -> stringResource(R.string.mercado_voz_sube, TextosMercado.porcentajeSinSigno(valor))
    -1 -> stringResource(R.string.mercado_voz_baja, TextosMercado.porcentajeSinSigno(valor))
    else -> stringResource(R.string.mercado_voz_igual)
}

/** «gana 412,30 €», «pierde 12,00 €» o «ni gana ni pierde». */
@Composable
private fun vozImporte(importe: Dinero): String = when {
    importe.centimos > 0 -> stringResource(R.string.mercado_voz_gana, TextosMercado.importeSinSigno(importe))
    importe.centimos < 0 -> stringResource(R.string.mercado_voz_pierde, TextosMercado.importeSinSigno(importe))
    else -> stringResource(R.string.mercado_voz_ni_gana)
}
