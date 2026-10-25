package es.carteraconjunta.core.precios

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.ZoneId

/**
 * Días de negociación de Xetra según el calendario oficial de Deutsche Börse: de lunes a viernes
 * salvo Año Nuevo, Viernes Santo, Lunes de Pascua, 1 de mayo, 24, 25, 26 y 31 de diciembre.
 * Ascensión, Lunes de Pentecostés y el 3 de octubre son días normales de negociación.
 */
object CalendarioXetra {

    /** Hora de Fráncfort; coincide con la de Madrid durante todo el año. */
    val ZONA: ZoneId = ZoneId.of("Europe/Berlin")

    /**
     * Desde esta hora se da por publicado el cierre del día. Xetra cierra a las 17:30 y la subasta
     * de cierre termina hacia las 17:35; se deja margen para que EODHD lo publique.
     */
    val CIERRE_DISPONIBLE: LocalTime = LocalTime.of(18, 0)

    /** Domingo de Pascua (calendario gregoriano, algoritmo anónimo de Meeus/Jones/Butcher). */
    fun domingoDePascua(anio: Int): LocalDate {
        val a = anio % 19
        val b = anio / 100
        val c = anio % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val mes = (h + l - 7 * m + 114) / 31
        val dia = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(anio, mes, dia)
    }

    /** Festivos de Xetra de ese año que caen entre lunes y viernes. */
    fun festivos(anio: Int): Set<LocalDate> {
        val pascua = domingoDePascua(anio)
        return listOf(
            LocalDate.of(anio, Month.JANUARY, 1),
            pascua.minusDays(2),
            pascua.plusDays(1),
            LocalDate.of(anio, Month.MAY, 1),
            LocalDate.of(anio, Month.DECEMBER, 24),
            LocalDate.of(anio, Month.DECEMBER, 25),
            LocalDate.of(anio, Month.DECEMBER, 26),
            LocalDate.of(anio, Month.DECEMBER, 31),
        ).filterNot { esFinDeSemana(it) }.toSortedSet()
    }

    fun esDiaDeNegociacion(fecha: LocalDate): Boolean = !esFinDeSemana(fecha) && fecha !in festivos(fecha.year)

    /** Días de negociación entre las dos fechas, ambas incluidas y en orden. */
    fun diasDeNegociacion(desde: LocalDate, hasta: LocalDate): List<LocalDate> {
        if (hasta.isBefore(desde)) return emptyList()
        val festivosPorAnio = (desde.year..hasta.year).associateWith { festivos(it) }
        return generateSequence(desde) { it.plusDays(1) }
            .takeWhile { !it.isAfter(hasta) }
            .filter { !esFinDeSemana(it) && it !in festivosPorAnio.getValue(it.year) }
            .toList()
    }

    /** Número de días de negociación posteriores a [despues] hasta [hasta] incluido. */
    fun contarDiasDeNegociacion(despues: LocalDate, hasta: LocalDate): Int =
        diasDeNegociacion(despues.plusDays(1), hasta).size

    /** Último día de negociación igual o anterior a [fecha]. */
    fun anteriorOIgual(fecha: LocalDate): LocalDate {
        var dia = fecha
        while (!esDiaDeNegociacion(dia)) dia = dia.minusDays(1)
        return dia
    }

    /** Primer día de negociación igual o posterior a [fecha]. */
    fun siguienteOIgual(fecha: LocalDate): LocalDate = if (esDiaDeNegociacion(fecha)) fecha else siguiente(fecha)

    /** Primer día de negociación posterior a [fecha]. */
    fun siguiente(fecha: LocalDate): LocalDate {
        var dia = fecha.plusDays(1)
        while (!esDiaDeNegociacion(dia)) dia = dia.plusDays(1)
        return dia
    }

    /**
     * Último día de negociación cuyo cierre ya debería estar publicado en [ahora]: hoy si es día de
     * negociación y ya han pasado las [CIERRE_DISPONIBLE]; si no, el día de negociación anterior.
     */
    fun ultimoCierreDisponible(ahora: Instant): LocalDate {
        val local = ahora.atZone(ZONA)
        val hoy = local.toLocalDate()
        return if (esDiaDeNegociacion(hoy) && !local.toLocalTime().isBefore(CIERRE_DISPONIBLE)) hoy
        else anteriorOIgual(hoy.minusDays(1))
    }

    private fun esFinDeSemana(fecha: LocalDate) =
        fecha.dayOfWeek == DayOfWeek.SATURDAY || fecha.dayOfWeek == DayOfWeek.SUNDAY
}
