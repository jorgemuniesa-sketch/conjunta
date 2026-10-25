package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.ui.graficos.PuntoEvolucion
import es.carteraconjunta.core.inversiones.Aportaciones
import es.carteraconjunta.core.inversiones.EvolucionCartera
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.RentabilidadCartera
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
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
    /**
     * La rentabilidad anual de cada vista que ya está calculada (null si esa vista no la tiene). La de una vista que
     * aún no está aquí se está calculando.
     */
    val rentabilidad: Map<Vista, RentabilidadCartera?>,
    /**
     * Los puntos de la evolución de la cartera de cada vista, del día más antiguo al más reciente (la del patrimonio es
     * la de su pantalla, `RepositorioPatrimonio`): en el total, valor e invertido; en cada persona, su valor; en la
     * conjunta, nada. Cada punto lleva lo aportado ese día por las personas de la vista ([Aportaciones]).
     */
    val evolucionCartera: Map<Vista, List<PuntoEvolucion>>,
    /** Cómo le ha ido la bolsa a la cartera de cada vista en cada periodo que se puede contar ([Panel.mercado]). */
    val mercado: Map<Vista, Map<PeriodoMercado, MercadoDePeriodo>> = emptyMap(),
)

/**
 * Los estados de Inicio con cada cambio de [datos], valorados el día [hoy] (quien lo pide lo vuelve a pedir cuando
 * cambia el día: ver [recordarHoy]). Son cálculos sobre todas las compras y todos los precios: quien lo
 * recoge lo pasa a otro hilo con `flowOn`. Primero salen las cifras de las cuatro vistas, para pintar cuanto antes;
 * después la rentabilidad de cada vista, que es lo más lento, empezando por la que se está viendo ([vistaActual]).
 * Si los datos cambian a mitad, se termina con los que había y se sigue con los más recientes: nunca al revés.
 *
 * La rentabilidad anterior se sigue viendo hasta que llega la nueva, para que no desaparezca con cada cambio de los
 * datos. [rentabilidadAnterior] da la que ya se veía cuando se vuelve a empezar a leer (al volver a la app).
 */
internal fun estadosDeInicio(
    datos: Flow<DatosPanel>,
    hoy: LocalDate,
    rentabilidadAnterior: () -> Map<Vista, RentabilidadCartera?> = { emptyMap() },
    vistaActual: () -> Vista,
): Flow<EstadoInicio> = flow {
    var rentabilidad = rentabilidadAnterior()
    datos.conflate().collect { leidos ->
        val valoracion = Panel.valorar(leidos, hoy)
        val ordenadas = leidos.fotos.sortedBy { it.fecha }
        val historico = HistoricoPrecios(leidos.precios)
        val estado = EstadoInicio(
            cifras = Vista.entries.associateWith { Panel.cifras(valoracion, leidos.cuentas, it, leidos.nombres) },
            rentabilidad = rentabilidad,
            evolucionCartera = Vista.entries.associateWith { puntosDeCartera(ordenadas, it, leidos.compras) },
            mercado = Vista.entries.associateWith { Panel.mercado(leidos, valoracion, it, historico) },
        )
        emit(estado)
        val primera = vistaActual()
        for (vista in listOf(primera) + Vista.entries.filter { it != primera }) {
            rentabilidad = rentabilidad + (vista to Panel.rentabilidadAnual(leidos, valoracion, vista, hoy))
            emit(estado.copy(rentabilidad = rentabilidad))
        }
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

/**
 * Los puntos de la evolución de la cartera de [vista] con las fotos ya [ordenadas] por fecha, cada uno con lo que
 * aportaron ese día las personas de la vista. Desde el primer día con cartera: las fotos de antes valen cero y no son
 * datos ([EvolucionCartera.desdeElPrimerDato]).
 */
private fun puntosDeCartera(ordenadas: List<Foto>, vista: Vista, compras: List<Compra>): List<PuntoEvolucion> {
    if (vista == Vista.CONJUNTA) return emptyList()
    val valor = { foto: Foto ->
        when (vista) {
            Vista.TOTAL -> foto.valorCartera
            Vista.P1 -> foto.valorP1
            else -> foto.valorP2
        }
    }
    val conDatos = EvolucionCartera.desdeElPrimerDato(ordenadas, valor)
    val aportado = Aportaciones.porPunto(conDatos.map { it.fecha }, compras.filter { vista.incluye(Titular.de(it.persona)) })
    return conDatos.mapIndexed { i, foto ->
        val valores = if (vista == Vista.TOTAL) listOf(foto.valorCartera, foto.invertido) else listOf(valor(foto))
        PuntoEvolucion(foto.fecha, valores, aportado[i])
    }
}
