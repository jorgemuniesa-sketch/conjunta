package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Vista
import java.time.YearMonth

/**
 * Tarjeta de Inicio con el mes en curso de [vista]: ingresos, gastos, ahorro e invertido y, si esa vista tiene un
 * presupuesto para el gasto total, cómo va y cuánto queda. Las cifras son las mismas de la pestaña Movimientos.
 * [alAbrir] lleva a esa pestaña.
 */
@Composable
fun TarjetaEsteMes(app: AppConjunta, vista: Vista, modifier: Modifier = Modifier, alAbrir: (() -> Unit)? = null) {
    val repo = app.movimientos
    val mes = remember { YearMonth.from(AppConjunta.hoyMadridFecha()) }
    val cuentas by repo.cuentas.collectAsStateWithLifecycle(emptyList())
    val flujoMes = remember(repo, mes) { repo.movimientosDelMes(mes) }
    val delMes by flujoMes.collectAsStateWithLifecycle(emptyList())
    val totales = remember(delMes, cuentas, vista, mes) { Totales.delMes(delMes, cuentas, vista, mes) }
    val presupuestos = app.presupuestos
    val flujoProgreso = remember(presupuestos, vista, mes) { presupuestos.progreso(vista, mes) }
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
        ResumenMes(totales)
        if (delTotal != null) TarjetaPresupuesto(delTotal)
    }
}
