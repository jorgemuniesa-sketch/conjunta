package es.carteraconjunta.app.pareja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.movimientos.CabeceraDia
import es.carteraconjunta.app.movimientos.ConDetalle
import es.carteraconjunta.app.movimientos.NombreVisible
import es.carteraconjunta.app.movimientos.RepartoPorCategoria
import es.carteraconjunta.app.movimientos.TituloBloque
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.Movimiento as Animacion
import es.carteraconjunta.app.ui.componentes.BloqueDePortada
import es.carteraconjunta.app.ui.componentes.BotonContorno
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Hueso
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Tarjeta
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
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.CifrasMes
import es.carteraconjunta.core.pareja.CifrasPeriodo
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenConjunta
import java.time.LocalDate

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
        CabeceraInterior(stringResource(R.string.inicio), alVolver, stringResource(R.string.pareja_titulo), Modifier.padding(horizontal = Espacio.margen))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.xs, bottom = Espacio.xxl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            val listo = resumen
            when {
                // Mientras llega el primer cálculo no se dice que no hay cuenta ni se pintan ceros.
                listo == null -> EsqueletoConjunta()
                !listo.hayConjunta -> EstadoVacio(stringResource(R.string.pareja_sin_conjunta_titulo), stringResource(R.string.pareja_sin_conjunta_texto))
                !listo.hayMovimiento -> Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
                    EstadoVacio(
                        stringResource(R.string.pareja_sin_movimiento_titulo),
                        stringResource(R.string.pareja_sin_movimiento_texto),
                    )
                    listo.saldo?.let {
                        Cifras(listOf(Cifra(stringResource(R.string.pareja_saldo_hoy), it.enPantalla())))
                    }
                }
                else -> {
                    val cifras = listo.de(periodo)
                    SelectorPeriodo(periodo, elegirPeriodo)
                    ResumenPeriodo(cifras, listo)
                    // El eje del gráfico lleva importes: con los importes ocultos no se pinta.
                    if (!LocalImportesOcultos.current) MesAMes(listo, periodo)
                    RepartoPorCategoria(
                        titulo = stringResource(R.string.pareja_salidas_titulo),
                        porCategoria = cifras.salidasPorCategoria,
                        alAbrir = null,
                        subtitulo = stringResource(R.string.pareja_salidas_ayuda),
                        nota = { categoria -> notaDeSalida(categoria)?.let { stringResource(it) } },
                    )
                    RepartoPorCategoria(
                        titulo = stringResource(R.string.pareja_entradas_titulo),
                        porCategoria = cifras.entradasPorCategoria,
                        alAbrir = null,
                    )
                    MovimientosDelPeriodo(cifras, alTocar)
                }
            }
        }
    }
}

/** El esqueleto de la pantalla mientras se calcula: el periodo, la frase, sus cifras y el gráfico. */
@Composable
private fun EsqueletoConjunta() {
    Esqueleto {
        Hueso(Modifier.fillMaxWidth().height(48.dp))
        Hueso(Modifier.fillMaxWidth().height(64.dp))
        Hueso(Modifier.fillMaxWidth().height(60.dp))
        Hueso(Modifier.fillMaxWidth().height(200.dp))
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
 * El periodo en una frase (lo que ha entrado de más, o lo que ha salido de más), sus tres cifras y de dónde viene lo
 * que entra. En tinta: un cambio de saldo no es una ganancia ni una pérdida.
 */
@Composable
private fun ResumenPeriodo(cifras: CifrasPeriodo, resumen: ResumenConjunta) {
    val cuando = when (cifras.periodo) {
        Periodo.ESTE_MES -> stringResource(R.string.pareja_frase_mes)
        Periodo.ESTE_ANO -> stringResource(R.string.pareja_frase_ano)
        Periodo.DOCE_MESES -> stringResource(R.string.pareja_frase_doce)
    }
    val cuanto = importeEnPantalla(FormatoAnalisis.eurosRedondos(Dinero(Math.abs(cifras.queda.centimos))))
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones)) {
        BloqueDePortada(Vista.CONJUNTA) {
        Frase(
            when {
                !cifras.conMovimiento -> stringResource(R.string.pareja_frase_nada, cuando)
                cifras.queda.centimos > 0 -> stringResource(R.string.pareja_frase_queda, cuando, cuanto)
                cifras.queda.centimos < 0 -> stringResource(R.string.pareja_frase_falta, cuando, cuanto)
                else -> stringResource(R.string.pareja_frase_igual, cuando)
            },
        )
        }
        Cifras(
            listOfNotNull(
                Cifra(stringResource(R.string.pareja_entra), cifras.entra.enPantalla()),
                Cifra(stringResource(R.string.pareja_sale), cifras.sale.enPantalla()),
                resumen.saldo?.let { Cifra(stringResource(R.string.pareja_saldo_hoy), it.enPantalla()) },
            ),
        )
        DesgloseEntra(cifras)
    }
}

/**
 * Barras por mes con lo que entra y, delante, lo que sale. En «Este mes» se pintan también los cinco meses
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
                style = MaterialTheme.typography.bodyMedium,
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

/**
 * Lo que se dice bajo una salida que no es gasto (decidido por el dueño el 25 de octubre de 2026): la conjunta cuenta en
 * bruto lo que sale, pero un traspaso a vuestras cuentas o lo que va a la cartera no es gasto. null en las demás.
 */
internal fun notaDeSalida(categoria: Categoria): Int? = when (categoria) {
    Categoria.TRASPASO -> R.string.pareja_salida_traspaso
    Categoria.INVERSION -> R.string.pareja_salida_inversion
    else -> null
}

/** Cuántos movimientos se enseñan al abrir un periodo, y cuántos más con cada «Ver más». */
private const val MOVIMIENTOS_POR_TANDA = 25

/**
 * Todos los movimientos del periodo, del más reciente al más antiguo, agrupados por día como en la pestaña Movimientos.
 * Se enseñan por tandas para no pintar un año entero de golpe; tocar uno abre su detalle.
 */
@Composable
private fun MovimientosDelPeriodo(cifras: CifrasPeriodo, alTocar: (Movimiento) -> Unit) {
    var cuantos by rememberSaveable(cifras.periodo) { mutableIntStateOf(MOVIMIENTOS_POR_TANDA) }
    val todos = cifras.movimientos
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.m)) {
        TituloBloque(pluralStringResource(R.plurals.pareja_cuantos_movimientos, todos.size, todos.size))
        if (todos.isEmpty()) {
            EstadoVacio(
                stringResource(R.string.pareja_periodo_sin_movimientos_titulo),
                stringResource(R.string.pareja_periodo_sin_movimientos),
                compacto = true,
            )
            return@Column
        }
        todos.take(cuantos).groupBy { it.fecha }.forEach { (fecha, delDia) -> DiaDeMovimientos(fecha, delDia, alTocar) }
        val quedan = todos.size - cuantos
        if (quedan > 0) {
            BotonContorno(onClick = { cuantos += MOVIMIENTOS_POR_TANDA }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(pluralStringResource(R.plurals.pareja_ver_mas, minOf(quedan, MOVIMIENTOS_POR_TANDA), minOf(quedan, MOVIMIENTOS_POR_TANDA)))
            }
        }
    }
}

/** Los movimientos de un día, como en la pestaña Movimientos. */
@Composable
private fun DiaDeMovimientos(fecha: LocalDate, movimientos: List<Movimiento>, alTocar: (Movimiento) -> Unit) {
    Column {
        CabeceraDia(fecha)
        Tarjeta(relleno = 0.dp, separacion = 0.dp) { movimientos.forEach { m -> FilaMovimiento(m) { alTocar(m) } } }
    }
}

/** Un movimiento: su categoría, su concepto y su importe, en gris si solo cambia de sitio (un traspaso, una inversión). */
@Composable
private fun FilaMovimiento(m: Movimiento, alTocar: () -> Unit) = FilaLibro(
    // Sin concepto, lo que diga el banco del tipo de operación y de comercio.
    titulo = NombreVisible.de(m) ?: stringResource(R.string.pareja_sin_concepto),
    importe = importeEnPantalla(conSigno(m.importe)),
    detalle = m.categoria?.nombre ?: stringResource(R.string.pareja_sin_categoria),
    apagado = Totales.cambiaDeSitio(m),
    icono = { IconoCategoria(m.categoria) },
    accion = stringResource(R.string.pareja_ver_detalle),
    alTocar = alTocar,
)
