package es.carteraconjunta.app.movimientos

import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.ui.componentes.ParteDeTira
import es.carteraconjunta.app.ui.componentes.Tira
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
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

