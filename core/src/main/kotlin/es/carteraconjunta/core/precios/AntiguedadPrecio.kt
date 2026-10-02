package es.carteraconjunta.core.precios

import java.time.Instant
import java.time.LocalDate

/** Aviso de precio antiguo, medido en días de negociación de Xetra (fines de semana y festivos no cuentan). */
object AntiguedadPrecio {

    /**
     * Cierres publicados después de [ultimaFecha] que aún no se tienen. Vale 0 si el precio está al
     * día; un lunes por la mañana, el precio del viernes está al día.
     */
    fun diasDeRetraso(ultimaFecha: LocalDate, ahora: Instant): Int =
        CalendarioXetra.contarDiasDeNegociacion(ultimaFecha, CalendarioXetra.ultimoCierreDisponible(ahora))

    /** true si el fondo no tiene precio o le faltan más de [maxDias] cierres. */
    fun esAntiguo(ultimaFecha: LocalDate?, ahora: Instant, maxDias: Int): Boolean {
        require(maxDias >= 0) { "maxDias no puede ser negativo" }
        return ultimaFecha == null || diasDeRetraso(ultimaFecha, ahora) > maxDias
    }
}
