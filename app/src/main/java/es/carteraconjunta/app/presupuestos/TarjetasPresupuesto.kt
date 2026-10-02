package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import java.time.YearMonth

/** Verde por debajo del 75 %, ámbar del 75 % al 100 % y rojo por encima. */
fun colorPresupuesto(estado: EstadoPresupuesto): Color = when (estado) {
    EstadoPresupuesto.VERDE -> Color(0xFF2E7D32)
    EstadoPresupuesto.AMBAR -> Color(0xFFF9A825)
    EstadoPresupuesto.ROJO -> Color(0xFFC62828)
}

/**
 * Tarjetas con el progreso de los presupuestos de [vista] en [mes]: una por categoría con límite (el gasto total
 * primero), con barra de color, lo que queda, el ritmo diario permitido y un aviso si a este ritmo se pasará.
 */
@Composable
fun TarjetasPresupuesto(app: AppConjunta, vista: Vista, mes: YearMonth, modifier: Modifier = Modifier) {
    val repo = app.presupuestos
    val flujo = remember(repo, vista, mes) { repo.progreso(vista, mes) }
    val progreso by flujo.collectAsStateWithLifecycle(null)
    val lista = progreso ?: return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (lista.isEmpty()) {
            Text(
                stringResource(R.string.presupuestos_vacio),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        lista.forEach { TarjetaPresupuesto(it) }
    }
}

/** Una tarjeta de presupuesto. Pública para que otras pantallas la puedan pintar con un progreso ya calculado. */
@Composable
fun TarjetaPresupuesto(progreso: ProgresoPresupuesto, modifier: Modifier = Modifier) {
    val color = colorPresupuesto(progreso.estado)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nombreCategoria(progreso.categoria),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.presupuestos_porcentaje, progreso.porcentaje),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = color,
                )
            }
            LinearProgressIndicator(
                progress = { (progreso.porcentaje / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = color,
                trackColor = color.copy(alpha = 0.2f),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
            Text(
                stringResource(R.string.presupuestos_gastado_de, progreso.gastado.formatear(), progreso.limite.formatear()),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                textoRestante(progreso),
                style = MaterialTheme.typography.bodySmall,
                color = if (progreso.pasado) color else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (progreso.seVaAPasar) {
                Text(
                    stringResource(R.string.presupuestos_aviso_ritmo, progreso.proyeccion.formatear()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorPresupuesto(EstadoPresupuesto.AMBAR),
                )
            }
        }
    }
}

@Composable
private fun textoRestante(p: ProgresoPresupuesto): String = when {
    p.pasado -> stringResource(R.string.presupuestos_pasado, (-p.restante).formatear())
    p.diasRestantes > 0 && p.ritmoDiario.centimos > 0 ->
        stringResource(R.string.presupuestos_quedan_ritmo, p.restante.formatear(), p.ritmoDiario.formatear())
    else -> stringResource(R.string.presupuestos_quedan, p.restante.formatear())
}

/** Nombre de la categoría o, si es null, del gasto total del mes. */
@Composable
internal fun nombreCategoria(categoria: Categoria?): String =
    categoria?.nombre ?: stringResource(R.string.presupuestos_total)
