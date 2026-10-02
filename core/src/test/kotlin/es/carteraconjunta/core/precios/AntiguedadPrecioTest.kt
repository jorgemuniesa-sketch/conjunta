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

class AntiguedadPrecioTest {

    private fun d(texto: String) = LocalDate.parse(texto)

    private fun madrid(texto: String): Instant =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZoneId.of("Europe/Madrid")).toInstant()

    @Test
    fun elViernesEstaAlDiaElLunesPorLaManana() {
        assertEquals(0, AntiguedadPrecio.diasDeRetraso(d("2026-10-02"), madrid("2026-10-05T09:00")))
        assertEquals(1, AntiguedadPrecio.diasDeRetraso(d("2026-10-02"), madrid("2026-10-05T19:00")))
    }

    @Test
    fun losFestivosNoCuentan() {
        // Del jueves 2 al martes 7 de abril de 2026 solo falta el martes.
        assertEquals(1, AntiguedadPrecio.diasDeRetraso(d("2026-04-02"), madrid("2026-04-07T19:00")))
    }

    @Test
    fun avisaSoloAlPasarDelLimite() {
        val ahora = madrid("2026-10-02T19:00")
        assertFalse(AntiguedadPrecio.esAntiguo(d("2026-09-29"), ahora, maxDias = 3)) // faltan 30/09, 01/10 y 02/10
        assertTrue(AntiguedadPrecio.esAntiguo(d("2026-09-28"), ahora, maxDias = 3))
    }

    @Test
    fun sinPrecioEsAntiguo() {
        assertTrue(AntiguedadPrecio.esAntiguo(null, madrid("2026-10-02T19:00"), maxDias = 3))
    }

    @Test
    fun precioPosteriorAlUltimoCierreNoEsAntiguo() {
        // Un precio a mano de hoy, antes de que EODHD publique el cierre.
        assertEquals(0, AntiguedadPrecio.diasDeRetraso(d("2026-10-02"), madrid("2026-10-02T10:00")))
    }
}
