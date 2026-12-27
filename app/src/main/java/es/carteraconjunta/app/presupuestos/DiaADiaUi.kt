package es.carteraconjunta.app.presupuestos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.movimientos.ConDetalle
import es.carteraconjunta.app.movimientos.CifraProtagonista
import es.carteraconjunta.app.movimientos.TituloBloque
import es.carteraconjunta.app.ui.componentes.CabeceraInterior
import es.carteraconjunta.app.ui.componentes.FilaLibro
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Raya
import es.carteraconjunta.app.movimientos.DiaDeMovimientos
import es.carteraconjunta.app.movimientos.RepartoPorCategoria
import es.carteraconjunta.app.movimientos.nombreMes
import es.carteraconjunta.app.movimientos.notas
import es.carteraconjunta.app.ui.Conjunta
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.enPantalla
import es.carteraconjunta.app.ui.componentes.nombresVista
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.CifraDelMes
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import es.carteraconjunta.core.presupuestos.GastoDelDiaADia
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import java.time.YearMonth

/*
 * El gasto del día a día (ver *Gasto del día a día* en docs/PLAN.md): una cifra, el gasto del mes sin los recibos,
 * frente a su presupuesto o a lo habitual, con lo que queda al día. Va con los presupuestos y se toca para ver de dónde
 * sale, como las cifras del mes.
 */

/**
 * El gasto del día a día (el del mes sin los recibos) en una fila: lo gastado frente a su tope o, sin él, frente a lo
 * habitual, y cómo va a estas alturas. Con [alAbrir] se toca y lleva a de dónde sale ([PantallaDiaADia]).
 */
@Composable
fun FilaDiaADia(gasto: GastoDelDiaADia, modifier: Modifier = Modifier, alAbrir: (() -> Unit)? = null) {
    val limite = gasto.limite
    val ocultos = LocalImportesOcultos.current
    val color = colorPresupuesto(gasto.estado ?: EstadoPresupuesto.VERDE)
    FilaLibro(
        titulo = stringResource(R.string.presupuestos_dia_a_dia),
        importe = gasto.gastado.enPantalla(),
        modifier = modifier,
        detalle = when {
            ocultos || limite == null -> stringResource(R.string.dia_a_dia_sin_recibos)
            else -> textoQueda(gasto)
        },
        colorDetalle = if (gasto.pasado) color else Color.Unspecified,
        nota = when {
            limite == null || ocultos -> null
            gasto.conPresupuesto -> stringResource(R.string.presupuestos_de, FormatoAnalisis.eurosRedondos(limite))
            else -> stringResource(R.string.dia_a_dia_de_habitual, FormatoAnalisis.eurosRedondos(limite))
        },
        debajo = {
            gasto.porcentaje?.let { BarraPresupuesto(it, color) }
            // Sin tope y con el mes entero (uno cerrado o su último día), lo habitual a estas alturas es el mismo límite de la
            // barra: la línea repetiría lo que ya dice «Os habéis pasado en …».
            if (!ocultos && (limite == null || gasto.conPresupuesto || gasto.habitualHastaHoy != limite)) FrenteALoHabitual(gasto)
        },
        accion = stringResource(R.string.dia_a_dia_los_movimientos),
        alTocar = alAbrir,
    )
}

/** «145,00 € más que lo habitual a estas alturas (105,00 €)», o que aún no hay con qué comparar. */
@Composable
private fun FrenteALoHabitual(gasto: GastoDelDiaADia) {
    val habitual = gasto.habitualHastaHoy
    val diferencia = gasto.frenteALoHabitual
    val (texto, color) = when {
        habitual == null || diferencia == null ->
            stringResource(R.string.dia_a_dia_sin_habitual) to MaterialTheme.colorScheme.onSurfaceVariant
        diferencia.centimos > 0 ->
            stringResource(R.string.dia_a_dia_habitual_mas, diferencia.formatear(), habitual.formatear()) to Conjunta.colores.atencion
        diferencia.centimos < 0 ->
            stringResource(R.string.dia_a_dia_habitual_menos, (-diferencia).formatear(), habitual.formatear()) to MaterialTheme.colorScheme.onSurface
        else -> stringResource(R.string.dia_a_dia_habitual_igual, habitual.formatear()) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(texto, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun textoQueda(gasto: GastoDelDiaADia): String {
    val restante = gasto.restante ?: Dinero.CERO
    val ritmo = gasto.ritmoDiario ?: Dinero.CERO
    val conRitmo = gasto.diasRestantes > 0 && ritmo.centimos > 0
    // Sin presupuesto se mide contra lo habitual en un mes entero: se dice, que «Os habéis pasado» sonaba a límite y
    // debajo va otro «lo habitual», el de a estas alturas.
    if (!gasto.conPresupuesto) {
        return when {
            gasto.pasado -> stringResource(R.string.dia_a_dia_mas_que_habitual_mes, (-restante).formatear())
            conRitmo -> stringResource(R.string.dia_a_dia_quedan_habitual, restante.formatear(), ritmo.formatear())
            else -> stringResource(R.string.dia_a_dia_quedan_habitual_sin_ritmo, restante.formatear())
        }
    }
    return when {
        gasto.pasado -> stringResource(R.string.presupuestos_pasado, (-restante).formatear())
        conRitmo -> stringResource(R.string.dia_a_dia_quedan_ritmo, restante.formatear(), ritmo.formatear())
        else -> stringResource(R.string.presupuestos_quedan, restante.formatear())
    }
}

/**
 * De dónde sale el gasto del día a día de [mes] en [vista]: la cifra con lo que hay que saber de ella (contra qué se
 * mide, lo habitual, lo que queda al día y los recibos que no cuentan), por categoría y sus movimientos por días. Es la
 * pantalla de una cifra del mes (*De dónde sale cada cifra*) con los gastos sin recibos. Tocar una categoría llama a
 * [alVerCategoria]; tocar un movimiento abre su detalle. [volverA] es el nombre de la pantalla a la que se vuelve.
 */
@Composable
fun PantallaDiaADia(
    app: AppConjunta,
    vista: Vista,
    mes: YearMonth,
    volverA: String,
    alVolver: () -> Unit,
    alVerCategoria: (Categoria) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = alVolver)
    val titulo = stringResource(R.string.presupuestos_dia_a_dia)
    ConDetalle(app, volverA = titulo, modifier = modifier) { alTocar ->
        val repo = app.diaADia
        val notas = app.notas
        val calculo = LocalCalculo.current
        val flujo = remember(repo, notas, vista, mes, calculo) {
            combine(repo.desglose(vista, mes), notas.anotaciones) { d, a -> d to a }.flowOn(calculo)
        }
        val leido by flujo.collectAsStateWithLifecycle(null)
        // Lo calculado para otra vista u otro mes no se enseña como si fuera de este.
        val datos = leido?.takeIf { it.first.gasto.vista == vista && it.first.gasto.mes == mes }
        val nombreVista = nombresVista { app.preferencias.nombre(it) }.getValue(vista)
        Column(modifier.fillMaxSize()) {
            CabeceraInterior(volverA, alVolver, titulo, Modifier.padding(horizontal = Espacio.margen))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = Espacio.margen, end = Espacio.margen, top = Espacio.s, bottom = Espacio.xl),
                verticalArrangement = Arrangement.spacedBy(Espacio.l),
            ) {
                if (datos == null) {
                    item(key = "cargando") { Cargando() }
                    return@LazyColumn
                }
                val (d, anotaciones) = datos
                val gasto = d.gasto
                val movimientos = d.desglose.movimientos(CifraDelMes.GASTOS)
                item(key = "cifra") { CifraDiaADia(gasto, stringResource(R.string.dia_a_dia_periodo, nombreMes(mes), nombreVista)) }
                item(key = "categorias") {
                    RepartoPorCategoria(
                        titulo = stringResource(R.string.dia_a_dia_por_categoria),
                        porCategoria = d.desglose.totales.gastosPorCategoria,
                        alAbrir = alVerCategoria,
                        modifier = Modifier.padding(top = Espacio.l),
                        aLaVista = Categoria.entries.size,
                        bizumSinGasto = d.desglose.totales.bizumSinGasto,
                    )
                }
                if (movimientos.isEmpty()) {
                    item(key = "vacio") {
                        Text(stringResource(R.string.dia_a_dia_vacio), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    item(key = "titulo-lista") { TituloBloque(stringResource(R.string.dia_a_dia_los_movimientos)) }
                    val cuentas = d.cuentas.associateBy { it.id }
                    val porDia = movimientos.groupBy { it.fecha }.toSortedMap(compareByDescending { it }).toList()
                    items(porDia, key = { it.first.toString() }, contentType = { "dia" }) { (fecha, delDia) ->
                        DiaDeMovimientos(fecha, delDia, cuentas, anotaciones ?: Anotaciones.NINGUNA, alTocar)
                    }
                }
            }
        }
    }
}

/** La cifra, grande, y debajo contra qué se mide, lo habitual, lo que queda al día y los recibos que no cuentan. */
@Composable
private fun CifraDiaADia(gasto: GastoDelDiaADia, deCuando: String) = Column(verticalArrangement = Arrangement.spacedBy(Espacio.l)) {
    CifraProtagonista(deCuando, gasto.gastado.formatear(), MaterialTheme.colorScheme.onSurface) {
        Text(stringResource(R.string.dia_a_dia_ayuda), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // Cómo se saca lo habitual, una vez y en su fila: la del mes entero si no hay presupuesto; si lo hay, la de hoy.
    val comoSale = if (gasto.mesesPrevios > 0) pluralStringResource(R.plurals.dia_a_dia_meses, gasto.mesesPrevios, gasto.mesesPrevios) else null
    Tarjeta(relleno = 0.dp, separacion = 0.dp) {
        Raya()
        gasto.limite?.let { limite ->
            if (gasto.conPresupuesto) {
                FilaLibro(stringResource(R.string.dia_a_dia_limite), limite.formatear())
            } else {
                FilaLibro(stringResource(R.string.dia_a_dia_habitual_mes), limite.formatear(), detalle = comoSale)
            }
        }
        gasto.habitualHastaHoy?.let {
            FilaLibro(stringResource(R.string.dia_a_dia_habitual_hoy), it.formatear(), detalle = comoSale.takeIf { gasto.conPresupuesto })
        }
        gasto.ritmoDiario?.takeIf { gasto.diasRestantes > 0 && it.centimos > 0 }?.let {
            FilaLibro(stringResource(R.string.dia_a_dia_al_dia), it.formatear())
        }
        if (gasto.cargosDeRecibos > 0) FilaLibro(stringResource(R.string.dia_a_dia_recibos_del_mes), gasto.recibos.formatear(), apagado = true)
    }
}
