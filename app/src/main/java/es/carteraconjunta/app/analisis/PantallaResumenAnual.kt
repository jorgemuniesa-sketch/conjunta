package es.carteraconjunta.app.analisis

import es.carteraconjunta.app.movimientos.RepartoPorCategoria
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.Seccion
import es.carteraconjunta.app.ui.componentes.Segmentado
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.ResumenAnual
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import java.time.YearMonth

/** El resumen de [ano] en [vista], vivo y calculado fuera del hilo de la pantalla. null mientras carga. */
@Composable
fun recordarResumenAnual(app: AppConjunta, vista: Vista, ano: Int): State<ResumenAnual?> {
    val flujo = remember(app, vista, ano) { app.analisis.resumenAnual(vista, ano) }
    return flujo.collectAsStateWithLifecycle(null)
}

/**
 * El resumen de un año natural en una vista: el ahorro y su tasa por delante, los ingresos, los gastos y lo invertido,
 * las barras de cada mes, la media mensual con el mes de más y de menos gasto, y las categorías del año de mayor a
 * menor. Se llega desde el análisis del mes. Con datos de varios años, arriba se elige el año. Tocar un mes del
 * gráfico enseña sus cifras y lleva a su análisis ([alVerMes]); tocar una categoría, a sus movimientos del año
 * ([alVerCategoria]).
 */
@Composable
fun PantallaResumenAnual(
    app: AppConjunta,
    vista: Vista,
    ano: Int,
    volverA: String,
    modifier: Modifier = Modifier,
    alCambiarVista: (Vista) -> Unit,
    alElegirAno: (Int) -> Unit,
    alVerCategoria: (Categoria) -> Unit,
    alVerMes: (YearMonth) -> Unit,
    alVolver: () -> Unit,
) {
    BackHandler(onBack = alVolver)
    val leido by recordarResumenAnual(app, vista, ano)
    // Lo calculado para otro año u otra vista no se enseña como si fuera de estos.
    val resumen = leido?.takeIf { it.ano == ano && it.vista == vista }
    val conDatos by remember(app) { app.analisis.anos() }.collectAsStateWithLifecycle(listOf(ano))
    // El año que se está viendo está siempre entre los que se pueden elegir, aunque sea anterior a los datos.
    val anos = remember(conDatos, ano) { (conDatos + ano).distinct().sortedDescending() }
    val mesEnCurso = YearMonth.from(AppConjunta.hoyMadridFecha())

    val nombre = nombresVista { app.preferencias.nombre(it) }.getValue(vista)
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = Espacio.margen)) {
            CabeceraInterior(volverA, alVolver, ano.toString())
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.l, bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
        ) {
            // Con datos de varios años, el que se mira.
            if (anos.size > 1) {
                Segmentado(anos.take(ANOS_A_ELEGIR).map { it.toString() }, anos.indexOf(ano).coerceIn(0, minOf(anos.size, ANOS_A_ELEGIR) - 1), { alElegirAno(anos[it]) })
            }
            when {
                resumen == null -> Cargando()
                !resumen.hayDatos -> EstadoVacio(
                    stringResource(R.string.analisis_ano_vacio_titulo, ano),
                    stringResource(R.string.analisis_ano_vacio_texto),
                )
                else -> {
                    ElAno(resumen, vista, nombre, enCurso = ano == mesEnCurso.year)
                    MesAMes(resumen, mesEnCurso, alVerMes)
                    MediaMensual(resumen)
                    RepartoPorCategoria(
                        titulo = stringResource(R.string.analisis_en_que_se_ha_ido),
                        porCategoria = resumen.categorias.associate { it.categoria to it.gasto },
                        alAbrir = alVerCategoria,
                    )
                }
            }
        }
    }
}

/** Los años que caben en el selector. */
private const val ANOS_A_ELEGIR = 5

/**
 * El año en una frase (lo ahorrado y qué parte es de los ingresos) y sus tres cifras. En la conjunta, lo gastado: se
 * llena con traspasos, que no son ingresos, y lo que «queda» o lo que sale de más no serían verdad.
 */
@Composable
private fun ElAno(r: ResumenAnual, vista: Vista, nombre: String, enCurso: Boolean) {
    val cuanto = importeEnPantalla(FormatoAnalisis.eurosRedondos(Dinero(Math.abs(r.ahorro.centimos))))
    val sujeto = if (vista == Vista.TOTAL) {
        stringResource(if (enCurso) R.string.ano_sujeto_total else R.string.ano_sujeto_total_cerrado)
    } else {
        stringResource(if (enCurso) R.string.ano_sujeto_persona else R.string.ano_sujeto_persona_cerrado, nombre)
    }
    val tasa = r.tasaAhorro
    Tarjeta(separacion = Espacio.l) {
        Frase(
            when {
                vista == Vista.CONJUNTA -> stringResource(R.string.ano_frase_conjunta, importeEnPantalla(FormatoAnalisis.eurosRedondos(r.gastos)), r.ano)
                r.ahorro.esNegativo -> stringResource(R.string.ano_frase_negativa, cuanto)
                tasa != null -> stringResource(R.string.ano_frase, sujeto, cuanto, FormatoAnalisis.entero(tasa))
                else -> stringResource(R.string.ano_frase_sin_tasa, sujeto, cuanto)
            },
        )
        Cifras(
            listOfNotNull(
                Cifra(stringResource(R.string.mes_entra), importeEnPantalla(FormatoAnalisis.eurosRedondos(r.ingresos))),
                Cifra(stringResource(R.string.analisis_gastos), importeEnPantalla(FormatoAnalisis.eurosRedondos(r.gastos))),
                Cifra(stringResource(R.string.analisis_ano_invertido), importeEnPantalla(FormatoAnalisis.eurosRedondos(r.invertido))).takeIf { r.invertido.centimos > 0 },
            ),
        )
    }
}

/** Los ingresos y los gastos de cada mes del año. Tocar un mes ya empezado enseña sus cifras y lleva a su análisis. */
@Composable
private fun MesAMes(r: ResumenAnual, mesEnCurso: YearMonth, alVerMes: (YearMonth) -> Unit) {
    var elegido by rememberSaveable(r.ano) { mutableStateOf<Int?>(null) }
    val meses = r.meses.map { it.mes }
    val descripcion = stringResource(
        R.string.analisis_ano_barras,
        r.ano,
        r.meses.filter { it.mes <= mesEnCurso }.joinToString("; ") {
            "${FormatoAnalisis.soloMes(it.mes)}: +${it.ingresos.formatear()}, -${it.gastos.formatear()}"
        },
    )
    Seccion(stringResource(R.string.analisis_ano_meses), subtitulo = stringResource(R.string.analisis_ano_meses_ayuda)) {
        Column(Modifier.padding(horizontal = Espacio.margen).padding(top = Espacio.m)) {
            LeyendaIngresosGastos(stringResource(R.string.analisis_ingresos), stringResource(R.string.analisis_gastos))
            BarrasMensuales(
                meses = meses,
                ingresos = r.meses.map { it.ingresos.centimos },
                gastos = r.meses.map { it.gastos.centimos },
                seleccion = elegido,
                // Un mes que aún no ha llegado no tiene nada que enseñar.
                alSeleccionar = { i -> if (meses[i] <= mesEnCurso) elegido = if (elegido == i) null else i },
                descripcion = descripcion,
            )
        }
        // Lo del gráfico se cierra con su línea: las filas de debajo no cuelgan de los nombres de los meses.
        Separador(Modifier.padding(top = Espacio.m))
        val mes = elegido?.let { r.meses.getOrNull(it) }
        if (mes != null) {
            MesElegido(mes) { alVerMes(mes.mes) }
        } else {
            val mas = r.mesMasGasto
            val menos = r.mesMenosGasto
            if (mas != null) FilaDeMes(stringResource(R.string.analisis_ano_mes_mas), mas, alVerMes)
            if (mas != null && menos != null) FilaDeMes(stringResource(R.string.analisis_ano_mes_menos), menos, alVerMes)
        }
    }
}

/** El mes tocado: lo que entró, lo que salió y lo que quedó, con la entrada a su análisis. */
@Composable
private fun MesElegido(t: TotalesMes, alVer: () -> Unit) {
    FilaLibro(
        FormatoAnalisis.soloMes(t.mes),
        FormatoAnalisis.conSigno(t.ahorro),
        detalle = stringResource(R.string.ano_mes_detalle, FormatoAnalisis.eurosRedondos(t.ingresos), FormatoAnalisis.eurosRedondos(t.gastos)),
        accion = stringResource(R.string.analisis_ano_ver_mes),
        alTocar = alVer,
    )
}

@Composable
private fun FilaDeMes(titulo: String, t: TotalesMes, alVerMes: (YearMonth) -> Unit) {
    FilaLibro(titulo, t.gastos.formatear(), detalle = FormatoAnalisis.soloMes(t.mes), accion = stringResource(R.string.analisis_ano_ver_mes), alTocar = { alVerMes(t.mes) })
}

/** Lo que entra, sale y queda en un mes cualquiera, con los meses que cuentan. */
@Composable
private fun MediaMensual(r: ResumenAnual) {
    val ingresos = r.mediaIngresos ?: return
    val gastos = r.mediaGastos ?: return
    val ahorro = r.mediaAhorro ?: return
    val n = r.mesesContados.size
    // Si solo cuenta el mes en curso (el año o los datos acaban de empezar), se dice: no es la media de un mes entero.
    val soloElMesEnCurso = n == 1 && r.mesesContados.single() == YearMonth.from(AppConjunta.hoyMadridFecha())
    Seccion(
        stringResource(R.string.analisis_ano_media),
        subtitulo = if (soloElMesEnCurso) stringResource(R.string.analisis_ano_media_en_curso) else pluralStringResource(R.plurals.analisis_ano_media_meses, n, n),
    ) {
        FilaLibro(stringResource(R.string.analisis_ingresos), FormatoAnalisis.conSigno(ingresos))
        FilaLibro(stringResource(R.string.analisis_gastos), FormatoAnalisis.conSigno(-gastos))
        FilaLibro(stringResource(R.string.analisis_ahorro), FormatoAnalisis.conSigno(ahorro), total = true)
    }
}
