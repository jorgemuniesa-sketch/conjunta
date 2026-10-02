package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import java.time.LocalDate

/**
 * Propone planes semanales a partir de salidas de Trade Republic que se repiten: 3 o más del mismo importe en
 * semanas seguidas. Si caen siempre el mismo día de la semana, el plan lleva ese día; si Trade Republic las
 * ejecuta cada semana en un día distinto, el plan es de [Plan.CUALQUIER_DIA]. La persona solo tiene que elegir el ETF.
 */
object DeteccionPlanes {

    const val MINIMO_SEMANAS = 3

    /** Tope de planes propuestos por importe: más sería un error de datos, como movimientos duplicados. */
    const val MAXIMO_PLANES = 5

    /**
     * Salidas candidatas de la cuenta de Trade Republic de la persona:
     * - inversiones cuya compra está sin asignar (ni plan ni ETF, y no asignada a mano), o
     * - salidas sin descripción ni contraparte de cualquier otra categoría (normalmente otros gastos), porque el
     *   categorizador solo marca como inversión las ejecuciones de un plan que ya existe (ver *Categorías* en docs/PLAN.md).
     * Nunca traspasos ni movimientos con la categoría puesta a mano en otra cosa.
     *
     * Cuántos planes se proponen sale de la moda (lo más repetido), no del máximo, para que una semana con salidas
     * duplicadas no proponga planes de más. Los identificadores son deterministas, así que los dos móviles proponen
     * el mismo plan.
     */
    fun proponer(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        compras: Iterable<Compra>,
        planes: Iterable<Plan>,
    ): List<Plan> {
        val ids = ComprasAutomaticas.cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        val comprasPersona = compras.filter { it.persona == persona }
        val compraDe = comprasPersona.associateBy { it.movimientoId }
        val candidatas = movimientos.filter { it.cuentaId in ids && esCandidata(it, compraDe[it.id]) }
        // Un plan con compras ya se llevó sus salidas, que dejan de ser candidatas: no se descuenta otra vez.
        val conCompras = comprasPersona.mapNotNull { it.planId }.toSet()
        val planesLibres = planes.filter { it.persona == persona && it.id !in conCompras }

        return candidatas
            .groupBy { -it.importe }
            .toSortedMap()
            .flatMap { (importe, grupo) -> proponerImporte(persona, importe, grupo.map { it.fecha }, planesLibres) }
    }

    private fun esCandidata(mov: Movimiento, compra: Compra?): Boolean {
        if (!mov.importe.esNegativo || mov.parId != null || mov.categoria == Categoria.TRASPASO) return false
        return if (mov.categoria == Categoria.INVERSION) {
            compra == null || (compra.isin == null && compra.planId == null && compra.asignadaPor == AsignacionCompra.PLAN)
        } else {
            mov.descripcion.isBlank() && mov.contraparte.isNullOrBlank() && mov.origenCategoria != OrigenCategoria.MANUAL
        }
    }

    /**
     * Las salidas de un importe. Hacen falta [MINIMO_SEMANAS] semanas ISO seguidas con alguna salida. Son de día
     * fijo si al menos 3 de cada 4 caen en días de la semana con su propia racha semanal y esos días no pasan de
     * los planes de cada semana; si no, el día varía y se proponen planes de cualquier día.
     */
    private fun proponerImporte(persona: Persona, importe: Dinero, fechas: List<LocalDate>, planes: List<Plan>): List<Plan> {
        val porSemana = fechas.groupBy { ComprasAutomaticas.lunesDe(it) }
        val semanas = primeraRacha(porSemana.keys.sorted()) ?: return emptyList()
        val planesPorSemana = moda(semanas.map { porSemana.getValue(it).size })
        val porDia = fechas.groupBy { it.dayOfWeek.value }
        val diasFijos = porDia.filterValues { primeraRacha(it.distinct().sorted()) != null }.keys.sorted()
        val explicadas = fechas.count { it.dayOfWeek.value in diasFijos }
        val fijo = diasFijos.isNotEmpty() && diasFijos.size <= planesPorSemana && explicadas * 4 >= fechas.size * 3
        return if (fijo) {
            diasFijos.flatMap { proponerDiaFijo(persona, importe, it, porDia.getValue(it), planes) }.take(MAXIMO_PLANES)
        } else {
            proponerDiaVariable(persona, importe, semanas, porSemana, planesPorSemana, planes)
        }
    }

    /**
     * Si cada semana hay varias salidas iguales el mismo día (dos planes del mismo importe y día), se propone un
     * plan por cada una: el plan i-ésimo sale de las fechas con al menos i salidas, hasta la moda de salidas por
     * fecha. Los planes que ya existen con ese importe y ese día (o cualquier día), y no habían terminado antes
     * de la racha, cuentan como ya propuestos.
     */
    private fun proponerDiaFijo(
        persona: Persona,
        importe: Dinero,
        diaSemana: Int,
        fechas: List<LocalDate>,
        planes: List<Plan>,
    ): List<Plan> {
        val porFecha = fechas.groupingBy { it }.eachCount()
        val racha = primeraRacha(porFecha.keys.sorted()) ?: return emptyList()
        val maximo = moda(racha.map { porFecha.getValue(it) })
        val propuestas = mutableListOf<Plan>()
        for (i in 1..maximo) {
            val rachaI = primeraRacha(porFecha.filterValues { it >= i }.keys.sorted()) ?: continue
            val existentes = planes.count {
                it.importe == importe && (it.diaSemana == diaSemana || !it.diaFijo) && sigueEn(it, rachaI.first())
            }
            if (existentes >= i) continue
            propuestas += propuesta(persona, importe, diaSemana, rachaI.first(), i)
        }
        return propuestas
    }

    /**
     * Planes sin día fijo: tantos como la moda de salidas por semana de la racha. El i-ésimo empieza en la primera
     * salida de la primera semana de la racha con al menos i salidas. Los planes de cualquier día que ya existen
     * con ese importe y no habían terminado antes de la racha cuentan como ya propuestos.
     */
    private fun proponerDiaVariable(
        persona: Persona,
        importe: Dinero,
        semanas: List<LocalDate>,
        porSemana: Map<LocalDate, List<LocalDate>>,
        planesPorSemana: Int,
        planes: List<Plan>,
    ): List<Plan> {
        val existentes = planes.count { it.importe == importe && !it.diaFijo && sigueEn(it, semanas.first()) }
        return ((existentes + 1)..planesPorSemana).map { i ->
            val semana = semanas.first { porSemana.getValue(it).size >= i }
            propuesta(persona, importe, Plan.CUALQUIER_DIA, porSemana.getValue(semana).min(), i)
        }
    }

    private fun sigueEn(plan: Plan, fecha: LocalDate) = plan.fin == null || !plan.fin.isBefore(fecha)

    private fun propuesta(persona: Persona, importe: Dinero, diaSemana: Int, inicio: LocalDate, i: Int) = Plan(
        id = "detectado-${persona.id}-${importe.centimos}-$diaSemana-$inicio-$i",
        persona = persona,
        isin = null,
        importe = importe,
        diaSemana = diaSemana,
        inicio = inicio,
        fin = null,
        origen = OrigenPlan.DETECTADO,
    )

    /** El valor más repetido (con empate, el menor), como mucho [MAXIMO_PLANES]. 0 si no hay valores. */
    internal fun moda(valores: List<Int>): Int {
        val frecuencias = valores.groupingBy { it }.eachCount()
        val mayor = frecuencias.values.maxOrNull() ?: return 0
        return frecuencias.filterValues { it == mayor }.keys.min().coerceAtMost(MAXIMO_PLANES)
    }

    /** Primera serie de al menos [MINIMO_SEMANAS] fechas separadas exactamente una semana. */
    private fun primeraRacha(fechas: List<LocalDate>): List<LocalDate>? {
        var racha = mutableListOf<LocalDate>()
        for (fecha in fechas) {
            if (racha.isNotEmpty() && racha.last().plusWeeks(1) != fecha) {
                if (racha.size >= MINIMO_SEMANAS) return racha
                racha = mutableListOf()
            }
            racha += fecha
        }
        return racha.takeIf { it.size >= MINIMO_SEMANAS }
    }
}
