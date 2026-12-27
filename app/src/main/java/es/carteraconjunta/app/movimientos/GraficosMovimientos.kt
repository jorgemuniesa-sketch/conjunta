package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.ParteDeTira
import es.carteraconjunta.app.ui.componentes.Tira
import es.carteraconjunta.app.ui.componentes.aSangre
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoDonut
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.app.ui.graficos.Parte
import es.carteraconjunta.app.ui.graficos.Reparto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.suma
import java.time.YearMonth

/*
 * Resumen y gráficos de la pestaña Movimientos: cifras del mes, ingresos y gastos de los últimos 12 meses y gastos del
 * mes por categoría. Solo presentación: las cifras salen de core.categorias.Totales.
 */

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
 * El mes de la lista en una frase (lo gastado y lo que ha entrado) y, debajo, en qué se ha ido, en una tira. Tocarla abre el
 * análisis, donde está el desglose, los topes y los gráficos.
 */
@Composable
internal fun ResumenCompacto(t: TotalesMes, alAbrir: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
        Frase(
            when {
                t.gastos.centimos == 0L && t.ingresos.centimos == 0L -> stringResource(R.string.lista_frase_nada)
                t.gastos.centimos == 0L -> stringResource(R.string.lista_frase_solo_entra, FormatoAnalisis.eurosRedondos(t.ingresos))
                t.ingresos.centimos == 0L -> stringResource(R.string.lista_frase_solo_sale, FormatoAnalisis.eurosRedondos(t.gastos))
                else -> stringResource(R.string.lista_frase, FormatoAnalisis.eurosRedondos(t.gastos), FormatoAnalisis.eurosRedondos(t.ingresos))
            },
            estilo = MaterialTheme.typography.headlineMedium,
        )
        Tira(partesDeTira(t, stringResource(R.string.movimientos_resto)), alTocar = alAbrir, accion = stringResource(R.string.movimientos_analisis))
    }
}

/** Las categorías que más pesan en el mes, como mucho [CATEGORIAS_EN_LA_TIRA], y lo demás junto. */
private fun partesDeTira(t: TotalesMes, resto: String): List<ParteDeTira> {
    val ordenadas = t.gastosPorCategoria.filterValues { it.centimos > 0 }.entries.sortedByDescending { it.value }
    val total = ordenadas.map { it.value }.suma()
    if (total.centimos <= 0) return emptyList()
    fun parte(nombre: String, importe: Dinero) = ParteDeTira(nombre, FormatoAnalisis.eurosRedondos(importe), FormatoAnalisis.fraccion(importe, total))
    // Una sola que se quedaría sola en «lo demás» sale con su nombre.
    val cabeza = if (ordenadas.size <= CATEGORIAS_EN_LA_TIRA + 1) ordenadas else ordenadas.take(CATEGORIAS_EN_LA_TIRA)
    val cola = ordenadas.drop(cabeza.size).map { it.value }.suma()
    return cabeza.map { parte(it.key.nombre, it.value) } + listOfNotNull(parte(resto, cola).takeIf { cola.centimos > 0 })
}

private const val CATEGORIAS_EN_LA_TIRA = 3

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
    val colores = Conjunta.colores
    val categorias = porciones.map { p -> Categoria.deId(p.clave) }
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
                // De más a menos, la tinta de la vista cada vez más clara; lo juntado al final, en hueco.
                colores = categorias.mapIndexed { i, c -> if (c == null) colores.hueco else colores.serie(i) },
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
            if (conBizum) FilaBizumRecibido(bizum, bizumSinGasto) { alAbrir(Categoria.BIZUM) }
        }
    }
}

/**
 * Última fila del reparto por categoría: lo recibido por Bizum que resta del total sin salir de ninguna categoría, en
 * negativo y sin porción en la tira. Tocarla abre los movimientos de Bizum.
 */
@Composable
private fun FilaBizumRecibido(texto: String, importe: Dinero, alTocar: () -> Unit) {
    FilaLibro(
        titulo = texto,
        importe = (-importe).enPantalla(),
        modifier = Modifier.aSangre(),
        apagado = true,
        accion = stringResource(R.string.movimientos_ver_categoria),
        alTocar = alTocar,
    )
}
