package es.carteraconjunta.app.destacados

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Calendario
import es.carteraconjunta.core.analisis.TramoDeSaldo
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Qué dice la frase de arriba del calendario y la línea de «Próximos cargos»: si el saldo de la vista llega a la
 * próxima nómina y con cuánto, o el día en que se quedaría en negativo. Sin textos ni Compose: se prueba sin Android.
 */

/** Lo que se cuenta del saldo de una vista de hoy a la próxima nómina (o a los 60 días, si no hay nómina). */
internal sealed interface ResumenCalendario {
    /** Lo más bajo y su día. */
    val minimo: Dinero
    val diaMinimo: LocalDate

    /** Algo de lo previsto en el tramo es de importe aproximado. */
    val aproximado: Boolean

    /** Llega a la nómina de [nomina] con [conCuanto], sin bajar de cero. */
    data class Llega(
        val nomina: LocalDate,
        val conCuanto: Dinero,
        override val minimo: Dinero,
        override val diaMinimo: LocalDate,
        override val aproximado: Boolean,
    ) : ResumenCalendario {
        /** Lo más bajo es con lo que llega (o lo de hoy, si la nómina es hoy): no hace falta decirlo aparte. */
        val minimoAlLlegar: Boolean get() = minimo == conCuanto

        /**
         * Lo más bajo es con lo que llega, pero se alcanza antes del último día (el saldo se queda ahí): la fila «Lo más
         * bajo» lo dice con su día, y la frase dice desde cuándo no baja (decidido por el dueño el 25 de octubre de 2026).
         */
        val minimoDesdeAntes: Boolean get() = minimoAlLlegar && diaMinimo.isBefore(nomina.minusDays(1))
    }

    /** Antes de la nómina de [nomina] se quedaría en negativo: desde [primerDia] y como mucho [minimo]. */
    data class NoLlega(
        val nomina: LocalDate,
        val primerDia: LocalDate,
        override val minimo: Dinero,
        override val diaMinimo: LocalDate,
        override val aproximado: Boolean,
        /** El saldo leído de hoy. */
        val saldoHoy: Dinero,
    ) : ResumenCalendario {
        /** Ya está en negativo hoy. */
        val yaEnNegativo: Boolean get() = saldoHoy.esNegativo

        /** Días entre el primero en negativo y la nómina. */
        val diasAntes: Int get() = ChronoUnit.DAYS.between(primerDia, nomina).toInt()

        /** El primer día en negativo es también el más bajo: basta con decir uno. */
        val unSoloDia: Boolean get() = primerDia == diaMinimo
    }

    /** No hay nómina prevista en los próximos días: lo más bajo hasta [hasta], que no baja de cero. */
    data class SinNomina(
        val hasta: LocalDate,
        override val minimo: Dinero,
        override val diaMinimo: LocalDate,
        override val aproximado: Boolean,
    ) : ResumenCalendario

    /** Sin nómina prevista, y algún día se quedaría en negativo: desde [primerDia]. */
    data class SinNominaEnNegativo(
        val primerDia: LocalDate,
        override val minimo: Dinero,
        override val diaMinimo: LocalDate,
        override val aproximado: Boolean,
        /** El saldo leído de hoy. */
        val saldoHoy: Dinero,
    ) : ResumenCalendario {
        /** Ya está en negativo hoy. */
        val yaEnNegativo: Boolean get() = saldoHoy.esNegativo
    }

    val enNegativo: Boolean get() = this is NoLlega || this is SinNominaEnNegativo

    companion object {
        /** Lo que se cuenta de [calendario]; null si ninguna cuenta de la vista tiene saldo leído. */
        fun de(calendario: Calendario): ResumenCalendario? {
            val total = calendario.total ?: return null
            val nomina = calendario.nomina
            val tramo = calendario.hastaLaNomina
            if (nomina != null && tramo != null) return conNomina(nomina.fecha, tramo)
            val primero = total.primerDiaEnNegativo
            return if (primero != null) {
                SinNominaEnNegativo(primero, total.minimo, total.diaMinimo, total.aproximado, total.inicial)
            } else {
                SinNomina(total.hasta, total.minimo, total.diaMinimo, total.aproximado)
            }
        }

        private fun conNomina(nomina: LocalDate, tramo: TramoDeSaldo): ResumenCalendario {
            val primero = tramo.primerDiaEnNegativo
            return if (primero != null) {
                NoLlega(nomina, primero, tramo.minimo, tramo.diaMinimo, tramo.aproximado, tramo.inicial)
            } else {
                Llega(nomina, tramo.final, tramo.minimo, tramo.diaMinimo, tramo.aproximado)
            }
        }
    }
}

/**
 * Las filas bajo la cifra grande de la tarjeta del saldo previsto (decidido por el dueño el 25 de octubre de 2026): el
 * saldo de hoy ([hoy], el leído del banco), siempre; y lo más bajo ([minimo] y su [diaMinimo]) si cae un día distinto
 * del último del tramo, que es el de la cifra grande (el día antes de la nómina o el último de los 60). El tramo es el
 * de la cifra grande: hasta la nómina si la hay, y si no, el calendario entero. Si lo más bajo es hoy y es el mismo
 * saldo de hoy, la fila «Hoy» ya lo dice: no se repite.
 */
internal data class FilasDelSaldo(val hoy: Dinero, val minimo: Dinero?, val diaMinimo: LocalDate?) {
    companion object {
        /** Las filas de [calendario]; null si ninguna cuenta de la vista tiene saldo leído. */
        fun de(calendario: Calendario): FilasDelSaldo? {
            val tramo = calendario.hastaLaNomina ?: calendario.total ?: return null
            // Con la nómina hoy el tramo no tiene días: no hay más bajo que el de hoy.
            val conDias = !tramo.hasta.isBefore(tramo.desde)
            val yaDicho = tramo.diaMinimo == tramo.desde && tramo.minimo == tramo.inicial
            return if (conDias && tramo.diaMinimo != tramo.hasta && !yaDicho) {
                FilasDelSaldo(tramo.inicial, tramo.minimo, tramo.diaMinimo)
            } else {
                FilasDelSaldo(tramo.inicial, null, null)
            }
        }
    }
}

/** Cifras cortas para las casillas del calendario. */
internal object CifraDeDia {

    private val MIL = BigDecimal(1_000)
    private val DIEZ_MIL = BigDecimal(10_000)

    /**
     * Lo que cambia el saldo un día, en euros sin céntimos y con su signo, para que quepa en una casilla: `+2.240`,
     * `-890`, `-12 mil`. Lo que no llega a medio euro, `0`.
     */
    fun corta(importe: Dinero): String {
        val euros = BigDecimal.valueOf(Math.abs(importe.centimos), 2).setScale(0, RoundingMode.HALF_UP)
        if (euros.signum() == 0) return "0"
        val signo = if (importe.esNegativo) "-" else "+"
        val cuerpo = if (euros >= DIEZ_MIL) {
            euros.divide(MIL, 0, RoundingMode.HALF_UP).toPlainString() + " mil"
        } else {
            euros.toLong().toString().reversed().chunked(3).joinToString(".").reversed()
        }
        return signo + cuerpo
    }
}
