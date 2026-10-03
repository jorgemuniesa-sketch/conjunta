package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.VisualCategoria
import es.carteraconjunta.app.ui.componentes.esOscuro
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
import java.time.YearMonth

/*
 * Resumen y gráficos de la pestaña Movimientos: cifras del mes, ingresos y gastos de los últimos 12 meses y gastos del
 * mes por categoría. Solo presentación: las cifras salen de core.categorias.Totales.
 */

/** Ingresos, gastos, ahorro (con su tasa sobre los ingresos) e invertido del mes, en cuatro baldosas. */
@Composable
internal fun ResumenMes(t: TotalesMes) {
    val c = Conjunta.colores
    Tarjeta(separacion = Espacio.s) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            Baldosa(stringResource(R.string.movimientos_ingresos), "+" + t.ingresos.formatear(), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            Baldosa(stringResource(R.string.movimientos_gastos), "-" + t.gastos.formatear(), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            // Con muy pocos ingresos (p. ej. a principio de mes) el porcentaje se dispara y no dice nada: se oculta.
            val tasa = Meses.tasaAhorro(t.ingresos, t.ahorro)?.takeIf { it.abs() <= java.math.BigDecimal(100) }
            Baldosa(
                stringResource(R.string.movimientos_ahorro),
                conSigno(t.ahorro),
                if (t.ahorro.esNegativo) c.negativo else MaterialTheme.colorScheme.primary,
                R.drawable.ic_cat_efectivo,
                Modifier.weight(1f),
                detalle = tasa?.let { stringResource(R.string.diseno_tasa_ahorro, Formato.porcentaje(it)) },
            )
            Baldosa(
                stringResource(R.string.movimientos_invertido),
                t.invertido.formatear(),
                c.serie(1),
                R.drawable.ic_cat_inversion,
                Modifier.weight(1f),
            )
        }
    }
}

/**
 * Ingresos, gastos y ahorro del mes en una sola línea, encima de la lista. Tocarla abre el análisis, donde están el
 * desglose, los presupuestos y los gráficos.
 */
@Composable
internal fun ResumenCompacto(t: TotalesMes, alAbrir: () -> Unit) {
    val c = Conjunta.colores
    Tarjeta(alTocar = alAbrir, relleno = Espacio.m, separacion = Espacio.xs) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.m)) {
            Cifra(stringResource(R.string.movimientos_ingresos), "+" + t.ingresos.formatear(), c.positivo, Modifier.weight(1f))
            Cifra(stringResource(R.string.movimientos_gastos), "-" + t.gastos.formatear(), c.negativo, Modifier.weight(1f))
            Cifra(
                stringResource(R.string.movimientos_ahorro),
                conSigno(t.ahorro),
                if (t.ahorro.esNegativo) c.negativo else MaterialTheme.colorScheme.primary,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Cifra(etiqueta: String, valor: String, color: Color, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valor, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Baldosa(etiqueta: String, valor: String, color: Color, @DrawableRes icono: Int, modifier: Modifier, detalle: String? = null) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(color.copy(alpha = if (esOscuro()) 0.14f else 0.08f))
            .padding(Espacio.m)
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Espacio.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icono), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(etiqueta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(valor, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        if (detalle != null) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Barras de ingresos y gastos de los últimos 12 meses; tocar un mes lo abre abajo. Con las medias mensuales. */
@Composable
internal fun IngresosYGastos(porMes: List<TotalesMes>, mes: YearMonth, alElegir: (YearMonth) -> Unit) {
    val meses = porMes.map { it.mes }
    val conDatos = porMes.filter { it.ingresos != Dinero.CERO || it.gastos != Dinero.CERO }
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
        if (conDatos.isNotEmpty()) {
            Text(
                pluralStringResource(
                    R.plurals.diseno_medias,
                    conDatos.size,
                    Meses.media(conDatos.map { it.ingresos }).formatear(),
                    Meses.media(conDatos.map { it.gastos }).formatear(),
                    conDatos.size,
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
    val otros = stringResource(R.string.diseno_otros)
    val porciones = remember(t) {
        Reparto.porciones(t.gastosPorCategoria.map { (cat, importe) -> Parte(cat.id, cat.nombre, importe) }, otros, maximo = 7)
    }
    if (porciones.isEmpty()) return
    var seleccion by remember(t) { mutableStateOf<Int?>(null) }
    val oscuro = esOscuro()
    val categorias = porciones.map { p -> Categoria.entries.firstOrNull { it.id == p.clave } }
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.movimientos_gastos_por_categoria),
            icono = R.drawable.ic_cartera,
            subtitulo = stringResource(R.string.movimientos_gastos_por_categoria_ayuda),
        )
        GraficoDonut(
            porciones = porciones,
            colores = categorias.map { VisualCategoria.color(it, oscuro) },
            tituloCentro = stringResource(R.string.movimientos_gastos),
            valorCentro = Formato.compacto(t.gastos),
            descripcion = stringResource(
                R.string.diseno_categorias_resumen,
                porciones.joinToString("; ") { "${it.etiqueta}, ${it.importe.formatear()} (${Formato.porcentaje(it.porcentaje)})" },
            ),
            seleccion = seleccion,
            alSeleccionar = { elegida ->
                val categoria = elegida?.let { categorias.getOrNull(it) }
                if (categoria != null) alAbrir(categoria) else seleccion = elegida
            },
            iconos = categorias.map { VisualCategoria.icono(it) },
        )
    }
}
