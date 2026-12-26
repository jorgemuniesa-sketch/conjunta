package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import es.carteraconjunta.app.ui.componentes.pulsable
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.componentes.TextoImporte
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoDonut
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.app.ui.graficos.Parte
import es.carteraconjunta.app.ui.graficos.Reparto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import java.time.YearMonth

/*
 * Resumen y gráficos de la pestaña Movimientos: cifras del mes, ingresos y gastos de los últimos 12 meses y gastos del
 * mes por categoría. Solo presentación: las cifras salen de core.categorias.Totales.
 */

/**
 * Ingresos, gastos, ahorro e invertido del mes, en cuatro baldosas, para ir dentro de una tarjeta. El ahorro dice en
 * una línea qué quiere decir (lo que queda de lo que entra, o que sale más de lo que entra) y, si hay inversión, debajo
 * se puede desplegar ([AyudaPlegada]) que no es un gasto ni baja el ahorro, también cuando es más de lo ahorrado.
 *
 * Con [alAbrir], cada baldosa es un botón (con su chevron) que lleva a los movimientos de esa cifra. Con [ocultos] los
 * importes van tapados y se quedan las frases, que no llevan cifras.
 *
 * Con [antesDeCobrar] (lo dice «Este mes» de Inicio cuando lo que falta por entrar deja el mes en positivo), un ahorro
 * negativo no es motivo de rojo: va en tinta y su línea es esa frase en vez de «Sale más de lo que entra». [previsto]
 * va justo debajo de las baldosas (la previsión del ahorro de «Este mes»).
 */
@Composable
internal fun ResumenMes(
    t: TotalesMes,
    ocultos: Boolean = false,
    alAbrir: ((CifraDelMes) -> Unit)? = null,
    antesDeCobrar: String? = null,
    previsto: (@Composable () -> Unit)? = null,
) {
    fun valor(texto: String) = if (ocultos) IMPORTE_OCULTO else texto
    // Con el signo y el color solo si hay algo, como en el resumen de la lista: un mes sin gastos dice «0,00 €» en tinta,
    // no «-0,00 €» en rojo.
    val tinta = MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(
                stringResource(R.string.movimientos_ingresos), valor(conSigno(t.ingresos)), colorImporte(t.ingresos) ?: tinta, R.drawable.ic_flecha_subida,
                Modifier.weight(1f).fillMaxHeight(), accion = accionDe(CifraDelMes.INGRESOS), alTocar = alAbrir?.let { { it(CifraDelMes.INGRESOS) } },
            )
            Baldosa(
                stringResource(R.string.movimientos_gastos), valor(conSigno(-t.gastos)), colorImporte(-t.gastos) ?: tinta, R.drawable.ic_flecha_bajada,
                Modifier.weight(1f).fillMaxHeight(), accion = accionDe(CifraDelMes.GASTOS), alTocar = alAbrir?.let { { it(CifraDelMes.GASTOS) } },
            )
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(
                stringResource(R.string.movimientos_ahorro),
                valor(conSigno(t.ahorro)),
                if (antesDeCobrar != null || t.ahorro.centimos == 0L) tinta else colorAhorro(t.ahorro),
                R.drawable.ic_cat_efectivo,
                Modifier.weight(1f).fillMaxHeight(),
                detalle = antesDeCobrar ?: detalleAhorro(t),
                accion = accionDe(CifraDelMes.AHORRO),
                alTocar = alAbrir?.let { { it(CifraDelMes.AHORRO) } },
            )
            Baldosa(
                stringResource(R.string.movimientos_invertido),
                valor(t.invertido.formatear()),
                Conjunta.colores.neutro,
                R.drawable.ic_cat_inversion,
                Modifier.weight(1f).fillMaxHeight(),
                accion = accionDe(CifraDelMes.INVERTIDO),
                alTocar = alAbrir?.let { { it(CifraDelMes.INVERTIDO) } },
            )
        }
        previsto?.invoke()
        if (t.invertido.centimos > 0) {
            // Es la misma explicación cada mes: plegada detrás de su (i), a un toque.
            AyudaPlegada(
                stringResource(if (t.ahorro >= t.invertido) R.string.movimientos_invertido_no_resta else R.string.movimientos_invertido_mas_que_ahorro),
                etiqueta = stringResource(R.string.movimientos_invertido_ayuda),
            )
        }
    }
}
/**
 * La línea de debajo del ahorro: qué parte de lo que entra queda o, si es negativo, que sale más de lo que entra. Con
 * muy pocos ingresos (p. ej. a principio de mes) el porcentaje se dispara y no dice nada: no se da.
 */
@Composable
private fun detalleAhorro(t: TotalesMes): String? {
    val tasa = Meses.tasaAhorro(t.ingresos, t.ahorro)?.takeIf { it.abs() <= java.math.BigDecimal(100) }
    return when {
        t.ahorro.esNegativo -> stringResource(R.string.movimientos_ahorro_negativo)
        t.ahorro.centimos > 0 && tasa != null -> stringResource(R.string.movimientos_ahorro_queda, Formato.porcentaje(tasa))
        else -> null
    }
}

/**
 * Ingresos, gastos y ahorro del mes en una sola línea, encima de la lista. Tocarla abre el análisis, donde están el
 * desglose, los presupuestos y los gráficos.
 */
@Composable
internal fun ResumenCompacto(t: TotalesMes, antesDeCobrar: Boolean = false, alAbrir: () -> Unit) {
    val c = Conjunta.colores
    Tarjeta(alTocar = alAbrir, relleno = Espacio.l, separacion = Espacio.xs) {
        // Arriba las tres etiquetas a la misma altura, aunque una cifra se encoja para caber.
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            // Con el signo y el color solo si hay algo: un mes en blanco dice «0,00 €» en tinta, no «-0,00 €» en rojo.
            val tinta = MaterialTheme.colorScheme.onSurface
            Cifra(stringResource(R.string.movimientos_ingresos), conSigno(t.ingresos), colorImporte(t.ingresos) ?: tinta, Modifier.weight(1f))
            LineaVertical()
            Cifra(stringResource(R.string.movimientos_gastos), conSigno(-t.gastos), colorImporte(-t.gastos) ?: tinta, Modifier.weight(1f))
            LineaVertical()
            Cifra(
                stringResource(R.string.movimientos_ahorro),
                conSigno(t.ahorro),
                // Negativo solo porque aún falta la nómina: en tinta, como en «Este mes» de Inicio ([ahorroAntesDeCobrar]).
                if (t.ahorro.centimos == 0L || antesDeCobrar) tinta else colorAhorro(t.ahorro),
                Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically).padding(start = Espacio.xs).size(16.dp),
            )
        }
    }
}

/** Una línea finísima en vertical entre dos cifras de una fila. */
@Composable
private fun LineaVertical() {
    Box(Modifier.padding(vertical = 2.dp).width(1.dp).fillMaxHeight().background(Conjunta.colores.trazo))
}

/**
 * Una cifra del resumen: la etiqueta pequeña encima y el importe en cifras de ancho fijo, que se encoge si no cabe en
 * vez de cortarse.
 */
@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = Espacio.s).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        TextoImporte(valor, estilo = MaterialTheme.typography.titleMedium, color = color, proporcion = 1f)
    }
}

/**
 * Una cifra del mes en su baldosa: arriba el icono en su color y la etiqueta, debajo la cifra grande (con los céntimos
 * pequeños) en el color de lo que es. Con [alTocar] es un botón: ripple, un leve hundimiento, un chevron pequeño junto
 * a la etiqueta y [accion] como lo que dice un lector de pantalla al tocarla.
 */
@Composable
private fun Baldosa(
    etiqueta: String,
    valor: String,
    color: Color,
    @DrawableRes icono: Int,
    modifier: Modifier,
    detalle: String? = null,
    accion: String? = null,
    alTocar: (() -> Unit)? = null,
) {
    val interaccion = remember { MutableInteractionSource() }
    val fondo = modifier
        .then(if (alTocar != null) Modifier.pulsable(interaccion, 0.97f) else Modifier)
        .clip(MaterialTheme.shapes.medium)
        .background(colorBaldosa())
    val tocable = if (alTocar == null) {
        fondo
    } else {
        fondo.clickable(interaccion, ripple(), onClickLabel = accion, role = Role.Button, onClick = alTocar)
    }
    Column(
        tocable
            .heightIn(min = 48.dp)
            .padding(horizontal = Espacio.m, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(
                etiqueta,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (alTocar != null) {
                Icon(
                    painterResource(R.drawable.ic_chevron_derecha),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        TextoImporte(valor, estilo = MaterialTheme.typography.headlineSmall, color = color)
        if (detalle != null) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Barras de ingresos y gastos de los últimos 12 meses; tocar un mes lo abre abajo. Con la media mensual de
 * [paraLaMedia], los meses ya acabados.
 */
@Composable
internal fun IngresosYGastos(porMes: List<TotalesMes>, paraLaMedia: List<TotalesMes>, mes: YearMonth, alElegir: (YearMonth) -> Unit) {
    val meses = porMes.map { it.mes }
    val descripcion = stringResource(
        R.string.diseno_barras_resumen,
        porMes.joinToString("; ") {
            "${Formato.mesLargo(it.mes)}: " + "+${it.ingresos.formatear()}, -${it.gastos.formatear()}"
        },
    )
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.diseno_ingresos_gastos),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.diseno_ingresos_gastos_ayuda),
        )
        LeyendaIngresosGastos(stringResource(R.string.movimientos_ingresos), stringResource(R.string.movimientos_gastos))
        BarrasMensuales(
            meses = meses,
            ingresos = porMes.map { it.ingresos.centimos },
            gastos = porMes.map { it.gastos.centimos },
            seleccion = meses.indexOf(mes).takeIf { it >= 0 },
            alSeleccionar = { alElegir(meses[it]) },
            descripcion = descripcion,
        )
        if (paraLaMedia.any { it.ingresos != Dinero.CERO || it.gastos != Dinero.CERO }) {
            Text(
                pluralStringResource(
                    R.plurals.diseno_medias,
                    paraLaMedia.size,
                    // Sin las devoluciones que entran como ingreso: son extraordinarias y no dicen lo que entra al mes.
                    Meses.media(paraLaMedia.map { it.ingresosSinDevoluciones }).formatear(),
                    Meses.media(paraLaMedia.map { it.gastos }).formatear(),
                    paraLaMedia.size,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Donut de los gastos del mes por categoría, con el icono y el color de cada una en la leyenda. Tocar una categoría, en
 * el donut o en la leyenda, abre sus movimientos de ese mes ([alAbrir]); la porción «Otros», que junta varias, solo se
 * resalta.
 */
@Composable
internal fun GastosPorCategoria(t: TotalesMes, alAbrir: (Categoria) -> Unit) {
    RepartoPorCategoria(
        titulo = stringResource(R.string.movimientos_gastos_por_categoria),
        tituloCentro = stringResource(R.string.movimientos_gastos),
        total = t.gastos,
        porCategoria = t.gastosPorCategoria,
        alAbrir = alAbrir,
        bizumSinGasto = t.bizumSinGasto,
    )
}

/**
 * Donut de [porCategoria] (lo que suma cada categoría, que entre todas es [total] más [bizumSinGasto]) con su leyenda,
 * que se toca para abrir los movimientos de una categoría ([alAbrir]). Con más de [maximo] categorías, las menores se
 * juntan en «Resto», con su propio icono y un color neutro para que no se confunda con «Otros gastos», y que solo se
 * resalta. Si lo recibido por Bizum resta del total sin salir de ninguna categoría ([TotalesMes.bizumSinGasto]), la
 * leyenda acaba con una fila «Bizum recibido» en negativo, sin porción, para que cuadre con el total del centro. Sin nada
 * que repartir no pinta nada.
 */
@Composable
internal fun RepartoPorCategoria(
    titulo: String,
    tituloCentro: String,
    total: Dinero,
    porCategoria: Map<Categoria, Dinero>,
    alAbrir: (Categoria) -> Unit,
    maximo: Int = 7,
    bizumSinGasto: Dinero = Dinero.CERO,
) {
    val otros = stringResource(R.string.movimientos_resto)
    val porciones = remember(porCategoria, maximo) {
        Reparto.porciones(porCategoria.map { (cat, importe) -> Parte(cat.id, cat.nombre, importe) }, otros, maximo = maximo)
    }
    if (porciones.isEmpty()) return
    var seleccion by remember(porCategoria) { mutableStateOf<Int?>(null) }
    val oscuro = esOscuro()
    val categorias = porciones.map { p -> Categoria.deId(p.clave) }
    val colorResto = MaterialTheme.colorScheme.outline
    Tarjeta {
        CabeceraSeccion(
            titulo,
            icono = R.drawable.ic_cartera,
            subtitulo = stringResource(R.string.movimientos_gastos_por_categoria_ayuda),
        )
        val bizum = stringResource(R.string.movimientos_bizum_recibido)
        val verMovimientos = stringResource(R.string.movimientos_ver_categoria)
        val conBizum = bizumSinGasto.centimos > 0
        // Sin separación de tarjeta entre el donut y la fila de Bizum: va pegada a la leyenda, como una fila más.
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GraficoDonut(
                porciones = porciones,
                colores = categorias.map { c -> c?.let { VisualCategoria.color(it, oscuro) } ?: colorResto },
                tituloCentro = tituloCentro,
                valorCentro = Formato.compacto(total),
                descripcion = stringResource(
                    R.string.diseno_categorias_resumen,
                    porciones.joinToString("; ") { "${it.etiqueta}, ${it.importe.formatear()} (${Formato.porcentaje(it.porcentaje)})" } +
                        (if (conBizum) "; $bizum, ${(-bizumSinGasto).formatear()}" else ""),
                ),
                seleccion = seleccion,
                alSeleccionar = { elegida ->
                    val categoria = elegida?.let { categorias.getOrNull(it) }
                    if (categoria != null) alAbrir(categoria) else seleccion = elegida
                },
                iconos = categorias.map { c -> c?.let(VisualCategoria::icono) ?: R.drawable.ic_cat_resto },
                // Tocar una categoría abre sus movimientos: para el lector, cada fila es un botón con esa acción.
                acciones = categorias.map { c -> c?.let { verMovimientos } },
            )
            if (conBizum) FilaBizumRecibido(bizum, bizumSinGasto, VisualCategoria.color(Categoria.BIZUM, oscuro)) { alAbrir(Categoria.BIZUM) }
        }
    }
}

/**
 * Última fila de la leyenda del reparto por categoría: lo recibido por Bizum que resta del total sin salir de ninguna
 * categoría, en negativo y sin porción en el donut. Con la misma forma que las filas de [GraficoDonut]; tocarla abre los
 * movimientos de Bizum.
 */
@Composable
private fun FilaBizumRecibido(texto: String, importe: Dinero, color: Color, alTocar: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.movimientos_ver_categoria), role = Role.Button, onClick = alTocar)
            .heightIn(min = 48.dp)
            .padding(horizontal = Espacio.s, vertical = Espacio.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(VisualCategoria.icono(Categoria.BIZUM), color, tamano = 32.dp)
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text((-importe).enPantalla(), style = MaterialTheme.typography.labelLarge)
    }
}
