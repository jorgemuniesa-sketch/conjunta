package es.carteraconjunta.app.objetivos

import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.movimientos.movimientos
import es.carteraconjunta.app.presupuestos.RecibosDeLaVista
import es.carteraconjunta.app.presupuestos.recibosPorVista
import es.carteraconjunta.core.colchon.Colchon
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth

val AppConjunta.colchon: RepositorioColchon
    get() = servicio("objetivos.colchon") { RepositorioColchon(movimientos, recibosPorVista, ajustesCompartidos) }

/**
 * El colchón de las cuatro vistas ([Colchones]): lo que cuesta vivir un mes, cuántos meses cubre lo que hay en las
 * cuentas y los gastos anuales. La meta (3, 6 o 12 meses) es la misma en los dos móviles: va en los ajustes
 * compartidos ([META]). Quien lo recoge lo pasa a otro hilo con `flowOn`.
 */
class RepositorioColchon(
    private val movimientos: RepositorioMovimientos,
    private val recibos: Flow<Map<Vista, RecibosDeLaVista>>,
    private val ajustes: AjustesCompartidos,
    private val hoy: () -> LocalDate = { AppConjunta.hoyMadridFecha() },
) {
    /** Lo último calculado, para pintarlo al momento al volver a Inicio o a la pantalla. null hasta el primer cálculo. */
    @Volatile
    var ultimo: Map<Vista, Colchon>? = null

    /** La meta elegida, en meses, y cada cambio, venga de este móvil o del otro. */
    val meta: Flow<Int> = ajustes.valor(META).map(Colchones::meta)

    /** Elige la meta: 3, 6 o 12 meses. Se ve al momento y viaja al otro móvil. */
    fun elegirMeta(meses: Int) {
        if (meses in Colchones.METAS) ajustes.guardar(META, meses.toString())
    }

    /**
     * El colchón de las cuatro vistas a la vez, para que cambiar de vista no espere a nada. Lee los [Colchones.MESES]
     * meses completos anteriores y el mes en curso; el primer mes completo de cada vista sale del primer movimiento
     * guardado de cada cuenta ([RepositorioMovimientos.primerasFechas]), no del primero de lo leído.
     */
    fun estado(): Flow<Map<Vista, Colchon>> {
        val dia = hoy()
        val desde = YearMonth.from(dia).minusMonths(Colchones.MESES + 1L).atDay(1)
        return combine(
            movimientos.movimientosEntre(desde, dia),
            movimientos.cuentas,
            recibos,
            meta,
            movimientos.primerasFechas,
        ) { movs, cuentas, porVista, meses, primeras ->
            Vista.entries.associateWith { vista ->
                val r = porVista[vista] ?: RecibosDeLaVista(emptyList(), emptySet())
                Colchones.calcular(movs, cuentas, vista, dia, r.recibos, r.ocultos, meses, primeras)
            }
        }
    }

    companion object {
        /** El ajuste compartido con la meta, en meses. */
        const val META = "objetivos.colchon.meta"
    }
}
