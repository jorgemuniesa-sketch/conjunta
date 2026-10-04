package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import java.time.YearMonth

/**
 * Cifras de un mes en una vista. Todos los importes van en positivo: [gastos] es lo que salió, no un
 * número negativo.
 */
data class TotalesMes(
    val mes: YearMonth,
    /** Entradas que no son traspasos ni vuelven de la cartera. */
    val ingresos: Dinero,
    /** Salidas que no son traspasos ni inversión. */
    val gastos: Dinero,
    /** Lo que ha pasado del efectivo a la cartera: las salidas de inversión. No es un gasto y va aparte. */
    val invertido: Dinero,
    /** Desglose de [ingresos], en el orden de [Categoria]. */
    val ingresosPorCategoria: Map<Categoria, Dinero>,
    /** Desglose de [gastos], en el orden de [Categoria]. */
    val gastosPorCategoria: Map<Categoria, Dinero>,
) {
    val ahorro: Dinero get() = ingresos - gastos
}

/** *Totales* de docs/PLAN.md, por vista y por mes. Sin efectos secundarios. */
object Totales {

    /**
     * Dinero que cambia de sitio sin dejar de ser vuestro: un traspaso entre vuestras cuentas, o lo que pasa del
     * efectivo a la cartera (una inversión) o vuelve de ella. No es un gasto ni un ingreso.
     */
    fun cambiaDeSitio(m: Movimiento): Boolean = m.categoria == Categoria.TRASPASO || m.categoria == Categoria.INVERSION

    /** Movimientos de las cuentas que entran en la vista; los de cuentas desconocidas no cuentan. */
    fun deLaVista(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista): List<Movimiento> {
        val incluidas = cuentas.filter { vista.incluye(it.titular) }.map { it.id }.toSet()
        return movimientos.filter { it.cuentaId in incluidas }
    }

    fun delMes(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista, mes: YearMonth): TotalesMes =
        calcular(mes, deLaVista(movimientos, cuentas, vista).filter { YearMonth.from(it.fecha) == mes })

    /** Un [TotalesMes] por cada mes con movimientos en la vista, del más antiguo al más reciente. */
    fun porMes(movimientos: List<Movimiento>, cuentas: List<Cuenta>, vista: Vista): List<TotalesMes> =
        deLaVista(movimientos, cuentas, vista)
            .groupBy { YearMonth.from(it.fecha) }
            .toSortedMap()
            .map { (mes, delMes) -> calcular(mes, delMes) }

    /**
     * Valor de la cartera de la vista más el saldo de sus cuentas. [valorCartera] lo calcula quien
     * valora la cartera para esa vista (en la conjunta no hay cartera y vale cero). Una cuenta sin
     * saldo leído cuenta como cero.
     */
    fun patrimonio(cuentas: List<Cuenta>, vista: Vista, valorCartera: Dinero): Dinero =
        valorCartera + cuentas.filter { vista.incluye(it.titular) }.mapNotNull { it.saldo }.suma()

    private fun calcular(mes: YearMonth, movimientos: List<Movimiento>): TotalesMes {
        val ingresos = HashMap<Categoria, Dinero>()
        val gastos = HashMap<Categoria, Dinero>()
        var invertido = Dinero.CERO
        for (m in movimientos) {
            when {
                m.categoria == Categoria.TRASPASO -> Unit
                // La inversión pasa del efectivo a la cartera: no es un gasto. Y lo que vuelve de la cartera (una
                // venta marcada como inversión) no es un ingreso ni resta de lo invertido.
                m.categoria == Categoria.INVERSION -> if (m.importe.centimos < 0) invertido -= m.importe
                m.importe.centimos > 0 -> ingresos.sumar(m.categoria ?: Categoria.OTROS_INGRESOS, m.importe)
                m.importe.centimos < 0 -> gastos.sumar(m.categoria ?: Categoria.OTROS_GASTOS, -m.importe)
            }
        }
        return TotalesMes(
            mes = mes,
            ingresos = ingresos.values.suma(),
            gastos = gastos.values.suma(),
            invertido = invertido,
            ingresosPorCategoria = ingresos.enOrden(),
            gastosPorCategoria = gastos.enOrden(),
        )
    }

    private fun HashMap<Categoria, Dinero>.sumar(categoria: Categoria, importe: Dinero) {
        this[categoria] = (this[categoria] ?: Dinero.CERO) + importe
    }

    private fun Map<Categoria, Dinero>.enOrden(): Map<Categoria, Dinero> =
        entries.sortedBy { it.key.ordinal }.associate { it.key to it.value }
}
