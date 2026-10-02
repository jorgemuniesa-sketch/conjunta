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
     * `as_of` del punto de partida de la persona: la fecha más reciente de sus participaciones de partida
     * (un CSV las deja todas con la misma). null si no hay: se parte de cero y cuentan todas las salidas.
     */
    fun puntoDePartida(persona: Persona, partida: Iterable<Participaciones>): LocalDate? =
        partida.filter { it.persona == persona }.maxOfOrNull { it.aFecha }

    /** Salidas de inversión de la cuenta de Trade Republic de la persona posteriores a `as_of`, por fecha e id. */
    fun salidasDeInversion(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        asOf: LocalDate?,
    ): List<Movimiento> {
        val ids = cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        return movimientos
            .filter { it.cuentaId in ids && it.categoria == Categoria.INVERSION && it.importe.esNegativo }
            .filter { asOf == null || it.fecha.isAfter(asOf) }
            .sortedWith(compareBy({ it.fecha }, { it.id }))
    }

    /**
     * Compras de la persona.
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
        val asOf = puntoDePartida(persona, partida)
        val manuales = existentes
            .filter { it.persona == persona && it.asignadaPor == AsignacionCompra.MANUAL }
            .associateBy { it.movimientoId }
        val planesOrdenados = planes.filter { it.persona == persona }.sortedWith(compareBy({ it.inicio }, { it.id }))
        // Cada plan se ejecuta una vez por semana: (plan, fecha de ejecución) solo se usa para un movimiento. En los
        // planes sin día fijo la fecha de ejecución es el lunes de la semana ISO, así que les toca una salida por semana.
        val usados = mutableSetOf<Pair<String, LocalDate>>()

        return salidasDeInversion(persona, cuentas, movimientos, asOf).map { mov ->
            val importe = -mov.importe
            val manual = manuales[mov.id]
            if (manual != null) {
                return@map compra(mov, persona, manual.isin, null, AsignacionCompra.MANUAL, precios)
            }
            val encaje = planesOrdenados.firstNotNullOfOrNull { plan ->
                val ejecucion = fechaEjecucion(plan, mov.fecha)
                if (plan.importe == importe && ejecucion != null && (plan.id to ejecucion) !in usados) plan to ejecucion else null
            }
            if (encaje == null) {
                compra(mov, persona, null, null, AsignacionCompra.PLAN, precios)
            } else {
                usados += encaje.first.id to encaje.second
                compra(mov, persona, encaje.first.isin, encaje.first.id, AsignacionCompra.PLAN, precios)
            }
        }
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
