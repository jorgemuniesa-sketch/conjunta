package es.carteraconjunta.core.precios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarioXetraTest {

    private fun d(texto: String) = LocalDate.parse(texto)

    private fun madrid(texto: String): Instant =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZoneId.of("Europe/Madrid")).toInstant()

    @Test
    fun domingoDePascua() {
        assertEquals(d("2008-03-23"), CalendarioXetra.domingoDePascua(2008))
        assertEquals(d("2019-04-21"), CalendarioXetra.domingoDePascua(2019))
        assertEquals(d("2024-03-31"), CalendarioXetra.domingoDePascua(2024))
        assertEquals(d("2025-04-20"), CalendarioXetra.domingoDePascua(2025))
        assertEquals(d("2026-04-05"), CalendarioXetra.domingoDePascua(2026))
        assertEquals(d("2027-03-28"), CalendarioXetra.domingoDePascua(2027))
        assertEquals(d("2038-04-25"), CalendarioXetra.domingoDePascua(2038))
    }

    @Test
    fun festivos2025() {
        assertEquals(
            listOf("2025-01-01", "2025-04-18", "2025-04-21", "2025-05-01", "2025-12-24", "2025-12-25", "2025-12-26", "2025-12-31")
                .map(::d).toSet(),
            CalendarioXetra.festivos(2025),
        )
    }

    @Test
    fun festivos2026SegunDeutscheBoerse() {
        // El 26 de diciembre de 2026 cae en sábado.
        assertEquals(
            listOf("2026-01-01", "2026-04-03", "2026-04-06", "2026-05-01", "2026-12-24", "2026-12-25", "2026-12-31")
                .map(::d).toSet(),
            CalendarioXetra.festivos(2026),
        )
    }

    @Test
    fun festivos2027SegunDeutscheBoerse() {
        // El 1 de mayo y el 25 y 26 de diciembre de 2027 caen en fin de semana.
        assertEquals(
            listOf("2027-01-01", "2027-03-26", "2027-03-29", "2027-12-24", "2027-12-31").map(::d).toSet(),
            CalendarioXetra.festivos(2027),
        )
    }

    @Test
    fun festivos2028SegunDeutscheBoerse() {
        assertEquals(
            listOf("2028-04-14", "2028-04-17", "2028-05-01", "2028-12-25", "2028-12-26").map(::d).toSet(),
            CalendarioXetra.festivos(2028),
        )
    }

    @Test
    fun diasDeNegociacionPorAnio() {
        assertEquals(253, CalendarioXetra.diasDeNegociacion(d("2025-01-01"), d("2025-12-31")).size)
        assertEquals(254, CalendarioXetra.diasDeNegociacion(d("2026-01-01"), d("2026-12-31")).size)
        assertEquals(256, CalendarioXetra.diasDeNegociacion(d("2027-01-01"), d("2027-12-31")).size)
    }

    @Test
    fun festivosAlemanesQueNoCierranXetra() {
        assertTrue(CalendarioXetra.esDiaDeNegociacion(d("2025-10-03"))) // Día de la Unidad Alemana
        assertTrue(CalendarioXetra.esDiaDeNegociacion(d("2026-05-14"))) // Ascensión
        assertTrue(CalendarioXetra.esDiaDeNegociacion(d("2026-05-25"))) // Lunes de Pentecostés
        assertTrue(CalendarioXetra.esDiaDeNegociacion(d("2026-01-06"))) // Reyes
    }

    @Test
    fun finesDeSemanaYFestivos() {
        assertFalse(CalendarioXetra.esDiaDeNegociacion(d("2026-10-03"))) // sábado
        assertFalse(CalendarioXetra.esDiaDeNegociacion(d("2026-10-04"))) // domingo
        assertFalse(CalendarioXetra.esDiaDeNegociacion(d("2026-04-03"))) // Viernes Santo
        assertTrue(CalendarioXetra.esDiaDeNegociacion(d("2026-10-02")))
    }

    @Test
    fun semanaSantaEnUnTramo() {
        assertEquals(
            listOf("2026-04-01", "2026-04-02", "2026-04-07", "2026-04-08").map(::d),
            CalendarioXetra.diasDeNegociacion(d("2026-04-01"), d("2026-04-08")),
        )
    }

    @Test
    fun tramoAlReves() {
        assertTrue(CalendarioXetra.diasDeNegociacion(d("2026-04-08"), d("2026-04-01")).isEmpty())
    }

    @Test
    fun anteriorYSiguienteCruzandoAnio() {
        assertEquals(d("2025-12-30"), CalendarioXetra.anteriorOIgual(d("2026-01-01")))
        assertEquals(d("2026-01-02"), CalendarioXetra.siguiente(d("2025-12-30")))
        assertEquals(d("2026-04-07"), CalendarioXetra.siguiente(d("2026-04-02")))
        assertEquals(d("2026-10-02"), CalendarioXetra.anteriorOIgual(d("2026-10-02")))
    }

    @Test
    fun cierreDeHoySoloTrasLaHoraDeCierre() {
        assertEquals(d("2026-10-01"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-10-02T17:59")))
        assertEquals(d("2026-10-02"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-10-02T18:00")))
        assertEquals(d("2026-10-02"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-10-03T12:00")))
        assertEquals(d("2026-10-02"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-10-05T10:00")))
    }

    @Test
    fun cierreEnHorarioDeInvierno() {
        // 1 de diciembre: Madrid y Fráncfort están en UTC+1.
        assertEquals(d("2026-11-30"), CalendarioXetra.ultimoCierreDisponible(Instant.parse("2026-12-01T16:59:00Z")))
        assertEquals(d("2026-12-01"), CalendarioXetra.ultimoCierreDisponible(Instant.parse("2026-12-01T17:00:00Z")))
    }

    @Test
    fun cierreTrasFestivos() {
        assertEquals(d("2026-04-02"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-04-07T09:00")))
        assertEquals(d("2025-12-30"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-01-02T08:00")))
        // Un festivo por la tarde no tiene cierre propio.
        assertEquals(d("2026-04-02"), CalendarioXetra.ultimoCierreDisponible(madrid("2026-04-03T20:00")))
    }

    @Test
    fun contarDiasDeNegociacion() {
        assertEquals(0, CalendarioXetra.contarDiasDeNegociacion(d("2026-10-02"), d("2026-10-02")))
        assertEquals(1, CalendarioXetra.contarDiasDeNegociacion(d("2026-10-02"), d("2026-10-05")))
        assertEquals(1, CalendarioXetra.contarDiasDeNegociacion(d("2026-04-02"), d("2026-04-07")))
    }
}
