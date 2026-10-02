package es.carteraconjunta.app.ui.graficos

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/** Textos cortos de los ejes y las leyendas de los gráficos, a la española y sin depender del idioma del móvil. */
object Formato {

    private val MESES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sept", "oct", "nov", "dic")
    private val MESES_LARGOS = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )
    private val DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

    /** Importe corto para un eje: `850 €`, `1,2 mil €`, `35 mil €`, `1,25 M€`. Redondea a la mitad hacia arriba. */
    fun compacto(d: Dinero): String {
        val signo = if (d.centimos < 0) "-" else ""
        val euros = BigDecimal.valueOf(Math.abs(d.centimos), 2)
        val texto = when {
            euros < MIL -> euros.setScale(0, RoundingMode.HALF_UP).let { if (it >= MIL) "1 mil €" else "${it.toPlainString()} €" }
            euros < DIEZ_MIL -> decimal(euros.divide(MIL), 1) + " mil €"
            euros < MILLON -> euros.divide(MIL).setScale(0, RoundingMode.HALF_UP).let {
                if (it >= MIL) "1 M€" else "${it.toPlainString()} mil €"
            }
            else -> decimal(euros.divide(MILLON), 2) + " M€"
        }
        return signo + texto
    }

    /** Tanto por ciento con un decimal siempre: `12,5 %`, `5,0 %`. */
    fun porcentaje(valor: BigDecimal): String = valor.setScale(1, RoundingMode.HALF_UP).toPlainString().replace('.', ',') + " %"

    /** `sept` para el eje de meses. */
    fun mesCorto(mes: YearMonth): String = MESES[mes.monthValue - 1]

    /** `septiembre de 2026`. */
    fun mesLargo(mes: YearMonth): String = MESES_LARGOS[mes.monthValue - 1] + " de " + mes.year

    /** `28 sept 2026`. */
    fun fecha(fecha: LocalDate): String = "${fecha.dayOfMonth} ${MESES[fecha.monthValue - 1]} ${fecha.year}"

    /** `28 sept` (sin año), para los ejes. */
    fun fechaCorta(fecha: LocalDate): String = "${fecha.dayOfMonth} ${MESES[fecha.monthValue - 1]}"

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

    private val MIL = BigDecimal(1000)
    private val DIEZ_MIL = BigDecimal(10_000)
    private val MILLON = BigDecimal(1_000_000)
}
