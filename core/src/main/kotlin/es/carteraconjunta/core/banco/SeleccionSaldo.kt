package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/**
 * Elige un saldo entre los que da el banco (`balance_type`, ISO 20022). Cada banco da solo algunos;
 * según la FAQ de Enable Banking los más comunes son `CLBD`, `ITAV` y `XPCD`.
 *
 * Como la app solo guarda movimientos contabilizados, se prefieren los saldos contables:
 * `ITBD` (contable del día) y `CLBD` (contable al cierre). Después `XPCD` (esperado, con pendientes) y
 * `CLAV`; `ITAV` va detrás porque algunos bancos suman ahí el descubierto disponible. El resto, al final.
 */
object SeleccionSaldo {
    val PREFERENCIA = listOf("ITBD", "CLBD", "XPCD", "CLAV", "ITAV", "OPBD", "PRCD", "VALU", "OPAV", "FWAV", "INFO", "OTHR")

    private val MADRID: ZoneId = ZoneId.of("Europe/Madrid")

    /** null si no hay ninguno utilizable. Si se da [moneda], solo valen los saldos en esa moneda. */
    internal fun elegir(saldos: List<SaldoJson>, moneda: String? = null): SaldoCuenta? {
        val validos = saldos.mapNotNull { s -> convertir(s)?.takeIf { moneda == null || it.moneda == null || it.moneda.equals(moneda, true) } }
        if (validos.isEmpty()) return null
        fun rango(tipo: String) = PREFERENCIA.indexOf(tipo).let { if (it < 0) PREFERENCIA.size else it }
        val mejor = validos.minOf { rango(it.tipo) }
        // Si el banco da varios del mismo tipo, el más reciente.
        return validos.filter { rango(it.tipo) == mejor }.maxWith(compareBy(nullsFirst()) { it.fecha })
    }

    private fun convertir(s: SaldoJson): SaldoCuenta? {
        val importe = try {
            Dinero.deEuros(BigDecimal(s.balanceAmount.amount.trim()))
        } catch (e: NumberFormatException) {
            return null
        }
        return SaldoCuenta(importe, s.balanceAmount.currency, s.balanceType, fecha(s))
    }

    private fun fecha(s: SaldoJson): LocalDate? {
        s.referenceDate?.let { texto ->
            try {
                return LocalDate.parse(texto.trim().take(10))
            } catch (e: DateTimeParseException) {
                // Se prueba con la otra fecha.
            }
        }
        return s.lastChangeDateTime?.let { texto ->
            try {
                OffsetDateTime.parse(texto.trim()).atZoneSameInstant(MADRID).toLocalDate()
            } catch (e: DateTimeParseException) {
                null
            }
        }
    }
}
