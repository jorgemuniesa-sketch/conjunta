package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import java.time.YearMonth

/**
 * Lo que ha entrado y lo que ha salido de una cuenta en un mes, las dos cifras en positivo.
 *
 * Es el extracto de la cuenta, no el gasto de la casa: cuenta **todo** lo que se mueve en ella, también los traspasos
 * entre cuentas vuestras y lo que sale a invertir, que en *Totales* no son ni ingreso ni gasto. Así [diferencia] es
 * justo lo que ha cambiado el saldo de la cuenta en el mes.
 */
data class EntradasYSalidas(val entradas: Dinero, val salidas: Dinero) {
    val diferencia: Dinero get() = entradas - salidas

    companion object {
        /** [movimientos] son los de la cuenta, sin los borrados; los de otros meses no cuentan. */
        fun delMes(movimientos: List<Movimiento>, mes: YearMonth): EntradasYSalidas {
            var entradas = 0L
            var salidas = 0L
            for (m in movimientos) {
                if (YearMonth.from(m.fecha) != mes) continue
                val c = m.importe.centimos
                if (c > 0) entradas = Math.addExact(entradas, c) else salidas = Math.subtractExact(salidas, c)
            }
            return EntradasYSalidas(Dinero(entradas), Dinero(salidas))
        }
    }
}
