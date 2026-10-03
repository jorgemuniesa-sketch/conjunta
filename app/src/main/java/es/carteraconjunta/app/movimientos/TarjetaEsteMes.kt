package es.carteraconjunta.app.movimientos

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.presupuestos.TarjetaPresupuesto
import es.carteraconjunta.app.presupuestos.colorPresupuesto
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.IMPORTE_OCULTO
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.esOscuro
import es.carteraconjunta.app.ui.graficos.Formato
import es.carteraconjunta.app.ui.graficos.Meses
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.time.YearMonth

/**
 * Las cifras de [mes] en las cuatro vistas, calculadas fuera del hilo de la pantalla; null mientras llega la primera
 * lectura. Inicio las recuerda una sola vez para todas las vistas: al cambiar de vista ya están ahí.
 */
@Composable
fun recordarTotalesDelMes(app: AppConjunta, mes: YearMonth): State<Map<Vista, TotalesMes>?> {
    val repo = app.movimientos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, mes, calculo) {
        combine(repo.movimientosDelMes(mes), repo.cuentas) { delMes, cuentas -> totalesPorVista(delMes, cuentas, mes) }
            .flowOn(calculo)
    }
    return flujo.collectAsStateWithLifecycle(null)
}

/**
 * El presupuesto del gasto total de [mes] en cada vista (sin entrada en las que no lo tienen), calculado fuera del hilo
 * de la pantalla; null mientras llega la primera lectura. Inicio lo recuerda una sola vez para las cuatro vistas, como
 * las cifras del mes: así la tarjeta sale entera y al cambiar de vista ya está ahí.
 */
@Composable
fun recordarPresupuestosDelMes(app: AppConjunta, mes: YearMonth): State<Map<Vista, ProgresoPresupuesto>?> {
    val repo = app.presupuestos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, mes, calculo) {
        // Los de cada categoría se ven en Movimientos: aquí solo cuenta el del gasto total.
        combine(Vista.entries.map { vista -> repo.progreso(vista, mes).map { lista -> vista to lista.firstOrNull { it.categoria == null } } }) { deCadaVista ->
            deCadaVista.mapNotNull { (vista, delTotal) -> delTotal?.let { vista to it } }.toMap()
        }.flowOn(calculo)
    }
    return flujo.collectAsStateWithLifecycle(null)
}

/**
 * Tarjeta de Inicio con el mes en curso de una vista: ingresos, gastos, ahorro e invertido y, si esa vista tiene un
 * presupuesto para el gasto total, cómo va y cuánto queda. Las cifras son las mismas de la pestaña Movimientos.
 * [totales] son las de la vista en [mes] (ver [recordarTotalesDelMes]), o null si aún se están calculando, y
 * [presupuesto], el de su gasto total (ver [recordarPresupuestosDelMes]). [alAbrir] lleva a esa pestaña.
 *
 * Con los importes ocultos ([LocalImportesOcultos]) las cifras van tapadas y se quedan los porcentajes: la tasa de
 * ahorro y lo gastado del presupuesto.
 */
@Composable
fun TarjetaEsteMes(
    mes: YearMonth,
    totales: TotalesMes?,
    presupuesto: ProgresoPresupuesto?,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
) {
    val ocultos = LocalImportesOcultos.current

    val accion: (@Composable () -> Unit)? = if (alAbrir == null) {
        null
    } else {
        { TextButton(onClick = alAbrir) { Text(stringResource(R.string.inicio_ver_movimientos)) } }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraSeccion(stringResource(R.string.inicio_este_mes), subtitulo = nombreMes(mes), accion = accion)
        // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
        when {
            totales == null -> Cargando(compacto = true)
            ocultos -> ResumenMesOculto(totales)
            else -> ResumenMes(totales)
        }
        if (presupuesto != null) {
            if (ocultos) PresupuestoOculto(presupuesto) else TarjetaPresupuesto(presupuesto)
        }
    }
}

/**
 * Las cuatro baldosas de `ResumenMes` con las cifras tapadas. El color del ahorro sigue diciendo si el mes va en
 * positivo o en negativo, y su tasa sobre los ingresos se queda: es un porcentaje.
 */
@Composable
private fun ResumenMesOculto(t: TotalesMes) {
    val c = Conjunta.colores
    Tarjeta(separacion = Espacio.s) {
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            BaldosaOculta(stringResource(R.string.movimientos_ingresos), c.positivo, R.drawable.ic_flecha_subida, Modifier.weight(1f))
            BaldosaOculta(stringResource(R.string.movimientos_gastos), c.negativo, R.drawable.ic_flecha_bajada, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Espacio.s)) {
            val tasa = Meses.tasaAhorro(t.ingresos, t.ahorro)?.takeIf { it.abs() <= BigDecimal(100) }
            BaldosaOculta(
                stringResource(R.string.movimientos_ahorro),
                if (t.ahorro.esNegativo) c.negativo else MaterialTheme.colorScheme.primary,
                R.drawable.ic_cat_efectivo,
                Modifier.weight(1f),
                detalle = tasa?.let { stringResource(R.string.diseno_tasa_ahorro, Formato.porcentaje(it)) },
            )
            BaldosaOculta(stringResource(R.string.movimientos_invertido), c.serie(1), R.drawable.ic_cat_inversion, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BaldosaOculta(etiqueta: String, color: Color, @DrawableRes icono: Int, modifier: Modifier, detalle: String? = null) {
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
        Text(IMPORTE_OCULTO, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
        if (detalle != null) Text(detalle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** El presupuesto del gasto total sin importes: su nombre, el tanto por ciento gastado y la barra. */
@Composable
private fun PresupuestoOculto(progreso: ProgresoPresupuesto) {
    val color = colorPresupuesto(progreso.estado)
    Tarjeta(separacion = 6.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.presupuestos_total), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.presupuestos_porcentaje, progreso.porcentaje),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = color,
            )
        }
        LinearProgressIndicator(
            progress = { (progreso.porcentaje / 100f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = color,
            trackColor = color.copy(alpha = 0.2f),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}
