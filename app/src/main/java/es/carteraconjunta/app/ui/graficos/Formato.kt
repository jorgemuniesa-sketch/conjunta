package es.carteraconjunta.app.ui.graficos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Fechas
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/** Textos cortos de los ejes y las leyendas de los gráficos, a la española y sin depender del idioma del móvil. */
object Formato {

    private val MESES = Fechas.MESES_CORTOS
    private val MESES_LARGOS = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

    /**
     * Importe corto para un eje: `850 €`, `1,2 mil €`, `42,5 mil €`, `1,25 M€`. Redondea a la mitad hacia arriba. Entre
     * la cifra, el «mil» y el euro van espacios que no se parten ([Dinero.ESPACIO_FIJO]).
     */
    fun compacto(d: Dinero): String {
        val signo = if (d.centimos < 0) "-" else ""
        val euros = BigDecimal.valueOf(Math.abs(d.centimos), 2)
        val texto = when {
            euros < MIL -> euros.setScale(0, RoundingMode.HALF_UP).let { if (it >= MIL) "1${MIL_EUROS}" else it.toPlainString() + EUROS }
            euros < MILLON -> euros.divide(MIL).setScale(1, RoundingMode.HALF_UP).let {
                if (it >= MIL) "1$MILLONES" else decimal(it, 1) + MIL_EUROS
            }
            else -> decimal(euros.divide(MILLON), 2) + MILLONES
        }
        return signo + texto
    }

    /**
     * Las marcas de un eje ([Escala.marcas], en céntimos): cortas ([compacto]) si así se distinguen; si no (un eje
     * estrecho, de 4.500 € a 4.600 €, daría «4,5 mil €» tres veces), en euros enteros con sus puntos: `4.525 €`.
     */
    fun eje(marcas: List<Long>): List<String> {
        val cortas = marcas.map { compacto(Dinero(it)) }
        if (cortas.toSet().size == cortas.size) return cortas
        return marcas.map { centimos ->
            val euros = BigDecimal.valueOf(centimos, 2).setScale(0, RoundingMode.HALF_UP)
            val cifras = euros.abs().toPlainString().reversed().chunked(3).joinToString(".").reversed()
            (if (euros.signum() < 0) "-" else "") + cifras + EUROS
        }
    }

    /** Tanto por ciento con un decimal siempre: `12,5 %`, `5,0 %`, con un espacio que no se parte delante del `%`. */
    fun porcentaje(valor: BigDecimal): String = valor.setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + POR_CIENTO

    /** `sept` para el eje de meses. */
    fun mesCorto(mes: YearMonth): String = MESES[mes.monthValue - 1]

    /** `septiembre de 2026`. */
    fun mesLargo(mes: YearMonth): String = MESES_LARGOS[mes.monthValue - 1] + " de " + mes.year

    /** `28 sept 2026`: una fecha como se ve en toda la app ([Fechas.corta]). */
    fun fecha(fecha: LocalDate): String = Fechas.corta(fecha)

    /** `28 sept` si es de este año y `28 sept 2025` si no, para decir cuándo pasó o pasará algo. */
    fun fecha(fecha: LocalDate, hoy: LocalDate): String = Fechas.corta(fecha, hoy)

    /** `28 sept` (sin año), para los ejes y las etiquetas de un periodo que ya dice el año. */
    fun fechaCorta(fecha: LocalDate): String = Fechas.sinAno(fecha)

    /**
     * Las fechas de los dos extremos de un periodo (el eje de un gráfico, un «del … al …»): sin año si los dos son del
     * mismo año (`24 jul` y `24 oct`), y con él en los dos si el periodo cruza de año (`24 oct 2025` y `24 oct 2026`).
     */
    fun extremos(desde: LocalDate, hasta: LocalDate): Pair<String, String> =
        if (desde.year == hasta.year) fechaCorta(desde) to fechaCorta(hasta) else fecha(desde) to fecha(hasta)

    /** `Lunes, 28 de septiembre` para agrupar movimientos por día. */
    fun dia(fecha: LocalDate): String =
        DIAS[fecha.dayOfWeek.value - 1].replaceFirstChar { it.uppercaseChar() } +
            ", ${fecha.dayOfMonth} de ${MESES_LARGOS[fecha.monthValue - 1]}"

    /** Con [decimales] como mucho, sin ceros de sobra y con coma: `1,2`, `3`, `1,25`. */
    private fun decimal(valor: BigDecimal, decimales: Int): String {
        val redondeado = valor.setScale(decimales, RoundingMode.HALF_UP).stripTrailingZeros()
        val plano = if (redondeado.scale() < 0) redondeado.setScale(0).toPlainString() else redondeado.toPlainString()
        return plano.replace('.', ',')
    }

    /** El espacio que no se parte entre una cifra y su unidad. */
    const val ESPACIO = Dinero.ESPACIO_FIJO
    const val EUROS = "\u00A0€"
    const val POR_CIENTO = "\u00A0%"
    private const val MIL_EUROS = "\u00A0mil\u00A0€"
    private const val MILLONES = "\u00A0M€"

    private val MIL = BigDecimal(1000)
    private val MILLON = BigDecimal(1_000_000)
}
