package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Compra
import java.time.LocalDate

/**
 * Las aportaciones que se marcan en la línea de evolución de la cartera: cuánto se metió en ETF en cada punto del
 * gráfico, para distinguir la subida que es dinero nuevo de la que es mercado.
 *
 * Cuentan todas las compras ([Compra]): las de los planes, las sueltas y las que no tienen ETF todavía. El CSV de Trade
 * Republic no añade compras propias: corrige las participaciones de las mismas salidas de efectivo, que ya están aquí.
 */
object Aportaciones {

    /**
     * Lo aportado en cada uno de los días [fechas] (ordenados de más antiguo a más reciente, sin repetir): las compras
     * de ese día más las de los días de antes que no tienen punto, desde el punto anterior. Así lo que se marca en un
     * punto es lo que explica la subida desde el anterior, aunque falte la foto de algún día. En el primer punto, solo
     * las de su día: lo de antes no se ve subir en el gráfico. Las compras posteriores al último punto no cuentan.
     */
    fun porPunto(fechas: List<LocalDate>, compras: Iterable<Compra>): List<Dinero> {
        if (fechas.isEmpty()) return emptyList()
        val centimos = LongArray(fechas.size)
        for (compra in compras) {
            if (compra.importe.centimos <= 0) continue
            val i = indiceDe(fechas, compra.fecha) ?: continue
            centimos[i] = Math.addExact(centimos[i], compra.importe.centimos)
        }
        return centimos.map(::Dinero)
    }

    /** El primer punto en o después de [fecha]; el primero solo recoge su propio día. null si no cae en ninguno. */
    private fun indiceDe(fechas: List<LocalDate>, fecha: LocalDate): Int? {
        if (fecha.isBefore(fechas.first()) || fecha.isAfter(fechas.last())) return null
        var bajo = 0
        var alto = fechas.lastIndex
        while (bajo < alto) {
            val medio = (bajo + alto) / 2
            if (fechas[medio].isBefore(fecha)) bajo = medio + 1 else alto = medio
        }
        return bajo
    }
}
