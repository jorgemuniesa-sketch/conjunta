package es.carteraconjunta.core.banco

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Cuándo pasó algo, dicho como lo diría una persona. Las horas de la prueba son de Madrid. */
class TiempoDichoTest {

    private val madrid = ZoneId.of("Europe/Madrid")

    private fun madrid(texto: String): Instant = LocalDateTime.parse(texto).atZone(madrid).toInstant()

    /** Sábado 3 de octubre de 2026, a las 9:00. */
    private val ahora = madrid("2026-10-03T09:00:00")

    private fun hace(texto: String, respectoA: Instant = ahora) = TiempoDicho.hace(madrid(texto), respectoA)

    @Test
    fun loRecienPasadoEsAhoraMismo() {
        assertEquals("ahora mismo", hace("2026-10-03T09:00:00"))
        assertEquals("ahora mismo", hace("2026-10-03T08:59:01"))
        // Un reloj desajustado puede dar una hora que aún no ha llegado.
        assertEquals("ahora mismo", hace("2026-10-03T09:04:00"))
    }

    @Test
    fun menosDeUnaHoraSeCuentaEnMinutos() {
        assertEquals("hace 1 minuto", hace("2026-10-03T08:59:00"))
        assertEquals("hace 1 minuto", hace("2026-10-03T08:58:01"))
        assertEquals("hace 35 minutos", hace("2026-10-03T08:25:00"))
        assertEquals("hace 59 minutos", hace("2026-10-03T08:00:01"))
    }

    @Test
    fun menosDeSeisHorasSeCuentaEnHoras() {
        assertEquals("hace 1 hora", hace("2026-10-03T08:00:00"))
        assertEquals("hace 1 hora", hace("2026-10-03T07:00:01"))
        assertEquals("hace 3 horas", hace("2026-10-03T05:30:00"))
        assertEquals("hace 5 horas", hace("2026-10-03T03:00:01"))
        // Aunque sea de ayer: pasada la medianoche, lo de hace un rato sigue siendo «hace un rato».
        assertEquals("hace 2 horas", hace("2026-10-02T23:10:00", respectoA = madrid("2026-10-03T01:30:00")))
        assertEquals("hace 20 minutos", hace("2026-10-02T23:50:00", respectoA = madrid("2026-10-03T00:10:00")))
    }

    @Test
    fun masDeSeisHorasSeDiceElDiaYLaHora() {
        assertEquals("hoy a las 8:15", hace("2026-10-03T08:15:00", respectoA = madrid("2026-10-03T18:00:00")))
        assertEquals("ayer a las 20:10", hace("2026-10-02T20:10:00"))
        assertEquals("ayer a las 0:05", hace("2026-10-02T00:05:00"))
        assertEquals("anteayer a las 13:00", hace("2026-10-01T13:00:00"))
        assertEquals("hoy a las 3:00", hace("2026-10-03T03:00:00"))
    }

    @Test
    fun laUnaVaEnSingular() {
        assertEquals("ayer a la 1:30", hace("2026-10-02T01:30:00"))
        assertEquals("hoy a la 1:05", hace("2026-10-03T01:05:00"))
        assertEquals("ayer a las 13:30", hace("2026-10-02T13:30:00"))
    }

    @Test
    fun deTresASeisDiasSeDiceElDiaDeLaSemana() {
        assertEquals("el miércoles a las 9:30", hace("2026-09-30T09:30:00"))
        assertEquals("el lunes a las 23:59", hace("2026-09-28T23:59:00"))
        assertEquals("el domingo a las 7:00", hace("2026-09-27T07:00:00"))
    }

    @Test
    fun masDeUnaSemanaSeDiceLaFecha() {
        // Hace siete días ya sería «el sábado», que se confunde con hoy: se da la fecha.
        assertEquals("el 26 de septiembre", hace("2026-09-26T09:30:00"))
        assertEquals("el 1 de enero", hace("2026-01-01T12:00:00"))
        assertEquals("el 31 de diciembre de 2025", hace("2025-12-31T12:00:00"))
        assertEquals("el 28 de diciembre de 2026", hace("2026-12-28T12:00:00", respectoA = madrid("2027-01-05T10:00:00")))
    }

    @Test
    fun elDiaEsElDeMadridAunqueElMovilEsteEnOtraZona() {
        // Las 23:30 del día 2 en Madrid son ya el día 3 en Tokio y aún el día 2 en UTC: cuenta Madrid.
        val lectura = madrid("2026-10-02T23:30:00")
        assertEquals("ayer a las 23:30", TiempoDicho.hace(lectura, ahora))
        assertEquals("hoy a las 6:30", TiempoDicho.hace(lectura, ahora, ZoneId.of("Asia/Tokyo")))
    }

    @Test
    fun elCambioDeHoraNoDescuadraElDia() {
        // La noche del 24 al 25 de octubre de 2026 se atrasa la hora en Madrid.
        assertEquals("ayer a las 22:00", hace("2026-10-24T22:00:00", respectoA = madrid("2026-10-25T12:00:00")))
        assertEquals("hace 5 horas", hace("2026-10-25T00:30:00", respectoA = madrid("2026-10-25T04:30:00")))
    }
}
