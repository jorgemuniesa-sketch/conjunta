package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.precios.CalendarioXetra
import java.time.LocalDate

/**
 * Los planes que compran hoy y cuya compra aún no ha llegado (ver *Cuadrar con Trade Republic* en docs/PLAN.md). Un cuadre
 * o una partida de hoy ya cuentan las compras de hoy: si Trade Republic aún no ha ejecutado el plan, esa compra se
 * perdería. Por eso, si hay alguno, se pregunta si Trade Republic ya la muestra y, si no, se fecha el día anterior.
 */
object CompraDeHoy {

    /**
     * Los planes de día fijo de [persona] con ETF cuya ejecución cae [hoy] (su día o, si Xetra no abre ese día, el
     * primero en que abre) y que no tienen ninguna compra de hoy. [avisos] son las notificaciones de un plan ejecutado
     * que han llegado hoy y aún esperan su movimiento: cada una cuenta como una compra que ya ha llegado.
     */
    fun sinLlegar(persona: Persona, hoy: LocalDate, planes: List<Plan>, compras: List<Compra>, avisos: Int = 0): List<Plan> {
        val pendientes = planes.filter { p ->
            if (p.persona != persona || p.isin == null || !p.diaFijo) return@filter false
            val dia = hoy.minusDays(Math.floorMod(hoy.dayOfWeek.value - p.diaSemana, 7).toLong())
            p.activoEn(dia) && CalendarioXetra.siguienteOIgual(dia) == hoy &&
                compras.none { it.persona == persona && it.planId == p.id && it.fecha == hoy }
        }
        return pendientes.drop(avisos.coerceAtLeast(0))
    }
}
