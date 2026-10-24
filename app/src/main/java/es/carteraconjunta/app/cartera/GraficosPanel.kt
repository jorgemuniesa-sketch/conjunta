package es.carteraconjunta.app.cartera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.R
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.ChipVariacion
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Segmentado
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.app.ui.componentes.textoVariacion
import es.carteraconjunta.app.ui.graficos.BarrasDivergentes
import es.carteraconjunta.app.ui.graficos.FilaDivergente
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.GraficoDonut
import es.carteraconjunta.app.ui.graficos.Parte
import es.carteraconjunta.app.ui.graficos.Reparto
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice

/*
 * Gráficos del panel de Inicio: reparto de la cartera (por ETF y por índice), ganancia por ETF y detalle de cada ETF.
 * Solo presentación: las cifras salen de [Panel.cifras].
 */

private const val SIN_ASIGNAR = "sin-asignar"

/** Nombre corto de cada índice para la leyenda. */
@Composable
internal fun nombreIndice(i: Indice): String = stringResource(
    when (i) {
        Indice.SP500 -> R.string.diseno_indice_sp500
        Indice.WORLD -> R.string.diseno_indice_world
        Indice.EUROPE -> R.string.diseno_indice_europa
        Indice.EM -> R.string.diseno_indice_emergentes
        Indice.WORLD_EW -> R.string.diseno_indice_world_ew
        Indice.OTRO -> R.string.diseno_indice_otro
    },
)

private enum class ModoReparto { ETF, INDICE }

/** Partes del donut por ETF: el valor de cada ETF y, si hay, las compras sin ETF a coste. */
private fun partesEtf(cifras: CifrasPanel, sinAsignar: String): List<Parte> =
    cifras.etfs.map { Parte(it.isin, it.nombre, it.valor) } +
        listOfNotNull(Parte(SIN_ASIGNAR, sinAsignar, cifras.sinAsignar).takeIf { it.importe.centimos > 0 })

/**
 * Donut del valor de la cartera por ETF o por índice. Las compras sin ETF van aparte, a coste.
 *
 * Cada cifra sale en una sola tarjeta de Inicio: sin [conImportes] (porque «Por ETF» ya dice lo que vale cada uno) la
 * leyenda dice solo la parte de cada porción; sin [conTotal] (porque la portada ya dice lo que vale la cartera) el
 * centro dice cuántos ETF o índices hay.
 */
@Composable
internal fun RepartoCartera(cifras: CifrasPanel, fondos: List<Fondo>, conImportes: Boolean = true, conTotal: Boolean = true) {
    var modo by rememberSaveable { mutableStateOf(ModoReparto.ETF) }
    var seleccion by remember(modo, cifras) { mutableStateOf<Int?>(null) }
    val sinAsignar = stringResource(R.string.diseno_sin_asignar)
    val otros = stringResource(R.string.diseno_otros)
    val indices = fondos.associate { it.isin to it.indice }
    val nombresIndice = Indice.entries.associateWith { nombreIndice(it) }
    val partes = remember(cifras, modo, indices, nombresIndice) {
        when (modo) {
            ModoReparto.ETF -> partesEtf(cifras, sinAsignar)
            ModoReparto.INDICE -> cifras.etfs.map { e ->
                val indice = indices[e.isin] ?: Indice.OTRO
                Parte(indice.id, nombresIndice.getValue(indice), e.valor)
            } + listOfNotNull(Parte(SIN_ASIGNAR, sinAsignar, cifras.sinAsignar).takeIf { it.importe.centimos > 0 })
        }
    }
    val porciones = remember(partes) { Reparto.porciones(partes, otros) }
    if (porciones.isEmpty()) return
    val colores = Conjunta.colores.series
    val descripcion = stringResource(
        R.string.diseno_donut_resumen,
        stringResource(if (modo == ModoReparto.ETF) R.string.diseno_por_etf else R.string.diseno_por_indice),
        porciones.joinToString("; ") { "${it.etiqueta}, ${Formato.porcentaje(it.porcentaje)}" },
    )
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.diseno_reparto), icono = R.drawable.ic_cartera)
        Segmentado(
            opciones = ModoReparto.entries.map { stringResource(if (it == ModoReparto.ETF) R.string.diseno_por_etf else R.string.diseno_por_indice) },
            elegida = modo.ordinal,
            alElegir = { modo = ModoReparto.entries[it] },
        )
        GraficoDonut(
            porciones = porciones,
            colores = colores,
            tituloCentro = stringResource(R.string.panel_cartera),
            valorCentro = when {
                conTotal -> importeEnPantalla(Formato.compacto(cifras.valor))
                modo == ModoReparto.ETF -> pluralStringResource(R.plurals.inicio_reparto_etf, cifras.etfs.size, cifras.etfs.size)
                else -> partes.map { it.clave }.filter { it != SIN_ASIGNAR }.toSet().size.let {
                    pluralStringResource(R.plurals.inicio_reparto_indices, it, it)
                }
            },
            descripcion = descripcion,
            seleccion = seleccion,
            alSeleccionar = { seleccion = it },
            conImportes = conImportes,
        )
    }
}

/** Barras divergentes con la ganancia o pérdida de cada ETF, de la que más gana a la que más pierde. */
@Composable
internal fun GananciaPorEtf(cifras: CifrasPanel) {
    if (cifras.etfs.isEmpty()) return
    // Con los importes ocultos, cada barra dice su porcentaje y su largo sigue comparando los ETF entre sí.
    val ocultos = LocalImportesOcultos.current
    val filas = remember(cifras, ocultos) {
        cifras.etfs.sortedByDescending { it.ganancia.centimos }.map {
            FilaDivergente(it.nombre, it.ganancia.centimos, textoVariacion(it.ganancia, it.rentabilidad, ocultos))
        }
    }
    Tarjeta {
        CabeceraSeccion(
            stringResource(R.string.diseno_ganancia_por_etf),
            icono = R.drawable.ic_grafico,
            subtitulo = stringResource(R.string.diseno_ganancia_por_etf_ayuda),
        )
        BarrasDivergentes(filas)
    }
}

/**
 * Cada ETF con su color del donut, participaciones, invertido, valor y ganancia; marcas de a coste y de
 * precio atrasado (el ETF va con un cierre anterior al del resto, ver [FilaEtf.precioAtrasado]). Sin [conGanancia]
 * (porque «Ganancia o pérdida por ETF» ya la dice) la ganancia de cada uno no se repite aquí.
 */
@Composable
internal fun DetalleEtf(cifras: CifrasPanel, conGanancia: Boolean = true) {
    val colores = Conjunta.colores
    val sinAsignar = stringResource(R.string.diseno_sin_asignar)
    val otros = stringResource(R.string.diseno_otros)
    // El mismo color que la porción del ETF en el donut «Por ETF» (o el de «Otros» si va agrupado).
    val claves = remember(cifras) { Reparto.porciones(partesEtf(cifras, sinAsignar), otros).map { it.clave } }
    val colorDe = { isin: String -> claves.indexOf(isin).takeIf { it >= 0 } ?: claves.indexOf(Reparto.OTROS).coerceAtLeast(0) }
    Tarjeta {
        CabeceraSeccion(stringResource(R.string.panel_por_etf), icono = R.drawable.ic_cat_inversion)
        val porValor = cifras.etfs.sortedByDescending { it.valor.centimos }
        porValor.forEachIndexed { i, fila ->
            if (i > 0) Separador()
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Espacio.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(colores.serie(colorDe(fila.isin))))
                    Text(fila.nombre, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(fila.valor.enPantalla(), style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    // Las participaciones también se tapan: con el precio del ETF, que es público, darían el importe.
                    stringResource(
                        R.string.panel_etf_detalle,
                        importeEnPantalla(participacionesEnLista(fila.participaciones)),
                        fila.invertido.enPantalla(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 18.dp),
                )
                if (conGanancia || fila.sinPrecio || fila.precioAtrasado) FlowRow(
                    Modifier.padding(start = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(Espacio.s),
                    verticalArrangement = Arrangement.spacedBy(Espacio.xs),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (conGanancia) ChipVariacion(fila.ganancia, fila.rentabilidad)
                    if (fila.sinPrecio) {
                        Text(stringResource(R.string.panel_a_coste), style = MaterialTheme.typography.labelMedium, color = colores.estimado)
                    }
                    if (fila.precioAtrasado) {
                        Text(stringResource(R.string.panel_precio_atrasado), style = MaterialTheme.typography.labelMedium, color = colores.estimado)
                    }
                }
            }
        }
        if (cifras.sinAsignar != Dinero.CERO) {
            Separador()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.panel_sin_asignar), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(cifras.sinAsignar.enPantalla(), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
