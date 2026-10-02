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
 * Propone planes semanales a partir de salidas de Trade Republic que se repiten: 3 o más del mismo importe,
 * el mismo día de la semana y en semanas seguidas. La persona solo tiene que elegir el ETF.
 */
object DeteccionPlanes {

    const val MINIMO_SEMANAS = 3

    /**
     * Salidas candidatas de la cuenta de Trade Republic de la persona:
     * - inversiones cuya compra está sin asignar (ni plan ni ETF, y no asignada a mano), o
     * - salidas sin descripción ni contraparte de cualquier otra categoría (normalmente otros gastos), porque el
     *   categorizador solo marca como inversión las ejecuciones de un plan que ya existe (ver *Categorías* en docs/PLAN.md).
     * Nunca traspasos ni movimientos con la categoría puesta a mano en otra cosa.
     *
     * Los identificadores de las propuestas son deterministas, así que los dos móviles proponen el mismo plan.
     */
    fun proponer(
        persona: Persona,
        cuentas: Iterable<Cuenta>,
        movimientos: Iterable<Movimiento>,
        compras: Iterable<Compra>,
        planes: Iterable<Plan>,
    ): List<Plan> {
        val ids = ComprasAutomaticas.cuentasTradeRepublic(persona, cuentas).map { it.id }.toSet()
        val compraDe = compras.filter { it.persona == persona }.associateBy { it.movimientoId }
        val candidatas = movimientos.filter { it.cuentaId in ids && esCandidata(it, compraDe[it.id]) }
        val planesPersona = planes.filter { it.persona == persona }

        return candidatas
            .groupBy { -it.importe to it.fecha.dayOfWeek.value }
            .toSortedMap(compareBy<Pair<Dinero, Int>>({ it.first }, { it.second }))
            .flatMap { (clave, grupo) ->
                val (importe, diaSemana) = clave
                proponerGrupo(persona, importe, diaSemana, grupo.map { it.fecha }, planesPersona)
            }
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
     * Si cada semana hay varias salidas iguales (dos planes del mismo importe y día), se propone un plan por cada
     * una: el plan i-ésimo sale de las fechas con al menos i salidas. Los planes que ya existen con ese importe y
     * día de la semana, y no habían terminado antes de la racha, cuentan como ya propuestos.
     */
    private fun proponerGrupo(
        persona: Persona,
        importe: Dinero,
        diaSemana: Int,
        fechas: List<LocalDate>,
        planes: List<Plan>,
    ): List<Plan> {
        val porFecha = fechas.groupingBy { it }.eachCount()
        val maximo = porFecha.values.maxOrNull() ?: return emptyList()
        val propuestas = mutableListOf<Plan>()
        for (i in 1..maximo) {
            val racha = primeraRacha(porFecha.filterValues { it >= i }.keys.sorted()) ?: continue
            val existentes = planes.count {
                it.importe == importe && it.diaSemana == diaSemana && (it.fin == null || !it.fin.isBefore(racha.first()))
            }
            if (existentes >= i) continue
            propuestas += Plan(
                id = "detectado-${persona.id}-${importe.centimos}-$diaSemana-${racha.first()}-$i",
                persona = persona,
                isin = null,
                importe = importe,
                diaSemana = diaSemana,
                inicio = racha.first(),
                fin = null,
                origen = OrigenPlan.DETECTADO,
            )
        }
        return propuestas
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
