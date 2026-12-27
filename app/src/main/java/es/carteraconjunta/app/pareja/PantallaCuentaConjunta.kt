package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.movimientos.NombreVisible
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.movimientos.ConDetalle
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.BotonTexto
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorCategoria
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Graficas
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.app.ui.graficos.recordarPeriodo
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.pareja.CifrasMes
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenConjunta
import java.time.LocalDate
import java.time.YearMonth

/**
 * La pantalla de la cuenta conjunta, dentro de Inicio, en bruto: el periodo; lo que entra, lo que sale, la diferencia y el
 * saldo de hoy; las barras de cada mes; de dónde viene lo que entra y en qué se va lo que sale, por categoría; y todos
 * los movimientos del periodo, que se tocan para ver su detalle. Son las cifras del banco, sumadas: no dice de quién es
 * el dinero ni compara a las dos personas.
 */
@Composable
internal fun ContenidoConjunta(app: AppConjunta, alVolver: () -> Unit, modifier: Modifier = Modifier) {
    val titulo = stringResource(R.string.pareja_titulo)
    ConDetalle(app, volverA = titulo, modifier = modifier) { alTocar ->
        Conjunta(app, alVolver, alTocar, modifier)
    }
}

@Composable
private fun Conjunta(app: AppConjunta, alVolver: () -> Unit, alTocar: (Movimiento) -> Unit, modifier: Modifier) {
    BackHandler(onBack = alVolver)
    val resumen by app.pareja.resumen.collectAsStateWithLifecycle()
    // El periodo se recuerda en este móvil: al volver a la pantalla sigue el último que se eligió.
    val (periodo, elegirPeriodo) = recordarPeriodo(Graficas.CUENTA_CONJUNTA, Periodo.entries, Periodo.ESTE_MES) { it.name }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.s))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            TituloPantalla(stringResource(R.string.pareja_titulo), descripcion = stringResource(R.string.pareja_subtitulo))
            val listo = resumen
            when {
                // Mientras llega el primer cálculo no se dice que no hay cuenta ni se pintan ceros.
                listo == null -> EsqueletoConjunta()
                !listo.hayConjunta -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_conjunta_titulo),
                        stringResource(R.string.pareja_sin_conjunta_texto),
                    )
                }
                !listo.hayMovimiento -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_movimiento_titulo),
                        stringResource(R.string.pareja_sin_movimiento_texto),
                    )
                    listo.saldo?.let {
                        Separador()
                        FilaDato(stringResource(R.string.pareja_saldo_hoy), it.enPantalla(), destacada = true)
                    }
                }
                else -> {
                    val cifras = listo.de(periodo)
                    SelectorPeriodo(periodo, elegirPeriodo)
                    ResumenPeriodo(cifras, listo)
                    // El eje del gráfico lleva importes: con los importes ocultos no se pinta.
                    if (!LocalImportesOcultos.current) MesAMes(listo, periodo)
                    PorCategoria(
                        titulo = stringResource(R.string.pareja_entradas_titulo),
                        ayuda = stringResource(R.string.pareja_entradas_ayuda),
                        vacio = stringResource(R.string.pareja_nada_entra),
                        porCategoria = cifras.entradasPorCategoria,
                        total = cifras.entra,
                        recordar = "entra-${cifras.periodo}",
                        icono = R.drawable.ic_flecha_subida,
                    )
                    PorCategoria(
                        titulo = stringResource(R.string.pareja_salidas_titulo),
                        ayuda = stringResource(R.string.pareja_salidas_ayuda),
                        vacio = stringResource(R.string.pareja_nada_sale),
                        porCategoria = cifras.salidasPorCategoria,
                        total = cifras.sale,
                        recordar = "sale-${cifras.periodo}",
                        icono = R.drawable.ic_flecha_bajada,
                        nota = ::notaDeSalida,
                    )
                    MovimientosDelPeriodo(cifras, listo.mes, alTocar)
                }
            }
        }
    }
}

/** El esqueleto de la pantalla mientras se calcula: el periodo, la cifra, sus baldosas y la tarjeta del gráfico. */
@Composable
private fun EsqueletoConjunta() {
    Esqueleto {
        Hueso(Modifier.fillMaxWidth().height(48.dp), CircleShape)
        Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Hueso(Modifier.fillMaxWidth(0.5f).height(14.dp))
            Hueso(Modifier.fillMaxWidth(0.7f).height(40.dp))
        }
        Hueso(Modifier.fillMaxWidth().height(140.dp), MaterialTheme.shapes.large)
        Hueso(Modifier.fillMaxWidth().height(240.dp), MaterialTheme.shapes.large)
    }
}

/**
 * Este mes, este año o los últimos 12 meses: tres opciones hermanas en el control segmentado de la app, como el periodo
 * de los gráficos (`SelectorPeriodo` de `ui/graficos`), con sus periodos de la cuenta conjunta.
 */
@Composable
private fun SelectorPeriodo(actual: Periodo, alElegir: (Periodo) -> Unit) {
    val periodos = Periodo.entries
    Segmentado(
        opciones = periodos.map { periodo ->
            stringResource(
                when (periodo) {
                    Periodo.ESTE_MES -> R.string.pareja_periodo_mes
                    Periodo.ESTE_ANO -> R.string.pareja_periodo_ano
                    Periodo.DOCE_MESES -> R.string.pareja_periodo_doce
                },
            )
        },
        elegida = periodos.indexOf(actual),
        alElegir = { alElegir(periodos[it]) },
    )
}

/**
 * La diferencia del periodo (lo que ha cambiado el saldo), grande y al aire, con su signo y en tinta: un cambio de saldo
 * no es una ganancia ni una pérdida. Debajo, en una tarjeta, lo que ha entrado y lo que ha salido en dos baldosas, de
 * dónde viene lo que entra y el saldo de hoy de las cuentas conjuntas.
 */
@Composable
private fun ResumenPeriodo(cifras: CifrasPeriodo, resumen: ResumenConjunta) {
    val queda = cifras.queda
    val etiqueta = when (cifras.periodo) {
        Periodo.ESTE_MES -> stringResource(R.string.pareja_queda_mes, Formato.mesLargo(resumen.mes))
        Periodo.ESTE_ANO -> stringResource(R.string.pareja_queda_ano, resumen.mes.year)
        Periodo.DOCE_MESES -> stringResource(R.string.pareja_queda_doce)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = Espacio.s).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedContent(
            targetState = importeEnPantalla(conSigno(queda)),
            transitionSpec = {
                fadeIn(tween(Animacion.MEDIO, easing = Animacion.Llegada)) togetherWith fadeOut(tween(Animacion.CORTO)) using
                    SizeTransform(clip = false)
            },
            label = "queda",
        ) { texto -> TextoImporte(texto, estilo = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface) }
    }
    Tarjeta {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            // En tinta, como en la tarjeta de Inicio: lo que entra lleva traspasos y no es una ganancia, ni lo que sale una
            // pérdida («Ganancias y cambios» en docs/DISENO.md). El verde y el coral quedan para el gráfico, que los distingue.
            val tinta = MaterialTheme.colorScheme.onSurface
            Baldosa(stringResource(R.string.pareja_entra), cifras.entra.enPantalla(), tinta, R.drawable.ic_flecha_subida, Modifier.weight(1f).fillMaxHeight())
            Baldosa(stringResource(R.string.pareja_sale), cifras.sale.enPantalla(), tinta, R.drawable.ic_flecha_bajada, Modifier.weight(1f).fillMaxHeight())
        }
        DesgloseEntra(cifras)
        resumen.saldo?.let { FilaDato(stringResource(R.string.pareja_saldo_hoy), it.enPantalla(), destacada = true) }
    }
}

/**
 * Barras por mes con lo que entra (verde) y lo que sale (coral). En «Este mes» se pintan también los cinco meses
 * anteriores, con el mes en curso elegido. Tocar un mes enseña sus cifras debajo; tocarlo otra vez las quita.
 */
@Composable
private fun MesAMes(resumen: ResumenConjunta, periodo: Periodo) {
    val meses = remember(resumen, periodo) { resumen.grafico(periodo) }
    var seleccion by rememberSaveable(periodo) { mutableStateOf(if (periodo == Periodo.ESTE_MES) meses.lastIndex else null) }
    val descripcion = stringResource(R.string.pareja_grafico_descripcion, meses.map { textoDelMes(it) }.joinToString("; "))
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.pareja_mes_a_mes),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.pareja_mes_a_mes_ayuda),
        )
        LeyendaIngresosGastos(stringResource(R.string.pareja_entra), stringResource(R.string.pareja_sale))
        BarrasMensuales(
            meses = meses.map { it.mes },
            ingresos = meses.map { it.entra.centimos },
            gastos = meses.map { it.sale.centimos },
            seleccion = seleccion,
            alSeleccionar = { seleccion = if (seleccion == it) null else it },
            descripcion = descripcion,
        )
        seleccion?.let(meses::getOrNull)?.let { delMes ->
            Text(
                textoDelMes(delMes),
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colorBaldosa()).padding(Espacio.m),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** `Septiembre de 2026: entra 1.650,00 €, sale 1.360,20 €, diferencia +289,80 €`. */
@Composable
private fun textoDelMes(cifras: CifrasMes): String = stringResource(
    R.string.pareja_grafico_mes,
    Formato.mesLargo(cifras.mes).replaceFirstChar { it.uppercaseChar() },
    cifras.entra.formatear(),
    cifras.sale.formatear(),
    conSigno(cifras.queda),
)

/** Cuántas categorías se enseñan antes de «Ver las N». */
private const val CATEGORIAS_VISIBLES = 5

/**
 * Lo que entra o lo que sale, por categoría, de mayor a menor: cada una con su importe, su parte del total y una barra
 * frente a la de más importe. Las partes suman el total al céntimo.
 */
@Composable
private fun PorCategoria(
    titulo: String,
    ayuda: String,
    vacio: String,
    porCategoria: Map<Categoria, Dinero>,
    total: Dinero,
    recordar: String,
    icono: Int,
    nota: (Categoria) -> Int? = { null },
) {
    val categorias = porCategoria.toList()
    var todas by rememberSaveable(recordar) { mutableStateOf(false) }
    Tarjeta {
        CabeceraSeccion(titulo, icono = icono, subtitulo = ayuda)
        if (categorias.isEmpty()) {
            Text(vacio, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val mayor = categorias.first().second
            val visibles = if (todas) categorias else categorias.take(CATEGORIAS_VISIBLES)
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                visibles.forEach { (categoria, importe) -> FilaCategoria(categoria, importe, mayor, total, nota(categoria)?.let { stringResource(it) }) }
            }
            if (categorias.size > CATEGORIAS_VISIBLES) {
                BotonTexto(onClick = { todas = !todas }, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                    Text(if (todas) stringResource(R.string.pareja_ver_menos) else stringResource(R.string.pareja_ver_todas, categorias.size))
                }
            }
        }
    }
}

/**
 * Lo que se dice bajo una salida que no es gasto (decidido por el dueño el 25 de octubre de 2026): la conjunta cuenta en
 * bruto lo que sale, pero un traspaso a vuestras cuentas o lo que va a la cartera no es gasto. null en las demás.
 */
internal fun notaDeSalida(categoria: Categoria): Int? = when (categoria) {
    Categoria.TRASPASO -> R.string.pareja_salida_traspaso
    Categoria.INVERSION -> R.string.pareja_salida_inversion
    else -> null
}

/**
 * Una categoría: su icono, su nombre con la barra debajo, el importe y lo que supone del total; y, si la hay, una [nota]
 * pequeña debajo, en texto secundario.
 */
@Composable
private fun FilaCategoria(categoria: Categoria, importe: Dinero, mayor: Dinero, total: Dinero, nota: String? = null) {
    // El tanto por ciento va en una columna del ancho de «100,0 %»: así todas las barras acaban en la misma vertical.
    val estiloPorcentaje = MaterialTheme.typography.labelSmall
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    val anchoPorcentaje = remember(estiloPorcentaje, densidad) {
        with(densidad) { medidor.measure(Formato.porcentaje(java.math.BigDecimal("100.0")), estiloPorcentaje).size.width.toDp() }
    }
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(categoria, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(categoria.nombre, Modifier.weight(1f).padding(end = Espacio.s), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(importe.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                BarraProporcion(importe.centimos, mayor.centimos, colorCategoria(categoria), Modifier.weight(1f))
                Text(
                    Formato.porcentaje(porcentaje(importe, total)),
                    Modifier.widthIn(min = anchoPorcentaje),
                    style = estiloPorcentaje,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                )
            }
            if (nota != null) {
                Text(nota, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Cuántos movimientos se enseñan al abrir un periodo, y cuántos más con cada «Ver más». */
private const val MOVIMIENTOS_POR_TANDA = 25

/**
 * Todos los movimientos del periodo, del más reciente al más antiguo, agrupados por día como en la pestaña Movimientos.
 * Se enseñan por tandas para no pintar un año entero de golpe; tocar uno abre su detalle.
 */
@Composable
private fun MovimientosDelPeriodo(cifras: CifrasPeriodo, mes: YearMonth, alTocar: (Movimiento) -> Unit) {
    var cuantos by rememberSaveable(cifras.periodo) { mutableIntStateOf(MOVIMIENTOS_POR_TANDA) }
    val todos = cifras.movimientos
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        // Un título de bloque sobre el lienzo: en el margen, como el de la pantalla, sin icono.
        CabeceraSeccion(
            stringResource(R.string.pareja_movimientos),
            Modifier.padding(top = Espacio.s),
            subtitulo = pluralStringResource(R.plurals.pareja_cuantos_movimientos, todos.size, todos.size),
        )
        if (todos.isEmpty()) {
            Tarjeta {
                EstadoVacio(
                    stringResource(R.string.pareja_periodo_sin_movimientos_titulo),
                    stringResource(R.string.pareja_periodo_sin_movimientos),
                    compacto = true,
                )
            }
            return@Column
        }
        val hoy = mes.atEndOfMonth()
        todos.take(cuantos).groupBy { it.fecha }.forEach { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia, hoy, alTocar) }
        val quedan = todos.size - cuantos
        if (quedan > 0) {
            BotonContorno(onClick = { cuantos += MOVIMIENTOS_POR_TANDA }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(pluralStringResource(R.plurals.pareja_ver_mas, minOf(quedan, MOVIMIENTOS_POR_TANDA), minOf(quedan, MOVIMIENTOS_POR_TANDA)))
            }
        }
    }
}

/** Los movimientos de un día en su tarjeta, con el día encima, como en la pestaña Movimientos. */
@Composable
private fun DiaDeMovimientos(fecha: LocalDate, movimientos: List<Movimiento>, hoy: LocalDate, alTocar: (Movimiento) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Text(
            // Sin año si es de este; con él si no, que «2 de enero» a secas se confunde.
            Formato.dia(fecha) + (if (fecha.year == hoy.year) "" else " de ${fecha.year}"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) Separador(Modifier.padding(start = Espacio.relleno + 40.dp + Espacio.m, end = Espacio.relleno))
                FilaMovimiento(m) { alTocar(m) }
            }
        }
    }
}

/** Un movimiento: su categoría, su concepto y su importe. Un traspaso o una inversión van sin color. */
@Composable
private fun FilaMovimiento(m: Movimiento, alTocar: () -> Unit) {
    // Sin concepto, lo que diga el banco del tipo de operación y de comercio.
    val concepto = NombreVisible.de(m) ?: stringResource(R.string.pareja_sin_concepto)
    val categoria = m.categoria?.nombre ?: stringResource(R.string.pareja_sin_categoria)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.pareja_ver_detalle), onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.relleno, vertical = Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(m.categoria)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(concepto, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(categoria, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            conSigno(m.importe),
            style = MaterialTheme.typography.titleSmall,
            // Un traspaso o una inversión no son un gasto ni un ingreso: el dinero solo cambia de sitio.
            color = if (Totales.cambiaDeSitio(m)) MaterialTheme.colorScheme.onSurfaceVariant else colorDeSigno(m.importe).takeIf { m.importe.centimos != 0L } ?: Color.Unspecified,
            maxLines = 1,
        )
    }
}
