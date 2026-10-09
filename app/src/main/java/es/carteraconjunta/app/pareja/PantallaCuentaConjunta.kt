package es.carteraconjunta.app.pareja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaDato
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.colorCategoria
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.SegunElBanco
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
 * La pantalla de la cuenta conjunta, dentro de Inicio, en bruto: el periodo; lo que entra, lo que sale, lo que queda y el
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
    var periodo by rememberSaveable { mutableStateOf(Periodo.ESTE_MES) }

    Column(modifier.fillMaxSize()) {
        BotonVolver(stringResource(R.string.inicio), alVolver, Modifier.padding(horizontal = Espacio.l))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Espacio.l).padding(bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.l),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Text(
                    stringResource(R.string.pareja_titulo),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.pareja_subtitulo),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val listo = resumen
            when {
                // Mientras llega el primer cálculo no se dice que no hay cuenta ni se pintan ceros.
                listo == null -> Cargando()
                !listo.hayConjunta -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_conjunta_titulo),
                        stringResource(R.string.pareja_sin_conjunta_texto),
                        icono = R.drawable.ic_pareja,
                    )
                }
                !listo.hayMovimiento -> Tarjeta {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_movimiento_titulo),
                        stringResource(R.string.pareja_sin_movimiento_texto),
                        icono = R.drawable.ic_pareja,
                    )
                    listo.saldo?.let { FilaDato(stringResource(R.string.pareja_saldo_hoy), it.enPantalla()) }
                }
                else -> {
                    val cifras = listo.de(periodo)
                    SelectorPeriodo(periodo) { periodo = it }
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
                    )
                    MovimientosDelPeriodo(cifras, listo.mes, alTocar)
                }
            }
        }
    }
}

@Composable
private fun SelectorPeriodo(actual: Periodo, alElegir: (Periodo) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Periodo.entries.forEach { periodo ->
            val texto = stringResource(
                when (periodo) {
                    Periodo.ESTE_MES -> R.string.pareja_periodo_mes
                    Periodo.ESTE_ANO -> R.string.pareja_periodo_ano
                    Periodo.DOCE_MESES -> R.string.pareja_periodo_doce
                },
            )
            ChipOpcion(texto, actual == periodo, { alElegir(periodo) })
        }
    }
}

/**
 * Lo que queda del periodo (lo que ha cambiado el saldo), grande y solo; debajo lo que ha entrado y lo que ha salido y,
 * al final, el saldo de hoy de las cuentas conjuntas.
 */
@Composable
private fun ResumenPeriodo(cifras: CifrasPeriodo, resumen: ResumenConjunta) {
    val c = Conjunta.colores
    val queda = cifras.queda
    val etiqueta = when (cifras.periodo) {
        Periodo.ESTE_MES -> stringResource(R.string.pareja_queda_mes, Formato.mesLargo(resumen.mes))
        Periodo.ESTE_ANO -> stringResource(R.string.pareja_queda_ano, resumen.mes.year)
        Periodo.DOCE_MESES -> stringResource(R.string.pareja_queda_doce)
    }
    Tarjeta {
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
            Text(etiqueta, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                importeEnPantalla(conSigno(queda)),
                style = MaterialTheme.typography.headlineMedium,
                color = colorDeSigno(queda),
                maxLines = 1,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(stringResource(R.string.pareja_entra), cifras.entra.enPantalla(), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            Baldosa(stringResource(R.string.pareja_sale), cifras.sale.enPantalla(), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        resumen.saldo?.let { FilaDato(stringResource(R.string.pareja_saldo_hoy), it.enPantalla()) }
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** `Septiembre de 2026: entra 1.650,00 €, sale 1.360,20 €, queda +289,80 €`. */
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
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
                visibles.forEach { (categoria, importe) -> FilaCategoria(categoria, importe, mayor, total) }
            }
            if (categorias.size > CATEGORIAS_VISIBLES) {
                TextButton(onClick = { todas = !todas }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (todas) stringResource(R.string.pareja_ver_menos) else stringResource(R.string.pareja_ver_todas, categorias.size))
                }
            }
        }
    }
}

/** Una categoría: su icono, su nombre con la barra debajo, el importe y lo que supone del total. */
@Composable
private fun FilaCategoria(categoria: Categoria, importe: Dinero, mayor: Dinero, total: Dinero) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCategoria(categoria, tamano = 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(categoria.nombre, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text(importe.enPantalla(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                BarraProporcion(importe.centimos, mayor.centimos, colorCategoria(categoria), Modifier.weight(1f))
                Text(
                    Formato.porcentaje(porcentaje(importe, total)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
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
        CabeceraSeccion(
            stringResource(R.string.pareja_movimientos),
            icono = R.drawable.ic_movimientos,
            subtitulo = pluralStringResource(R.plurals.pareja_cuantos_movimientos, todos.size, todos.size),
        )
        if (todos.isEmpty()) {
            Tarjeta {
                Text(
                    stringResource(R.string.pareja_periodo_sin_movimientos),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        val hoy = mes.atEndOfMonth()
        todos.take(cuantos).groupBy { it.fecha }.forEach { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia, hoy, alTocar) }
        val quedan = todos.size - cuantos
        if (quedan > 0) {
            TextButton(onClick = { cuantos += MOVIMIENTOS_POR_TANDA }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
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
            modifier = Modifier.padding(start = Espacio.xs),
        )
        Tarjeta(relleno = 0.dp, separacion = 0.dp) {
            movimientos.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                FilaMovimiento(m) { alTocar(m) }
            }
        }
    }
}

/** Un movimiento: su categoría, su concepto y su importe. Un traspaso o una inversión van sin color. */
@Composable
private fun FilaMovimiento(m: Movimiento, alTocar: () -> Unit) {
    // Sin concepto, lo que diga el banco del tipo de operación y de comercio.
    val concepto = m.descripcion.ifBlank { m.contraparte.orEmpty() }.ifBlank { SegunElBanco.concepto(m).orEmpty() }
        .ifBlank { stringResource(R.string.pareja_sin_concepto) }
    val categoria = m.categoria?.nombre ?: stringResource(R.string.pareja_sin_categoria)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = alTocar)
            .heightIn(min = 64.dp)
            .padding(horizontal = Espacio.l, vertical = Espacio.m)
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
