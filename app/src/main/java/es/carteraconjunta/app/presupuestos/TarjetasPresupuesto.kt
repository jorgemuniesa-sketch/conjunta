package es.carteraconjunta.app.presupuestos

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.movimientos.AccionCabecera
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.BarraProgreso
import es.carteraconjunta.app.ui.componentes.Esqueleto
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.HuesoDeFila
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Seccion
import androidx.compose.foundation.layout.padding
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import kotlinx.coroutines.flow.flowOn
import java.time.YearMonth

/**
 * El color de un tope: la tinta de la vista mientras cabe y ciruela, que es lo que hay que mirar, cuando se ha pasado. Lo
 * dice también el texto.
 */
@Composable
@ReadOnlyComposable
fun colorPresupuesto(estado: EstadoPresupuesto): Color = when (estado) {
    EstadoPresupuesto.VERDE, EstadoPresupuesto.AMBAR -> Conjunta.colores.acento
    EstadoPresupuesto.ROJO -> Conjunta.colores.atencion
}

/**
 * Los topes de [vista] en [mes], uno por fila: primero el gasto del día a día ([FilaDiaADia]), que sale siempre, y después
 * cada categoría con límite (el gasto total primero), con lo gastado, su barra, lo que queda y, si a este ritmo se pasará,
 * el aviso. [alVerDiaADia] abre los gastos del día a día ([PantallaDiaADia]); [alVerCategoria], los movimientos de un tope
 * (null, los del gasto total); y [alEditar], el editor.
 */
@Composable
fun TarjetasPresupuesto(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    modifier: Modifier = Modifier,
    alVerDiaADia: (() -> Unit)? = null,
    alVerCategoria: ((Categoria?) -> Unit)? = null,
    alEditar: (() -> Unit)? = null,
) {
    val repo = app.presupuestos
    val calculo = LocalCalculo.current
    val flujo = remember(repo, vista, mes) { repo.progreso(vista, mes) }
    val progreso by flujo.collectAsStateWithLifecycle(null)
    val flujoDiaADia = remember(app, vista, mes, calculo) { app.diaADia.gasto(vista, mes).flowOn(calculo) }
    val diaADia = flujoDiaADia.collectAsStateWithLifecycle(null).value?.takeIf { it.vista == vista && it.mes == mes }
    val lista = progreso
    if (lista == null) {
        // Mientras llega, su sitio: si apareciera de golpe, empujaría lo de debajo justo cuando se va a tocar.
        Seccion(stringResource(R.string.presupuestos_titulo), modifier) {
            Esqueleto(Modifier.padding(horizontal = Espacio.margen, vertical = Espacio.l)) { HuesoDeFila() }
        }
        return
    }
    Seccion(
        stringResource(R.string.presupuestos_titulo),
        modifier,
        accion = alEditar?.let { { AccionCabecera(stringResource(if (lista.isEmpty() && diaADia?.conPresupuesto != true) R.string.presupuestos_poner else R.string.movimientos_editar_presupuestos), alPulsar = it) } },
    ) {
        diaADia?.let { FilaDiaADia(it, alAbrir = alVerDiaADia) }
        lista.forEach { tope -> FilaDeTope(tope, alTocar = alVerCategoria?.let { { it(tope.categoria) } }) }
    }
}

/** La barra de un tope: [porcentaje] gastado, en su color y sin pasar de llena. Lo que dice va en cifras en su fila. */
@Composable
fun BarraPresupuesto(porcentaje: Int, color: Color, modifier: Modifier = Modifier) {
    BarraProgreso((porcentaje / 100f).coerceIn(0f, 1f), color, modifier.clearAndSetSemantics {}.padding(top = 7.dp, bottom = 5.dp))
}

/**
 * Un tope del mes en una fila: su nombre, lo gastado y de cuánto, lo que queda, la barra y, si va a pasarse, el aviso. Con
 * los importes ocultos se queda el tanto por ciento. Con [alTocar] lleva a los movimientos que suman.
 */
@Composable
fun FilaDeTope(progreso: ProgresoPresupuesto, modifier: Modifier = Modifier, alTocar: (() -> Unit)? = null) {
    val ocultos = LocalImportesOcultos.current
    val color = colorPresupuesto(progreso.estado)
    val porCiento = stringResource(R.string.presupuestos_porcentaje, progreso.porcentaje)
    FilaLibro(
        titulo = nombreCategoria(progreso.categoria),
        importe = progreso.gastado.enPantalla(),
        modifier = modifier,
        detalle = if (ocultos) porCiento else textoRestante(progreso),
        colorDetalle = if (progreso.pasado) color else Color.Unspecified,
        nota = if (ocultos) null else stringResource(R.string.presupuestos_de, FormatoAnalisis.eurosRedondos(progreso.limite)),
        debajo = {
            BarraPresupuesto(progreso.porcentaje, color)
            if (progreso.seVaAPasar && !ocultos) {
                Text(
                    stringResource(R.string.presupuestos_aviso_ritmo, FormatoAnalisis.eurosRedondos(progreso.proyeccion)),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Conjunta.colores.atencion,
                )
            }
        },
        accion = stringResource(R.string.movimientos_ver_categoria),
        alTocar = alTocar,
    )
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
