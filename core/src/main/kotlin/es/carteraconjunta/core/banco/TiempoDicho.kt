package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Fechas
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Cuándo pasó algo, dicho como lo diría una persona: «hace 35 minutos», «ayer a las 20:10», «el lunes a las 9:30».
 * En minúscula, para ir detrás de otra palabra («Leída hace 35 minutos»). Los días son los de Madrid.
 *
 * | Hace | Se dice |
 * | --- | --- |
 * | menos de un minuto (o un momento que aún no ha llegado, por un reloj desajustado) | ahora mismo |
 * | menos de una hora | hace 1 minuto, hace 35 minutos |
 * | menos de seis horas | hace 1 hora, hace 3 horas |
 * | más, pero hoy | hoy a las 8:15 |
 * | ayer | ayer a las 20:10 |
 * | anteayer | anteayer a las 20:10 |
 * | de tres a seis días | el lunes a las 9:30 |
 * | más, este año | el 12 de septiembre |
 * | otro año | el 12 de septiembre de 2025 |
 */
object TiempoDicho {

    private val MESES = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio",
        "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    private const val HORAS_CONTADAS = 6L

    fun hace(momento: Instant, ahora: Instant, zona: ZoneId = Fechas.MADRID): String {
        val pasado = Duration.between(momento, ahora)
        if (pasado.toMinutes() < 1) return "ahora mismo"
        if (pasado.toHours() < 1) return pasado.toMinutes().let { if (it == 1L) "hace 1 minuto" else "hace $it minutos" }
        if (pasado.toHours() < HORAS_CONTADAS) return pasado.toHours().let { if (it == 1L) "hace 1 hora" else "hace $it horas" }

        val entonces = momento.atZone(zona)
        val hoy = ahora.atZone(zona).toLocalDate()
        val dia = entonces.toLocalDate()
        return when (hoy.toEpochDay() - dia.toEpochDay()) {
            0L -> "hoy ${hora(entonces)}"
            1L -> "ayer ${hora(entonces)}"
            2L -> "anteayer ${hora(entonces)}"
            in 3L..6L -> "el ${Fechas.DIAS[dia.dayOfWeek.value - 1]} ${hora(entonces)}"
            else -> "el ${dia.dayOfMonth} de ${MESES[dia.monthValue - 1]}" + (if (dia.year == hoy.year) "" else " de ${dia.year}")
        }
    }

    /** `a las 20:10`, `a las 8:05`, `a la 1:30`. */
    private fun hora(t: ZonedDateTime): String =
        (if (t.hour == 1) "a la " else "a las ") + t.hour + ":" + t.minute.toString().padStart(2, '0')
}
