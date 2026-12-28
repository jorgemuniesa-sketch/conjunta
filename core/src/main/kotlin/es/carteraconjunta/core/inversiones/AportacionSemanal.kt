package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.suma
import java.time.LocalDate

/**
 * Lo que pone una persona en la cartera cada semana, para la calculadora de *Proyección* (docs/PLAN.md). Sale de los
 * datos, así que cambia sola cuando cambian las inversiones:
 *
 * 1. **Sus planes.** La suma de los que están en marcha o, si alguno empieza en los próximos [DIAS_POR_DELANTE] días, de
 *    los que lo estarán ese día: con unos planes que terminan el domingo y otros que empiezan el lunes, cuentan los nuevos.
 * 2. **Lo que viene invirtiendo.** Sin planes, la mediana de lo que ha salido a la cartera en cada una de las últimas
 *    [SEMANAS] semanas completas. La mediana, como en «lo habitual»: una compra suelta grande no es lo de cada semana.
 */
data class AportacionSemanal(val importe: Dinero, val de: Origen) {

    enum class Origen { PLANES, COMPRAS, NADA }

    companion object {
        const val DIAS_POR_DELANTE = 31L
        const val SEMANAS = 8

        /** Semanas que tiene un mes de media: 52 semanas entre 12 meses. */
        fun alMes(semanal: Dinero): Dinero =
            Dinero(Math.floorDiv(semanal.centimos * Proyeccion.SEMANAS_POR_ANO + MESES / 2, MESES))

        fun de(persona: Persona, planes: Iterable<Plan>, cuentas: Iterable<Cuenta>, movimientos: Iterable<Movimiento>, hoy: LocalDate): AportacionSemanal {
            val suyos = planes.filter { it.persona == persona }
            val dia = suyos.map { it.inicio }.filter { it.isAfter(hoy) && !it.isAfter(hoy.plusDays(DIAS_POR_DELANTE)) }.maxOrNull() ?: hoy
            val enMarcha = suyos.filter { it.activoEn(dia) }.map { it.importe }.suma()
            if (enMarcha.centimos > 0) return AportacionSemanal(enMarcha, Origen.PLANES)

            val esta = ComprasAutomaticas.lunesDe(hoy)
            val porSemana = ComprasAutomaticas.salidasDeInversion(persona, cuentas, movimientos)
                .groupBy({ ComprasAutomaticas.lunesDe(it.fecha) }, { -it.importe.centimos }).mapValues { it.value.sum() }
            val semanas = (1L..SEMANAS).map { porSemana[esta.minusWeeks(it)] ?: 0L }.sorted()
            val mediana = Math.floorDiv(semanas[SEMANAS / 2 - 1] + semanas[SEMANAS / 2], 2)
            return if (mediana > 0) AportacionSemanal(Dinero(mediana), Origen.COMPRAS) else AportacionSemanal(Dinero.CERO, Origen.NADA)
        }

        private const val MESES = 12L
    }
}
