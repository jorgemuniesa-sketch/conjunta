package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.R
import es.carteraconjunta.app.analisis.FormatoAnalisis
import es.carteraconjunta.app.destacados.InicioDeVista
import es.carteraconjunta.app.presupuestos.BarraPresupuesto
import es.carteraconjunta.app.presupuestos.ContenidoPresupuesto
import es.carteraconjunta.app.ui.componentes.Cifra
import es.carteraconjunta.app.ui.componentes.Cifras
import es.carteraconjunta.app.ui.componentes.Frase
import es.carteraconjunta.app.presupuestos.colorPresupuesto
import es.carteraconjunta.app.presupuestos.presupuestos
import es.carteraconjunta.app.ui.Espacio
import es.carteraconjunta.app.ui.componentes.Cargando
import es.carteraconjunta.app.ui.componentes.LocalCalculo
import es.carteraconjunta.app.ui.componentes.LocalImportesOcultos
import es.carteraconjunta.app.ui.componentes.Tarjeta
import es.carteraconjunta.app.ui.componentes.AyudaPlegada
import es.carteraconjunta.app.ui.componentes.importeEnPantalla
import es.carteraconjunta.core.analisis.CifraDelMes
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
 * El mes en curso de una vista, lo primero de Inicio: la frase que dice cómo va el gasto ([fraseDelMes]), su dibujo
 * ([DibujoDelMes]) y debajo lo que ha entrado, lo que se ahorra y lo invertido; si la vista tiene un tope para el gasto
 * total, cómo va. Las cifras son las mismas de la pestaña Movimientos. [totales] son las de la vista en [mes] (ver
 * [recordarTotalesDelMes]), o null si aún se están calculando; [deLaVista], lo previsto y el dibujo del mes; y
 * [presupuesto], el de su gasto total (ver [recordarPresupuestosDelMes]).
 *
 * Todo se toca: el dibujo lleva a los gastos del mes y cada cifra a sus movimientos, ya filtrados (ver [IrAMovimientos]);
 * de ahí se vuelve a Inicio con atrás ([alAbrir] cambia de pestaña).
 *
 * Antes de cobrar, con lo que falta por entrar y la previsión de gasto a fin de mes ([AhorroPrevisto]), dice cómo acabaría
 * el ahorro: «Con la nómina del 28 y el gasto previsto, el ahorro del mes acabaría en +412,50 €.».
 *
 * En la vista conjunta no van las cifras: allí lo que entra son traspasos, que no son ingresos, y lo cuenta la sección de la
 * cuenta conjunta, que va justo debajo.
 */
@Composable
fun TarjetaEsteMes(
    mes: YearMonth,
    totales: TotalesMes?,
    presupuesto: ProgresoPresupuesto?,
    modifier: Modifier = Modifier,
    alAbrir: (() -> Unit)? = null,
    vista: Vista = Vista.TOTAL,
    nombre: String = "",
    deLaVista: InicioDeVista? = null,
) {
    val ir = abrirEnMovimientos(alAbrir)
    val abrir: (CifraDelMes) -> (() -> Unit)? = { cifra -> ir?.let { { it(DestinoMovimientos.Cifra(cifra, mes)) } } }
    Tarjeta(modifier, separacion = Espacio.l) {
        // Mientras llegan las cifras no se pintan ceros, que parecerían un mes sin movimientos.
        if (totales == null) {
            Cargando(compacto = true)
            return@Tarjeta
        }
        val acumulado = deLaVista?.acumulado
        Frase(fraseDelMes(vista, nombre, totales.gastos, deLaVista?.habitual, deLaVista?.prevision?.hoy?.dayOfMonth ?: 1))
        if (acumulado != null && totales.gastos.centimos > 0) {
            val alTocar = abrir(CifraDelMes.GASTOS)
            val verGastos = stringResource(R.string.mes_ver_gastos)
            DibujoDelMes(
                acumulado,
                deLaVista.habitual,
                vista,
                if (alTocar == null) Modifier else Modifier.clickable(interactionSource = null, indication = null, onClickLabel = verGastos, role = Role.Button, onClick = alTocar),
            )
        }
        val ahorro = remember(totales, deLaVista) { AhorroPrevisto.de(totales, deLaVista?.prevision) }
        if (vista != Vista.CONJUNTA) {
            val ver = stringResource(R.string.analisis_ver_movimientos)
            Cifras(
                listOfNotNull(
                    Cifra(stringResource(R.string.mes_entra), importeEnPantalla(FormatoAnalisis.eurosRedondos(totales.ingresos)), accion = ver, alTocar = abrir(CifraDelMes.INGRESOS)),
                    Cifra(
                        stringResource(R.string.movimientos_ahorro),
                        importeEnPantalla(FormatoAnalisis.eurosRedondosConSigno(totales.ahorro)),
                        nota = ahorro?.takeIf { it.antesDeCobrar }?.let { antesDeCobrar(it) },
                        accion = ver,
                        alTocar = abrir(CifraDelMes.AHORRO),
                    ),
                    Cifra(stringResource(R.string.movimientos_invertido), importeEnPantalla(FormatoAnalisis.eurosRedondos(totales.invertido)), accion = ver, alTocar = abrir(CifraDelMes.INVERTIDO))
                        .takeIf { totales.invertido.centimos > 0 },
                ),
            )
            if (ahorro != null) LineaPrevisto(ahorro)
        }
        if (presupuesto != null) PresupuestoDelMes(presupuesto)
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
