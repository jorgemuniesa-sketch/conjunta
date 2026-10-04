package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Compras de ETF deducidas de las salidas de inversión de Trade Republic
 * (ver *Compras automáticas de ETF* en docs/PLAN.md). Sin efectos secundarios: con las mismas
 * entradas devuelve siempre las mismas compras, así que repetir la tarea no duplica nada y una
 * compra sin precio se recalcula sola cuando llega el cierre.
 */
object ComprasAutomaticas {

    /** Participaciones con 6 decimales, redondeando las mitades hacia arriba (HALF_UP), como [es.carteraconjunta.core.Dinero]. */
    const val DECIMALES_PARTICIPACIONES = 6
    val REDONDEO_PARTICIPACIONES: RoundingMode = RoundingMode.HALF_UP

    /** Días anteriores a la fecha del movimiento en los que puede caer la ejecución del plan (festivos, contabilización). */
    const val DIAS_DESPLAZAMIENTO = 3L

    /** Cuentas de efectivo de Trade Republic de la persona. */
    fun cuentasTradeRepublic(persona: Persona, cuentas: Iterable<Cuenta>): List<Cuenta> =
        cuentas.filter { it.esTradeRepublic && it.titular == Titular.de(persona) }

    /**
     * Desde cuándo cuentan las compras de la persona en el ETF [isin] (`as_of`): la fecha de su partida en ese ETF.
     * Si no tiene partida en él, o la compra aún no tiene ETF, la más antigua de sus partidas, que es el día en que
     * apuntó todo lo que tenía: así dar de alta más tarde la partida de un ETF nuevo no se lleva por delante las
     * compras de los demás. null si la persona no tiene ninguna partida: se parte de cero y cuentan todas.
     */
    fun puntoDePartida(persona: Persona, isin: String?, partida: Iterable<Participaciones>): LocalDate? {
        val suyas = partida.filter { it.persona == persona }
        return suyas.filter { it.isin == isin }.maxOfOrNull { it.aFecha } ?: suyas.minOfOrNull { it.aFecha }
    }

    /** Salidas de inversión de la cuenta de Trade Republic de la persona, por fecha e id. */
    fun salidasDeInversion(persona: Persona, cuentas: Iterable<Cuenta>, movimientos: Iterable<Movimiento>): List<Movimiento> {
        val ids = cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        return movimientos
            .filter { it.cuentaId in ids && it.categoria == Categoria.INVERSION && it.importe.esNegativo }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
    }

    /**
     * Compras de la persona: sus salidas de inversión posteriores al punto de partida del ETF que les toca
     * ([puntoDePartida]). El reparto entre planes se hace con todas las salidas, también las anteriores, igual que en
     * las categorías: así la ejecución de una semana no cambia de plan según dónde caiga el punto de partida.
     *
     * @param existentes compras guardadas: las asignadas a mano (`MANUAL`) ganan a los planes.
     */
    fun deducir(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        partida: Iterable<Participaciones>,
        planes: Iterable<Plan>,
        precios: HistoricoPrecios,
        existentes: Iterable<Compra> = emptyList(),
    ): List<Compra> {
        val manuales = existentes
            .filter { it.persona == persona && it.asignadaPor == AsignacionCompra.MANUAL }
            .associateBy { it.movimientoId }
        val salidas = salidasDeInversion(persona, cuentas, movimientos)
        val reparto = repartir(salidas.filter { it.id !in manuales }, planes.filter { it.persona == persona }) { it.id }
        val desde = HashMap<String?, LocalDate?>()

        return salidas.mapNotNull { mov ->
            val manual = manuales[mov.id]
            val plan = reparto[mov.id]
            val isin = if (manual != null) manual.isin else plan?.isin
            val asOf = desde.getOrPut(isin) { puntoDePartida(persona, isin, partida) }
            when {
                asOf != null && !mov.fecha.isAfter(asOf) -> null
                manual != null -> compra(mov, persona, isin, null, AsignacionCompra.MANUAL, precios)
                plan != null -> compra(mov, persona, isin, plan.id, AsignacionCompra.PLAN, precios)
                else -> compra(mov, persona, null, null, AsignacionCompra.PLAN, precios)
            }
        }
    }

    /**
     * Reparte unas salidas de una persona entre las ejecuciones de sus planes. Cada ejecución (un plan en una fecha
     * de [fechaEjecucion]) se lleva una sola salida de su importe: van por fecha e id, y a cada una le toca el primer
     * plan libre por fecha de inicio e id. A un plan de cualquier día le toca así una salida por semana.
     *
     * Lo usan las compras y las categorías ([es.carteraconjunta.core.categorias.Categorizador]), para que una salida
     * que cuenta como inversión por un plan tenga siempre la compra de ese plan.
     *
     * @return el plan de cada salida a la que le toca uno, por la clave que da [clave].
     */
    fun <K> repartir(salidas: Iterable<Movimiento>, planes: Iterable<Plan>, clave: (Movimiento) -> K): Map<K, Plan> {
        val ordenados = planes.sortedWith(compareBy({ it.inicio }, { it.id }))
        val usados = mutableSetOf<Pair<String, LocalDate>>()
        val reparto = LinkedHashMap<K, Plan>()
        for (mov in salidas.sortedWith(compareBy({ it.fecha }, { it.id }, { it.cuentaId }))) {
            val importe = -mov.importe
            for (plan in ordenados) {
                if (plan.importe != importe) continue
                val ejecucion = fechaEjecucion(plan, mov.fecha) ?: continue
                if (usados.add(plan.id to ejecucion)) {
                    reparto[clave(mov)] = plan
                    break
                }
            }
        }
        return reparto
    }

    /**
     * Día en que tocaba ejecutar el plan si el movimiento es una ejecución suya: el de su día de la semana
     * entre la fecha del movimiento y los 3 días anteriores, siempre que el plan estuviera activo ese día.
     * Para un plan sin día fijo, el lunes de la semana ISO del movimiento si el plan estaba activo en su fecha.
     */
    fun fechaEjecucion(plan: Plan, fechaMovimiento: LocalDate): LocalDate? {
        if (!plan.diaFijo) return lunesDe(fechaMovimiento).takeIf { plan.activoEn(fechaMovimiento) }
        return (0..DIAS_DESPLAZAMIENTO)
            .map { fechaMovimiento.minusDays(it) }
            .firstOrNull { it.dayOfWeek.value == plan.diaSemana }
            ?.takeIf { plan.activoEn(it) }
    }

    /** Lunes de la semana ISO (lunes a domingo) de la fecha. */
    fun lunesDe(fecha: LocalDate): LocalDate = fecha.minusDays(fecha.dayOfWeek.value - 1L)

    /** Importe entre precio con 6 decimales (HALF_UP). */
    fun participaciones(importe: BigDecimal, precio: BigDecimal): BigDecimal =
        importe.divide(precio, DECIMALES_PARTICIPACIONES, REDONDEO_PARTICIPACIONES)

    private fun compra(
        mov: Movimiento,
        persona: Persona,
        isin: String?,
        planId: String?,
        asignadaPor: AsignacionCompra,
        precios: HistoricoPrecios,
    ): Compra {
        val importe = -mov.importe
        val precio = isin?.let { precios.cierreEnOAntes(it, mov.fecha) }?.takeIf { it.precio.signum() > 0 }
        return Compra(
            movimientoId = mov.id,
            persona = persona,
            isin = isin,
            planId = planId,
            fecha = mov.fecha,
            importe = importe,
            precio = precio?.precio,
            fechaPrecio = precio?.fecha,
            participaciones = precio?.let { participaciones(importe.aEuros(), it.precio) },
            asignadaPor = asignadaPor,
        )
    }
}
