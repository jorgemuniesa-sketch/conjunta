package es.carteraconjunta.app.analisis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.destacados.aproximado
import es.carteraconjunta.app.destacados.cadaCuanto
import es.carteraconjunta.app.destacados.nombreDeRecibo
import es.carteraconjunta.app.destacados.recibosOcultos
import es.carteraconjunta.app.destacados.recordarDestacadosDeInicio
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.IconoCirculo
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.TituloPantalla
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.componentes.colorCategoria
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.analisis.Comercio
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.analisis.Recibos
import es.carteraconjunta.core.analisis.RecibosDeVista
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pantallas.Disposicion
import es.carteraconjunta.core.pantallas.SeccionAnalisis
import java.time.LocalDate
import java.time.YearMonth

/**
 * Los recibos y suscripciones de la vista, con su próximo cobro y lo que cuestan al mes y al año: los mismos, y con las
 * mismas cifras, que la pantalla «Recibos y suscripciones», sin los que se ha dicho que no lo son.
 */
@Composable
fun ListaSuscripciones(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier) {
    val datos = recordarDestacadosDeInicio(app).value?.get(vista)
    val ocultos by app.recibosOcultos.claves.collectAsStateWithLifecycle(null)
    val grupos = remember(datos, ocultos) { if (datos == null) null else ocultos?.let { Recibos.agrupar(datos.prevision.recibos, it) } }
    if (grupos == null || datos == null) CargandoAnalisis(modifier) else ListaSuscripciones(grupos, datos.prevision.hoy, modifier)
}

@Composable
private fun ListaSuscripciones(grupos: RecibosDeVista, hoy: LocalDate, modifier: Modifier) {
    TarjetaAnalisis(stringResource(R.string.recibos_titulo), modifier, icono = R.drawable.ic_cat_suscripciones) {
        if (grupos.activos.isEmpty()) {
            Secundario(stringResource(R.string.analisis_sin_suscripciones))
        } else {
            Text(
                stringResource(
                    R.string.analisis_suscripciones_total,
                    aproximado(grupos.alMes.formatear(), grupos.aproximado),
                    aproximado(grupos.alAno.formatear(), grupos.aproximado),
                ),
                style = MaterialTheme.typography.titleSmall,
            )
            grupos.activos.sortedByDescending { it.alMes }.forEach { FilaRecibo(it, grupos.alMes, hoy) }
        }
    }
}

@Composable
private fun FilaRecibo(r: Recibo, alMes: Dinero, hoy: LocalDate) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(nombreDeRecibo(r), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Secundario(
                    listOfNotNull(r.categoria?.nombre, stringResource(R.string.analisis_proximo_cobro, Formato.fecha(r.siguiente, hoy))).joinToString(" · "),
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                TextoImporte(aproximado(r.importe.formatear(), r.variable), estilo = MaterialTheme.typography.titleSmall, proporcion = 1f)
                Secundario(cadaCuanto(r.cadaMeses))
            }
        }
        Barra(FormatoAnalisis.fraccion(r.alMes, alMes), colorCategoria(r.categoria))
    }
}

/**
 * Todo el análisis del mes en una columna desplazable: resumen, ritmo de gasto, categorías, comercios, evolución
 * del año y suscripciones. Lista para usar como pestaña o como pantalla desde el resumen mensual. [antes] deja a
 * quien la usa poner algo propio debajo del título.
 *
 * Si se dan, tocar una categoría llama a [alVerCategoria] y tocar un comercio a [alVerComercio] (en Movimientos abren
 * sus movimientos de ese mes), y debajo del título sale la entrada al resumen del año de ese mes ([alVerAno]). Con
 * [alVerCifra], los gastos, los ingresos, el ahorro y lo invertido del resumen se tocan para ver de dónde salen.
 *
 * Las tarjetas salen en el orden de [disposicion] y sin las que la persona haya ocultado; las que no son de aquí
 * (presupuestos, gastos por categoría, ingresos y gastos) las pinta [extra] en su sitio, si se da. Sin ninguna tarjeta
 * del análisis a la vista, el análisis no se calcula. Al final, [personalizar] (el acceso para elegirlas).
 */
@Composable
fun PantallaAnalisis(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    modifier: Modifier = Modifier,
    alVerCategoria: ((Categoria) -> Unit)? = null,
    alVerComercio: ((Comercio) -> Unit)? = null,
    alVerCifra: ((CifraDelMes) -> Unit)? = null,
    alVerAno: (() -> Unit)? = null,
    disposicion: Disposicion<SeccionAnalisis> = Disposicion.deFabrica(SeccionAnalisis.entries),
    extra: (@Composable (SeccionAnalisis) -> Unit)? = null,
    personalizar: (@Composable ColumnScope.() -> Unit)? = null,
    antes: (@Composable () -> Unit)? = null,
) {
    val visibles = disposicion.visibles
    val delAnalisis = visibles.filter { it in DEL_ANALISIS }
    val analisis = if (delAnalisis.isEmpty()) null else recordarAnalisis(app, vista, mes).value
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Espacio.margen)
            .padding(top = Espacio.l, bottom = Espacio.xl),
        verticalArrangement = Arrangement.spacedBy(Espacio.entreSecciones),
    ) {
        TituloPantalla(stringResource(R.string.analisis_titulo_pantalla, Formato.mesLargo(mes)))
        antes?.invoke()
        visibles.forEach { seccion ->
            when {
                seccion == SeccionAnalisis.ANO -> if (alVerAno != null) EntradaAlAno(mes.year, alVerAno)
                seccion !in DEL_ANALISIS -> extra?.invoke(seccion)
                // Mientras se calcula, un solo «cargando» en el sitio de la primera tarjeta del análisis.
                analisis == null -> if (seccion == delAnalisis.first()) CargandoAnalisis()
                else -> when (seccion) {
                    SeccionAnalisis.RESUMEN -> ResumenMensual(
                        analisis,
                        alVerCifra = alVerCifra,
                        antesDeCobrar = es.carteraconjunta.app.movimientos.ahorroAntesDeCobrar(app, vista, analisis.resumen.totales),
                    )
                    SeccionAnalisis.RITMO -> GraficoGastoAcumulado(analisis.acumulado)
                    SeccionAnalisis.CATEGORIAS -> RankingCategorias(analisis.resumen.categorias, enCurso = analisis.enCurso, alVer = alVerCategoria)
                    SeccionAnalisis.COMERCIOS -> TopComercios(analisis.comercios, alVer = alVerComercio)
                    SeccionAnalisis.EVOLUCION -> EvolucionAnual(analisis.evolucion)
                    SeccionAnalisis.SUSCRIPCIONES -> ListaSuscripciones(app, vista)
                    else -> Unit
                }
            }
        }
        personalizar?.invoke(this)
    }
}

/** Las tarjetas que salen del análisis del mes: si no se ve ninguna, no se calcula. */
private val DEL_ANALISIS = setOf(
    SeccionAnalisis.RESUMEN,
    SeccionAnalisis.RITMO,
    SeccionAnalisis.CATEGORIAS,
    SeccionAnalisis.COMERCIOS,
    SeccionAnalisis.EVOLUCION,
    SeccionAnalisis.SUSCRIPCIONES,
)

/** La fila que lleva del análisis de un mes al resumen de su año. */
@Composable
private fun EntradaAlAno(ano: Int, alVer: () -> Unit) {
    Tarjeta(alTocar = alVer, relleno = Espacio.l) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            IconoCirculo(R.drawable.ic_calendario, MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.analisis_ano_titulo, ano), style = MaterialTheme.typography.titleSmall)
                Secundario(stringResource(R.string.analisis_ano_entrada))
            }
            Icon(
                painterResource(R.drawable.ic_chevron_derecha),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
