package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * El día con el que Inicio y Cartera valoran la cartera cambia solo a medianoche de Madrid: una pantalla abierta toda la
 * noche no se queda en el día de ayer. Sin Android.
 */
class HoyTest {

    @Test
    fun cambiaDeDiaJustoDespuesDeLaMedianocheDeMadrid() = runTest {
        // Las 23:59:30 del 8 de octubre en Madrid: falta medio minuto para el día 9.
        var ahora = ZonedDateTime.of(2026, 10, 8, 23, 59, 30, 0, AppConjunta.MADRID)
        val esperas = mutableListOf<Duration>()
        val dias = diasDeHoy(ahora = { ahora }, esperar = { d ->
            esperas += d
            ahora = ahora.plus(d)
        }).take(3).toList()

        assertEquals(listOf(LocalDate.parse("2026-10-08"), LocalDate.parse("2026-10-09"), LocalDate.parse("2026-10-10")), dias)
        // Primero hasta las 00:00:01 del día 9; después, un día entero.
        assertEquals(Duration.ofSeconds(31), esperas[0])
        assertEquals(Duration.ofHours(24), esperas[1])
    }

    @Test
    fun elDiaEsElDeMadridAunqueElMovilEsteEnOtraZona() = runTest {
        // Las 23:30 del 8 en Canarias (UTC+1 en octubre) son las 00:30 del 9 en Madrid.
        val enCanarias = ZonedDateTime.of(2026, 10, 8, 23, 30, 0, 0, java.time.ZoneId.of("Atlantic/Canary"))
        val primero = diasDeHoy(ahora = { enCanarias }, esperar = {}).take(1).toList().single()
        assertEquals(LocalDate.parse("2026-10-09"), primero)
    }
}
