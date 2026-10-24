package es.carteraconjunta.app.analisis

import androidx.compose.foundation.layout.heightIn
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.colorBaldosa
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BotonVolver
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.ChipOpcion
import es.carteraconjunta.app.ui.componentes.EstadoVacio
import es.carteraconjunta.app.ui.componentes.IconoCategoria
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.SelectorVista
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TarjetaDestacada
import es.carteraconjunta.app.ui.componentes.colorCategoria
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CategoriaAnual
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

    Column(modifier.fillMaxSize().padding(top = Espacio.s)) {
        Column(Modifier.padding(horizontal = Espacio.margen)) {
            BotonVolver(volverA, alVolver)
            SelectorVista(vista, nombresVista { app.preferencias.nombre(it) }, alCambiarVista)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Espacio.margen)
                .padding(top = Espacio.l, bottom = Espacio.xl),
            verticalArrangement = Arrangement.spacedBy(Espacio.entreTarjetas),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
                Text(
                    stringResource(R.string.analisis_ano_titulo, ano),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                if (anos.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                        anos.forEach { ChipOpcion(it.toString(), it == ano, { alElegirAno(it) }) }
                    }
                }
            }
            when {
                resumen == null -> Cargando()
                !resumen.hayDatos -> EstadoVacio(
                    stringResource(R.string.analisis_ano_vacio_titulo, ano),
                    stringResource(R.string.analisis_ano_vacio_texto),
                    icono = R.drawable.ic_calendario,
                )
                else -> {
                    AhorroDelAno(resumen, enCurso = ano == mesEnCurso.year)
                    MesAMes(resumen, mesEnCurso, alVerMes)
                    MediaMensual(resumen)
                    CategoriasDelAno(resumen.categorias, alVerCategoria)
                }
            }
        }
    }
}

/** Lo primero que se ve: lo ahorrado en el año y su tasa, con los ingresos, los gastos y lo invertido debajo. */
@Composable
private fun AhorroDelAno(r: ResumenAnual, enCurso: Boolean) {
    TarjetaDestacada {
        Text(
            stringResource(if (enCurso) R.string.analisis_ano_ahorro_en_curso else R.string.analisis_ano_ahorro, r.ano),
            style = MaterialTheme.typography.labelLarge,
            color = LocalContentColor.current.copy(alpha = 0.85f),
        )
        TextoImporte(FormatoAnalisis.conSigno(r.ahorro), estilo = MaterialTheme.typography.displaySmall)
        r.tasaAhorro?.let { tasa ->
            Surface(color = Color.White.copy(alpha = 0.18f), contentColor = Color.White, shape = CircleShape) {
                Text(
                    stringResource(R.string.analisis_ano_tasa, FormatoAnalisis.porcentaje(tasa)),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            CifraDestacada(stringResource(R.string.analisis_ingresos), r.ingresos.formatear(), Modifier.weight(1f))
            CifraDestacada(stringResource(R.string.analisis_gastos), r.gastos.formatear(), Modifier.weight(1f))
            CifraDestacada(stringResource(R.string.analisis_ano_invertido), r.invertido.formatear(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun CifraDestacada(titulo: String, valor: String, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(titulo, style = MaterialTheme.typography.labelMedium, color = LocalContentColor.current.copy(alpha = 0.85f))
        TextoImporte(valor, estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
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
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.analisis_ano_meses),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.analisis_ano_meses_ayuda),
        )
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
        elegido?.let { r.meses.getOrNull(it) }?.let { MesElegido(it) { alVerMes(it.mes) } }
    }
}

@Composable
private fun MesElegido(t: TotalesMes, alVer: () -> Unit) {
    val c = Conjunta.colores
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(colorBaldosa())
            .padding(start = Espacio.m, end = Espacio.xs, bottom = Espacio.m),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(FormatoAnalisis.soloMes(t.mes), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = alVer, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.analisis_ano_ver_mes)) }
        }
        Row(Modifier.fillMaxWidth().padding(end = Espacio.s), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Cifra(stringResource(R.string.analisis_ingresos), FormatoAnalisis.conSigno(t.ingresos), colorConSigno(t.ingresos), Modifier.weight(1f))
            Cifra(stringResource(R.string.analisis_gastos), FormatoAnalisis.conSigno(-t.gastos), colorConSigno(-t.gastos), Modifier.weight(1f))
            Cifra(stringResource(R.string.analisis_ahorro), FormatoAnalisis.conSigno(t.ahorro), colorAhorro(t.ahorro), Modifier.weight(1f))
        }
    }
}

/** La media al mes de los meses que cuentan y, si hay al menos dos, el de más y el de menos gasto. */
@Composable
private fun MediaMensual(r: ResumenAnual) {
    val ingresos = r.mediaIngresos ?: return
    val gastos = r.mediaGastos ?: return
    val ahorro = r.mediaAhorro ?: return
    val c = Conjunta.colores
    val n = r.mesesContados.size
    // Si solo cuenta el mes en curso (el año o los datos acaban de empezar), se dice: no es la media de un mes entero.
    val soloElMesEnCurso = n == 1 && r.mesesContados.single() == YearMonth.from(AppConjunta.hoyMadridFecha())
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.analisis_ano_media),
            icono = R.drawable.ic_calendario,
            subtitulo = if (soloElMesEnCurso) {
                stringResource(R.string.analisis_ano_media_en_curso)
            } else {
                pluralStringResource(R.plurals.analisis_ano_media_meses, n, n)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Cifra(stringResource(R.string.analisis_ingresos), FormatoAnalisis.conSigno(ingresos), colorConSigno(ingresos), Modifier.weight(1f))
            Cifra(stringResource(R.string.analisis_gastos), FormatoAnalisis.conSigno(-gastos), colorConSigno(-gastos), Modifier.weight(1f))
            Cifra(stringResource(R.string.analisis_ahorro), FormatoAnalisis.conSigno(ahorro), colorAhorro(ahorro), Modifier.weight(1f))
        }
        val mas = r.mesMasGasto
        val menos = r.mesMenosGasto
        if (mas != null) {
            Separador()
            MesDestacado(R.drawable.ic_flecha_subida, c.negativo, stringResource(R.string.analisis_ano_mes_mas), mas)
            if (menos != null) MesDestacado(R.drawable.ic_flecha_bajada, c.positivo, stringResource(R.string.analisis_ano_mes_menos), menos)
        }
    }
}

@Composable
private fun MesDestacado(@DrawableRes icono: Int, color: Color, titulo: String, t: TotalesMes) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Espacio.m),
    ) {
        IconoCirculo(icono, color, tamano = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(FormatoAnalisis.soloMes(t.mes), style = MaterialTheme.typography.titleSmall)
        }
        TextoImporte(t.gastos.formatear(), estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
    }
}

/** Las categorías del año de mayor a menor, cada una con su parte del gasto. Tocar una abre sus movimientos del año. */
@Composable
private fun CategoriasDelAno(categorias: List<CategoriaAnual>, alVer: (Categoria) -> Unit) {
    if (categorias.isEmpty()) return
    val maximo = categorias.maxOf { it.gasto }
    val verMovimientos = stringResource(R.string.analisis_ver_movimientos)
    Tarjeta(separacion = Espacio.s) {
        CabeceraSeccion(
            stringResource(R.string.analisis_ano_categorias),
            icono = R.drawable.ic_cartera,
            subtitulo = stringResource(R.string.analisis_ano_categorias_ayuda),
        )
        categorias.forEach { c ->
            Row(
                Modifier.fillMaxWidth().tocable({ alVer(c.categoria) }, verMovimientos, MaterialTheme.shapes.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Espacio.m),
            ) {
                IconoCategoria(c.categoria, tamano = 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.categoria.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextoImporte(c.gasto.formatear(), Modifier.padding(start = Espacio.s), estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
                    }
                    Barra(FormatoAnalisis.fraccion(c.gasto, maximo), colorCategoria(c.categoria))
                    Secundario(stringResource(R.string.analisis_peso, FormatoAnalisis.porcentaje(c.peso)))
                }
                Flecha()
            }
        }
    }
}

/** Verde lo que entra, rojo lo que sale y, a cero, tinta: un mes sin gastos dice «0,00 €», no «-0,00 €» en rojo. */
@Composable
private fun colorConSigno(importe: Dinero): Color = when {
    importe.centimos > 0 -> Conjunta.colores.positivo
    importe.centimos < 0 -> Conjunta.colores.negativo
    else -> MaterialTheme.colorScheme.onSurface
}

/** El ahorro en el color de la marca si es positivo y en el de pérdida si es negativo. */
@Composable
private fun colorAhorro(ahorro: Dinero): Color = if (ahorro.esNegativo) Conjunta.colores.negativo else MaterialTheme.colorScheme.primary
