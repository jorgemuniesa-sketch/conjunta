package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.presupuestos.BarraPresupuesto
import es.carteraconjunta.app.presupuestos.ContenidoPresupuesto
import es.carteraconjunta.app.ui.componentes.Separador
import es.carteraconjunta.app.presupuestos.colorPresupuesto
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.CabeceraSeccion
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.categorias.TotalesMes
import es.carteraconjunta.core.inicio.AhorroPrevisto
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.ProgresoPresupuesto
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
 * [presupuesto], el de su gasto total (ver [recordarPresupuestosDelMes]). [alAbrir] lleva a esa pestaña: con «Ver
 * movimientos», a la lista del mes, y tocando una cifra, a los movimientos de esa cifra ya filtrados (ver
 * [IrAMovimientos]), de donde se vuelve a Inicio con atrás.
 *
 * Antes de cobrar, con [prevision] (la de «Próximos cargos» de la vista, la misma de esa tarjeta), dice cómo acabaría el
 * ahorro con lo que falta por entrar y la previsión de gasto a fin de mes ([AhorroPrevisto]): «Con la nómina del 28 y el
 * gasto previsto, el ahorro del mes acabaría en +412,50 €.». Si con eso el mes acaba en cero o más, un ahorro aún
 * negativo no se pinta en rojo: es que no se ha cobrado.
 *
 * Con los importes ocultos ([LocalImportesOcultos]) las cifras van tapadas y se quedan los porcentajes y las frases: la
 * parte de lo que entra que queda y lo gastado del presupuesto.
 */
@Composable
fun TarjetaEsteMes(
    mes: YearMonth,
    totales: TotalesMes?,
    presupuesto: ProgresoPresupuesto?,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
    prevision: PrevisionDelMes? = null,
) {
    val ocultos = LocalImportesOcultos.current
    val ir = abrirEnMovimientos(alAbrir)

    val accion: (@Composable () -> Unit)? = if (alAbrir == null) {
        null
    } else {
        // Con el texto alineado con el borde del contenido, como las cifras de debajo.
        { AccionCabecera(stringResource(R.string.inicio_ver_movimientos), alPulsar = alAbrir) }
    }
    Tarjeta(modifier, separacion = Espacio.l) {
        CabeceraSeccion(stringResource(R.string.inicio_este_mes), icono = R.drawable.ic_movimientos, subtitulo = nombreMes(mes), accion = accion)
        // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
        if (totales == null) {
            Cargando(compacto = true)
        } else {
            val ahorro = remember(totales, prevision) { AhorroPrevisto.de(totales, prevision) }
            ResumenMes(
                totales,
                ocultos,
                alAbrir = ir?.let { { cifra -> it(DestinoMovimientos.Cifra(cifra, mes)) } },
                antesDeCobrar = ahorro?.takeIf { it.antesDeCobrar }?.let { antesDeCobrar(it) },
                previsto = ahorro?.let { { LineaPrevisto(it) } },
            )
        }
        if (presupuesto != null) {
            Separador()
            PresupuestoDelMes(presupuesto)
        }
    }
}

/**
 * El presupuesto del gasto total del mes de una vista, como lo pinta «Este mes» (y «Cuenta conjunta» en la vista conjunta,
 * donde va en su lugar). Con los importes ocultos, sin cifras.
 */
@Composable
internal fun PresupuestoDelMes(presupuesto: ProgresoPresupuesto) {
    if (LocalImportesOcultos.current) PresupuestoOculto(presupuesto) else ContenidoPresupuesto(presupuesto)
}

/** El presupuesto del gasto total sin importes: su nombre, el tanto por ciento gastado y la barra. */
@Composable
private fun PresupuestoOculto(progreso: ProgresoPresupuesto) {
    val color = colorPresupuesto(progreso.estado)
    Column(verticalArrangement = Arrangement.spacedBy(Espacio.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.presupuestos_total), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.presupuestos_porcentaje, progreso.porcentaje),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = color,
            )
        }
        BarraPresupuesto(progreso.porcentaje, color)
    }
}

/**
 * Si el ahorro de [totales] es negativo solo porque aún falta lo que entra este mes: con la misma previsión que «Este mes»
 * de Inicio ([AhorroPrevisto], la de «Próximos cargos»). Así Movimientos, el análisis y la pantalla del ahorro lo pintan
 * en tinta el mismo día que Inicio dice «Aún falta la nómina», y no en rojo. Sin previsión (otro mes, aún calculándose),
 * false.
 */
@Composable
internal fun ahorroAntesDeCobrar(app: AppConjunta, vista: Vista, totales: TotalesMes?): Boolean {
    if (totales == null || !totales.ahorro.esNegativo) return false
    val inicio = es.carteraconjunta.app.destacados.recordarDestacadosDeInicio(app).value
    return AhorroPrevisto.de(totales, inicio?.get(vista)?.prevision)?.antesDeCobrar == true
}

/** Lo que dice la baldosa del ahorro cuando aún es negativo pero el mes acaba bien: qué falta. */
@Composable
private fun antesDeCobrar(ahorro: AhorroPrevisto): String = stringResource(
    when {
        ahorro.soloNominas && ahorro.unico != null -> R.string.inicio_mes_antes_de_la_nomina
        ahorro.soloNominas -> R.string.inicio_mes_antes_de_las_nominas
        else -> R.string.inicio_mes_antes_de_cobrar
    },
)

/**
 * Cómo acabaría el ahorro del mes, en una frase normal: «Con la nómina del 28 y el gasto previsto, el ahorro del mes
 * acabaría en +412,50 €.» (sin el día si llega con retraso del mes pasado: «la nómina que falta»). Debajo, plegado tras su
 * (i), cómo se calcula y en qué se diferencia del saldo previsto de «Próximos cargos».
 */
@Composable
private fun LineaPrevisto(ahorro: AhorroPrevisto) {
    val importe = importeEnPantalla(conSigno(ahorro.previsto))
    val unico = ahorro.unico
    val dia = ahorro.diaDelUnico
    val frase = when {
        dia != null && ahorro.soloNominas -> stringResource(R.string.inicio_mes_con_nomina, dia, importe)
        dia != null -> stringResource(R.string.inicio_mes_con_ingreso, dia, importe)
        // Uno solo que llega con retraso del mes pasado: sin su día.
        unico != null && ahorro.soloNominas -> stringResource(R.string.inicio_mes_con_nomina_que_falta, importe)
        unico != null -> stringResource(R.string.inicio_mes_con_ingreso_que_falta, importe)
        ahorro.soloNominas -> stringResource(R.string.inicio_mes_con_nominas, importe)
        else -> stringResource(R.string.inicio_mes_con_lo_que_entra, importe)
    }
    Column {
        Text(frase, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        AyudaPlegada(stringResource(R.string.inicio_mes_previsto_ayuda), etiqueta = stringResource(R.string.inicio_mes_previsto_como))
    }
}
