package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Fechas
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** La foto diaria lleva siempre la fecha de Madrid del momento en que se hace. Datos inventados. */
class FotoDiariaTest {

    private val zonaDelMovil: TimeZone = TimeZone.getDefault()

    @After
    fun restaurarZona() = TimeZone.setDefault(zonaDelMovil)

    private val partidas = listOf(partida(WORLD, "10", "90", "2026-01-02"))
    private val historico = precios(precio(WORLD, "2026-03-27", "100"), precio(WORLD, "2026-03-30", "110"))

    private fun foto(instante: String) = FotoDiaria.hacer(Instant.parse(instante), partidas, emptyList(), historico, CUENTAS)

    @Test
    fun laFechaEsLaDeMadridAUnLadoYAOtroDeMedianocheEnInviernoYEnVerano() {
        // Invierno (UTC+1): las 23:59:59 del 14 de enero y, un segundo después, las 00:00:00 del 15.
        assertEquals(d("2026-01-14"), FotoDiaria.fecha(Instant.parse("2026-01-14T22:59:59Z")))
        assertEquals(d("2026-01-15"), FotoDiaria.fecha(Instant.parse("2026-01-14T23:00:00Z")))
        // Verano (UTC+2).
        assertEquals(d("2026-07-14"), FotoDiaria.fecha(Instant.parse("2026-07-14T21:59:59Z")))
        assertEquals(d("2026-07-15"), FotoDiaria.fecha(Instant.parse("2026-07-14T22:00:00Z")))
        // La noche del cambio de hora (29 de marzo de 2026): la tarea de las 23:00 de invierno cae a las 00:00 de
        // verano, que ya es el día siguiente.
        assertEquals(d("2026-03-28"), FotoDiaria.fecha(Instant.parse("2026-03-28T22:00:00Z")))
        assertEquals(d("2026-03-30"), FotoDiaria.fecha(Instant.parse("2026-03-29T22:00:00Z")))
        assertEquals(FotoDiaria.fecha(Instant.parse("2026-07-14T22:00:00Z")), Fechas.deMadrid(Instant.parse("2026-07-14T22:00:00Z")))
    }

    @Test
    fun laZonaHorariaDelMovilNoCambiaLaFecha() {
        val instante = Instant.parse("2026-07-14T22:30:00Z") // 00:30 del 15 en Madrid
        for (zona in listOf("Pacific/Auckland", "America/Los_Angeles", "UTC", "Europe/Madrid")) {
            TimeZone.setDefault(TimeZone.getTimeZone(zona))
            assertEquals(zona, d("2026-07-15"), FotoDiaria.fecha(instante))
            assertEquals(zona, d("2026-07-15"), FotoDiaria.hacer(instante, partidas, emptyList(), historico, CUENTAS).fecha)
        }
    }

    @Test
    fun laFotoSeValoraASuMismaFecha() {
        // Domingo 29 a las 23:30 de Madrid: el último cierre es el del viernes 27.
        val domingo = foto("2026-03-29T21:30:00Z")
        assertEquals(d("2026-03-29"), domingo.fecha)
        assertEquals(euros("1000.00"), domingo.valorCartera)
        // Media hora después ya es lunes 30 en Madrid: la foto es del lunes y cuenta el cierre del lunes.
        val lunes = foto("2026-03-29T22:00:00Z")
        assertEquals(d("2026-03-30"), lunes.fecha)
        assertEquals(euros("1100.00"), lunes.valorCartera)
        assertEquals(euros("900.00"), lunes.invertido)
        // 120,50 + 80,00 + 1.500,25
        assertEquals(euros("1700.75"), lunes.efectivo)
    }

    @Test
    fun repetirlaElMismoDiaDaOtraFotoDeEseDiaYUnaCompraPosteriorNoCuenta() {
        val manana = foto("2026-03-30T06:00:00Z")
        val noche = foto("2026-03-30T21:59:00Z")
        assertEquals(manana, noche)
        assertEquals(d("2026-03-30"), noche.fecha)

        // Una compra fechada el 31 no entra en la foto del 30, aunque ya esté guardada.
        val compras = listOf(compra("c1", "2026-03-31", "50.00", WORLD, "0.500000"))
        val conCompra = FotoDiaria.hacer(Instant.parse("2026-03-30T21:59:00Z"), partidas, compras, historico, CUENTAS)
        assertEquals(noche, conCompra)
        assertTrue(FotoDiaria.hacer(Instant.parse("2026-03-31T10:00:00Z"), partidas, compras, historico, CUENTAS).estimada)
    }
}
