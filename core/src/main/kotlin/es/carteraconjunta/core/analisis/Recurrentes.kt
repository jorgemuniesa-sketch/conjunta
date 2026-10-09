package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Gasto que se repite cada mes (suscripciones, recibos, cuotas). */
data class GastoRecurrente(
    val nombre: String,
    /** Clave de [Comercios.clave] con la que se agrupó. */
    val clave: String,
    val cuentaId: String,
    val categoria: Categoria?,
    /** Último importe cobrado, en positivo. */
    val importe: Dinero,
    /** Días típicos entre cobros (la mediana). */
    val cadaDias: Int,
    val cobros: Int,
    val primerCobro: LocalDate,
    val ultimoCobro: LocalDate,
    /** Siguiente cobro esperado, hoy o después: el mismo día del mes siguiente al último. */
    val proximoCobro: LocalDate,
) {
    /** El último importe por doce. */
    val costeAnual: Dinero get() = Dinero(Math.multiplyExact(importe.centimos, 12L))
}

/**
 * Detección de gastos recurrentes: misma cuenta y mismo comercio (ver [Comercios.clave]), importes a menos de un
 * 10 % de su mediana, cobros cada unos 30 días y en al menos [MESES_MINIMOS] meses distintos. Solo se dan los que
 * siguen vivos: el último cobro no tiene más de [DIAS_VIVO] días.
 */
object Recurrentes {

    const val MESES_MINIMOS = 3
    const val DIAS_VIVO = 45L

    /** La mediana de días entre cobros tiene que caer aquí para que el gasto sea mensual. */
    private val MENSUAL = 25..35

    /** Un hueco suelto (un mes sin cobro, un cobro adelantado) se tolera mientras sean pocos. */
    private val HUECO_ACEPTABLE = 20..40
    private const val HUECOS_BUENOS_MINIMO_POR_DIEZ = 7

    /** [gastos] son ya los gastos de la vista (ver [Analisis.esGasto]). */
    fun detectar(gastos: List<Movimiento>, hoy: LocalDate): List<GastoRecurrente> = detectar(gastos, hoy, vivas = true)

    /**
     * Como [detectar]; con [vivas] a false da también las series que ya no siguen vivas a [hoy] (las que «parecen
     * canceladas» en los recibos, ver [Recibos]).
     */
    internal fun detectar(gastos: List<Movimiento>, hoy: LocalDate, vivas: Boolean): List<GastoRecurrente> =
        gastos.asSequence()
            .filter { !it.fecha.isAfter(hoy) }
            .groupBy { it.cuentaId to Comercios.clave(Comercios.texto(it)) }
            .filterKeys { it.second.isNotEmpty() }
            .flatMap { (clave, grupo) -> porImporte(grupo).mapNotNull { serie(clave.first, clave.second, it, hoy, vivas) } }
            .sortedWith(compareByDescending<GastoRecurrente> { it.costeAnual }.thenBy { it.nombre })

    /**
     * Separa un grupo en series de importe parecido: ordenados por importe, cada serie empieza en el más barato
     * que queda y recoge los que no pasan de un 20 % más; luego se queda con los que están a un 10 % de su mediana.
     */
    internal fun porImporte(grupo: List<Movimiento>): List<List<Movimiento>> {
        val ordenados = grupo.sortedBy { -it.importe.centimos }
        val series = mutableListOf<List<Movimiento>>()
        var i = 0
        while (i < ordenados.size) {
            val base = -ordenados[i].importe.centimos
            var j = i
            while (j < ordenados.size && (-ordenados[j].importe.centimos) * 10 <= base * 12) j++
            val serie = ordenados.subList(i, j)
            val mediana = mediana(serie.map { -it.importe.centimos })
            series += serie.filter { Math.abs(-it.importe.centimos - mediana) * 10 <= mediana }
            i = j
        }
        return series
    }

    private fun serie(cuentaId: String, clave: String, serie: List<Movimiento>, hoy: LocalDate, vivas: Boolean): GastoRecurrente? {
        if (serie.map { YearMonth.from(it.fecha) }.distinct().size < MESES_MINIMOS) return null
        val porFecha = serie.sortedWith(compareBy<Movimiento> { it.fecha }.thenBy { it.id })
        val huecos = porFecha.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.fecha, b.fecha) }
        val cadaDias = mediana(huecos).toInt()
        if (cadaDias !in MENSUAL) return null
        if (huecos.count { it in HUECO_ACEPTABLE.first..HUECO_ACEPTABLE.last } * 10 < huecos.size * HUECOS_BUENOS_MINIMO_POR_DIEZ) {
            return null
        }
        val ultimo = porFecha.last()
        if (vivas && ChronoUnit.DAYS.between(ultimo.fecha, hoy) > DIAS_VIVO) return null
        return GastoRecurrente(
            nombre = Comercios.masRepetido(porFecha.map(Comercios::texto)) ?: clave,
            clave = clave,
            cuentaId = cuentaId,
            categoria = Comercios.masRepetido(porFecha.mapNotNull { it.categoria }),
            importe = -ultimo.importe,
            cadaDias = cadaDias,
            cobros = porFecha.size,
            primerCobro = porFecha.first().fecha,
            ultimoCobro = ultimo.fecha,
            proximoCobro = proximo(ultimo.fecha, hoy),
        )
    }

    /** El mismo día del mes (o el último del mes si no lo tiene) en el primer mes, tras [ultimo], que no ha pasado. */
    internal fun proximo(ultimo: LocalDate, hoy: LocalDate): LocalDate {
        var meses = 1L
        while (ultimo.plusMonths(meses).isBefore(hoy)) meses++
        return ultimo.plusMonths(meses)
    }

    /** Mediana de una lista no vacía; con un número par de valores, la de abajo. */
    private fun mediana(valores: List<Long>): Long = valores.sorted()[(valores.size - 1) / 2]
}
