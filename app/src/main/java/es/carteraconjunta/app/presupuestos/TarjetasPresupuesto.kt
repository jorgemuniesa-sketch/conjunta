package es.carteraconjunta.app.presupuestos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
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
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.ui.componentes.Tarjeta
import androidx.compose.foundation.layout.padding
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import kotlinx.coroutines.flow.flowOn
import java.time.YearMonth

/**
 * Verde por debajo del 75 %, ámbar del 75 % al 100 % y rojo por encima: los colores con significado del tema, que se
 * leen bien en claro y en oscuro.
 */
@Composable
@ReadOnlyComposable
fun colorPresupuesto(estado: EstadoPresupuesto): Color = when (estado) {
    EstadoPresupuesto.VERDE -> Conjunta.colores.positivo
    EstadoPresupuesto.AMBAR -> Conjunta.colores.atencion
    EstadoPresupuesto.ROJO -> Conjunta.colores.negativo
}

/**
 * Tarjetas con el progreso de los presupuestos de [vista] en [mes]: primero el gasto del día a día ([TarjetaDiaADia]),
 * que sale siempre, y después, en una tarjeta, cada categoría con límite (el gasto total primero), con barra de color, lo que queda,
 * el ritmo diario permitido y un aviso si a este ritmo se pasará. [alVerDiaADia] abre los gastos del día a día
 * ([PantallaDiaADia]); sin él, esa tarjeta no se toca.
 */
@Composable
fun TarjetasPresupuesto(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    modifier: Modifier = Modifier,
    alVerDiaADia: (() -> Unit)? = null,
) {
    val repo = app.presupuestos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, vista, mes) { repo.progreso(vista, mes) }
    val progreso by flujo.collectAsStateWithLifecycle(null)
    val flujoDiaADia = remember(app, vista, mes, calculo) { app.diaADia.gasto(vista, mes).flowOn(calculo) }
    val diaADia = flujoDiaADia.collectAsStateWithLifecycle(null).value?.takeIf { it.vista == vista && it.mes == mes }
    val lista = progreso ?: return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        diaADia?.let { TarjetaDiaADia(it, alAbrir = alVerDiaADia) }
        // Con un presupuesto del día a día sí hay presupuesto (no está en [lista]); sin él, la tarjeta se mide contra lo
        // habitual y se dice, para que no parezca que la tarjeta de encima es un presupuesto.
        if (lista.isEmpty() && diaADia?.conPresupuesto != true) {
            Text(
                stringResource(if (diaADia?.limite != null) R.string.presupuestos_vacio_habitual else R.string.presupuestos_vacio),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Los límites, juntos en una tarjeta y separados por una línea fina: se leen como una lista, no como un montón.
        if (lista.isNotEmpty()) {
            Tarjeta(separacion = Espacio.l) {
                lista.forEachIndexed { i, p ->
                    if (i > 0) Separador()
                    ContenidoPresupuesto(p)
                }
            }
        }
    }
}

/** La barra de un presupuesto: [porcentaje] gastado, en su color y sin pasar de llena. */
@Composable
fun BarraPresupuesto(porcentaje: Int, color: Color) {
    BarraProgreso((porcentaje / 100f).coerceIn(0f, 1f), color)
}

/** Una tarjeta de presupuesto. Pública para que otras pantallas la puedan pintar con un progreso ya calculado. */
@Composable
fun TarjetaPresupuesto(progreso: ProgresoPresupuesto, modifier: Modifier = Modifier) {
    Tarjeta(modifier, separacion = Espacio.s) { ContenidoPresupuesto(progreso) }
}

/**
 * Lo de dentro de [TarjetaPresupuesto], para ir dentro de otra tarjeta (la de «Este mes» de Inicio): el nombre y el tanto
 * por ciento, la barra, lo gastado, lo que queda y, si va a pasarse, el aviso.
 */
@Composable
fun ContenidoPresupuesto(progreso: ProgresoPresupuesto, modifier: Modifier = Modifier) {
    val color = colorPresupuesto(progreso.estado)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                nombreCategoria(progreso.categoria),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.presupuestos_porcentaje, progreso.porcentaje),
                Modifier.padding(start = Espacio.s),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
        }
        BarraPresupuesto(progreso.porcentaje, color)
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

/** Nombre de lo que mide un presupuesto: su categoría, el gasto total o el del día a día. */
@Composable
internal fun nombrePresupuesto(categoria: Categoria?, diaADia: Boolean): String =
    if (diaADia) stringResource(R.string.presupuestos_dia_a_dia) else nombreCategoria(categoria)
