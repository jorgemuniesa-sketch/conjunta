package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.ParteDeTira
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.TextoImporte
import es.carteraconjunta.app.ui.componentes.Tira
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.graficos.BarrasMensuales
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.LeyendaIngresosGastos
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.suma
import java.time.YearMonth

/*
 * Resumen y gráficos de la pestaña Movimientos: cifras del mes, ingresos y gastos de los últimos 12 meses y gastos del
 * mes por categoría. Solo presentación: las cifras salen de core.categorias.Totales.
 */

/**
 * El mes de la lista: lo gastado y lo que ha entrado y, debajo, en qué se ha ido, cada categoría de su color. Tocarlo abre el
 * análisis, donde está el desglose, los topes y los gráficos. Sin ningún movimiento, [vacio] es lo que se dice y [accion]
 * lo que se puede hacer.
 */
@Composable
internal fun ResumenCompacto(t: TotalesMes, vacio: String? = null, accion: Pair<String, () -> Unit>? = null, alAbrir: () -> Unit) {
    Tarjeta(separacion = Espacio.l) {
        if (vacio != null) {
            Column(verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Frase(vacio, estilo = MaterialTheme.typography.headlineMedium)
                if (accion != null) BotonDeFrase(accion.first, accion.second)
            }
            return@Tarjeta
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            CifraDelResumen(stringResource(R.string.lista_gastos), FormatoAnalisis.eurosRedondos(t.gastos), Modifier.weight(1f))
            CifraDelResumen(stringResource(R.string.mes_entra), FormatoAnalisis.eurosRedondos(t.ingresos), Modifier.weight(1f), if (t.ingresos.centimos > 0) Conjunta.colores.positivo else Color.Unspecified)
        }
        Tira(partesDeTira(t, stringResource(R.string.movimientos_resto)), alTocar = alAbrir, accion = stringResource(R.string.movimientos_analisis))
    }
}

@Composable
private fun CifraDelResumen(etiqueta: String, valor: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(etiqueta, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextoImporte(valor, estilo = MaterialTheme.typography.displaySmall, color = color)
    }
}

/** Las categorías que más pesan en el mes, como mucho [CATEGORIAS_EN_LA_TIRA], y lo demás junto. */
@Composable
@ReadOnlyComposable
private fun partesDeTira(t: TotalesMes, resto: String): List<ParteDeTira> {
    val ordenadas = t.gastosPorCategoria.filterValues { it.centimos > 0 }.entries.sortedByDescending { it.value }
    val total = ordenadas.map { it.value }.suma()
    if (total.centimos <= 0) return emptyList()
    fun parte(nombre: String, importe: Dinero, color: Color) = ParteDeTira(nombre, FormatoAnalisis.eurosRedondos(importe), FormatoAnalisis.fraccion(importe, total), color)
    // Una sola que se quedaría sola en «lo demás» sale con su nombre.
    val cabeza = if (ordenadas.size <= CATEGORIAS_EN_LA_TIRA + 1) ordenadas else ordenadas.take(CATEGORIAS_EN_LA_TIRA)
    val cola = ordenadas.drop(cabeza.size).map { it.value }.suma()
    return cabeza.map { parte(it.key.nombre, it.value, VisualCategoria.bloque(it.key)) } + listOfNotNull(parte(resto, cola, Conjunta.colores.hueco).takeIf { cola.centimos > 0 })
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
        // Con un mes solo no hay media que decir: son sus propias cifras.
        if (paraLaMedia.size > 1 && paraLaMedia.any { it.ingresos != Dinero.CERO || it.gastos != Dinero.CERO }) {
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

