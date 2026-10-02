package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.presupuestos.TarjetaPresupuesto
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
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
 * Tarjeta de Inicio con el mes en curso de [vista]: ingresos, gastos, ahorro e invertido y, si esa vista tiene un
 * presupuesto para el gasto total, cómo va y cuánto queda. Las cifras son las mismas de la pestaña Movimientos.
 * [totales] son las de [vista] en [mes] (ver [recordarTotalesDelMes]), o null si aún se están calculando.
 * [alAbrir] lleva a esa pestaña.
 */
@Composable
fun TarjetaEsteMes(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    totales: TotalesMes?,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
) {
    val presupuestos = app.presupuestos
    val calculo = LocalCalculo.current
    val flujoProgreso = remember(presupuestos, vista, mes, calculo) { presupuestos.progreso(vista, mes).flowOn(calculo) }
    val progreso by flujoProgreso.collectAsStateWithLifecycle(null)
    // El presupuesto del gasto total de la vista, si lo hay: los de cada categoría se ven en Movimientos.
    val delTotal = progreso?.firstOrNull { it.categoria == null }

    val accion: (@Composable () -> Unit)? = if (alAbrir == null) {
        null
    } else {
        { TextButton(onClick = alAbrir) { Text(stringResource(R.string.inicio_ver_movimientos)) } }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        CabeceraSeccion(stringResource(R.string.inicio_este_mes), subtitulo = nombreMes(mes), accion = accion)
        // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
        if (totales == null) Cargando() else ResumenMes(totales)
        if (delTotal != null) TarjetaPresupuesto(delTotal)
    }
}
