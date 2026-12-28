package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

/*
 * Lo que la pestaña Inicio calcula fuera del hilo de la pantalla. Sin Android ni Compose, para probarlo con JUnit.
 */

/**
 * Lo que Inicio pinta de la cartera, ya calculado para las cuatro vistas: cambiar de vista es solo elegir otra entrada,
 * sin volver a calcular nada.
 */
internal data class EstadoInicio(
    val cifras: Map<Vista, CifrasPanel>,
    /** Cómo le ha ido la bolsa a la cartera de cada vista en cada periodo que se puede contar ([Panel.mercado]). */
    val mercado: Map<Vista, Map<PeriodoMercado, MercadoDePeriodo>> = emptyMap(),
    /**
     * Cuántas cosas esperan una decisión en Cartera ([EstadoCartera.porDecidir]); null mientras no se sabe. La de antes
     * se sigue viendo hasta que llega la nueva.
     */
    val porDecidir: Int? = null,
)

/** Lo que, además de [DatosPanel], hace falta para contar lo que espera una decisión en Cartera. */
internal class DeLaCartera(
    val fondos: List<Fondo> = emptyList(),
    val planes: List<Plan> = emptyList(),
    /** Las salidas de inversión, con su concepto. */
    val inversiones: List<Movimiento> = emptyList(),
)

/**
 * Los estados de Inicio con cada cambio de [datos], valorados el día [hoy] (quien lo pide lo vuelve a pedir cuando
 * cambia el día: ver [recordarHoy]). Son cálculos sobre todas las compras y todos los precios: quien lo
 * recoge lo pasa a otro hilo con `flowOn`. Primero salen las cifras de las cuatro vistas, para pintar cuanto antes;
 * después, lo que espera una decisión en Cartera, con [deLaCartera] y como lo cuenta la pestaña
 * ([EstadoCartera.porDecidir]). Si los datos cambian a mitad, se termina con los que había y se sigue con los más recientes:
 * nunca al revés.
 */
internal fun estadosDeInicio(datos: Flow<DatosPanel>, hoy: LocalDate, deLaCartera: Flow<DeLaCartera> = flowOf(DeLaCartera())): Flow<EstadoInicio> = flow {
    var porDecidir: Int? = null
    combine(datos, deLaCartera) { leidos, cartera -> leidos to cartera }.conflate().collect { (leidos, cartera) ->
        val valoracion = Panel.valorar(leidos, hoy)
        val historico = HistoricoPrecios(leidos.precios)
        val estado = EstadoInicio(
            cifras = Vista.entries.associateWith { Panel.cifras(valoracion, leidos.cuentas, it, leidos.nombres) },
            mercado = Vista.entries.associateWith { Panel.mercado(leidos, valoracion, it, historico) },
            porDecidir = porDecidir,
        )
        emit(estado)
        porDecidir = EstadoCartera.porDecidir(leidos, cartera.fondos, cartera.planes, hoy, cartera.inversiones)
        emit(estado.copy(porDecidir = porDecidir))
    }
}

/**
 * Desde cuándo son frescos los saldos de [vista]: la lectura más antigua de sus cuentas que se siguen leyendo, en
 * milisegundos. Una cuenta con el permiso caducado ya no se lee y no cuenta (tiene su propio aviso); una que aún no se
 * ha leído nunca, tampoco. null si no hay ninguna lectura de la que hablar.
 */
internal fun frescura(cuentas: List<CuentaE>, vista: Vista): Long? = cuentas
    .filter { c -> c.status != EstadoCuenta.CADUCADA.id && Titular.entries.firstOrNull { it.id == c.owner }?.let(vista::incluye) == true }
    .mapNotNull { it.lastSync }
    .minOrNull()
