package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Datos inventados: Luis tiene dos planes de 30 € los viernes. */
class CompraDeHoyTest {

    private val sp = plan("sp", SP500, "30.00", 5, inicio = "2026-07-03")
    private val world = plan("world", WORLD, "30.00", 5, inicio = "2026-07-03")

    @Test
    fun elViernesAntesDeLaEjecucionFaltanLasDos() {
        assertEquals(listOf(sp, world), CompraDeHoy.sinLlegar(Persona.P1, d("2026-10-23"), listOf(sp, world), emptyList()))
        // Ya ha llegado la del S&P 500.
        val llegada = compra("m1", "2026-10-23", "30.00", SP500, "0.05").copy(planId = "sp")
        assertEquals(listOf(world), CompraDeHoy.sinLlegar(Persona.P1, d("2026-10-23"), listOf(sp, world), listOf(llegada)))
        // Una notificación de plan ejecutado de hoy cuenta como una compra que ha llegado.
        assertEquals(listOf(world), CompraDeHoy.sinLlegar(Persona.P1, d("2026-10-23"), listOf(sp, world), emptyList(), avisos = 1))
    }

    @Test
    fun otroDiaOConFestivo() {
        // El jueves no toca.
        assertTrue(CompraDeHoy.sinLlegar(Persona.P1, d("2026-10-22"), listOf(sp, world), emptyList()).isEmpty())
        // Viernes Santo de 2027 no se compra; el martes 30, sí.
        assertTrue(CompraDeHoy.sinLlegar(Persona.P1, d("2027-03-26"), listOf(sp), emptyList()).isEmpty())
        assertEquals(listOf(sp), CompraDeHoy.sinLlegar(Persona.P1, d("2027-03-30"), listOf(sp), emptyList()))
        // Los de la otra persona no cuentan.
        assertTrue(CompraDeHoy.sinLlegar(Persona.P2, d("2026-10-23"), listOf(sp, world), emptyList()).isEmpty())
    }
}
