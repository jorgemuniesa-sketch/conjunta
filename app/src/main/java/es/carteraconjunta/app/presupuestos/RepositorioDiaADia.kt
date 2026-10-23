package es.carteraconjunta.app.presupuestos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.destacados.destacados
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.core.analisis.DesgloseDelMes
import es.carteraconjunta.core.analisis.Recibo
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.DiaADia
import es.carteraconjunta.core.presupuestos.GastoDelDiaADia
import es.carteraconjunta.core.presupuestos.Presupuesto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

/** Los recibos de una vista ([es.carteraconjunta.core.analisis.PrevisionDelMes.recibos]) y lo que no lo es. */
data class RecibosDeLaVista(val recibos: List<Recibo>, val ocultos: Set<String>)

/**
 * Los recibos de cada vista, los mismos de «Próximos cargos» y de la pantalla de recibos: salen del cálculo de Inicio
 * ([es.carteraconjunta.app.destacados.RepositorioDestacados.inicio]), que ya los tiene para las cuatro vistas.
 */
val AppConjunta.recibosPorVista: Flow<Map<Vista, RecibosDeLaVista>>
    get() = destacados.inicio.filterNotNull().map { inicio ->
        inicio.mapValues { (_, deVista) -> RecibosDeLaVista(deVista.prevision.recibos, deVista.prevision.ocultos) }
    }

val AppConjunta.diaADia: RepositorioDiaADia
    get() = servicio("presupuestos.dia_a_dia") { RepositorioDiaADia(movimientos, presupuestos.presupuestos, recibosPorVista) }

/** Lo que pinta la pantalla del gasto del día a día: la cifra y de dónde sale. */
class DesgloseDiaADia(val gasto: GastoDelDiaADia, val desglose: DesgloseDelMes, val cuentas: List<Cuenta>)

/**
 * El gasto del día a día ([DiaADia]): el gasto del mes sin los recibos, frente a lo habitual y a su presupuesto. Lee
 * el mes y los [DiaADia.MESES] anteriores; se recalcula al cambiar movimientos, cuentas, presupuestos o recibos. Quien
 * lo recoge lo pasa a otro hilo con `flowOn`.
 */
class RepositorioDiaADia(
    private val movimientos: RepositorioMovimientos,
    private val presupuestos: Flow<List<Presupuesto>>,
    private val recibos: Flow<Map<Vista, RecibosDeLaVista>>,
    private val hoy: () -> LocalDate = { AppConjunta.hoyMadridFecha() },
) {
    /**
     * El mes y los [DiaADia.MESES] anteriores, y uno más antes: así el primero que cuenta no parece empezado a medias en
     * una cuenta con pocos movimientos ([es.carteraconjunta.core.analisis.Analisis.primerMes]).
     */
    private fun leidos(mes: YearMonth): Flow<List<Movimiento>> =
        movimientos.movimientosEntre(mes.minusMonths(DiaADia.MESES + 1L).atDay(1), mes.atEndOfMonth())

    /** El gasto del día a día de [mes] en [vista]. */
    fun gasto(vista: Vista, mes: YearMonth): Flow<GastoDelDiaADia> =
        combine(leidos(mes), movimientos.cuentas, presupuestos, recibos, movimientos.primerasFechas) { movs, cuentas, lista, porVista, primeras ->
            val r = porVista[vista] ?: RecibosDeLaVista(emptyList(), emptySet())
            DiaADia.calcular(movs, cuentas, vista, mes, hoy(), r.recibos, r.ocultos, lista, primeras)
        }

    /** La cifra de [mes] en [vista] y los movimientos que la componen. */
    fun desglose(vista: Vista, mes: YearMonth): Flow<DesgloseDiaADia> =
        combine(leidos(mes), movimientos.cuentas, presupuestos, recibos, movimientos.primerasFechas) { movs, cuentas, lista, porVista, primeras ->
            val r = porVista[vista] ?: RecibosDeLaVista(emptyList(), emptySet())
            DesgloseDiaADia(
                DiaADia.calcular(movs, cuentas, vista, mes, hoy(), r.recibos, r.ocultos, lista, primeras),
                DiaADia.desglose(movs, cuentas, vista, mes, r.recibos, r.ocultos),
                cuentas,
            )
        }
}
