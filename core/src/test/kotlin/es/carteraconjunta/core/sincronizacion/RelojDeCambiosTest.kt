package es.carteraconjunta.core.sincronizacion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelojDeCambiosTest {

    private var real = 1_700_000_000_000L
    private val guardados = mutableListOf<Long>()

    private fun reloj(recordado: Long = 0L) = RelojDeCambios({ real }, recordado) { guardados += it }

    @Test
    fun conElRelojEnHoraDaLaHoraDelMovil() {
        val r = reloj()
        assertEquals(real, r.ahora())
        real += 250
        assertEquals(real, r.ahora())
    }

    @Test
    fun dosCambiosEnElMismoMilisegundoNoLlevanLaMismaHora() {
        val r = reloj()
        val uno = r.ahora()
        val dos = r.ahora()
        val tres = r.ahora()
        assertEquals(listOf(uno + 1, uno + 2), listOf(dos, tres))
    }

    @Test
    fun siElRelojDelMovilSeAtrasaLaHoraSigueSubiendo() {
        val r = reloj()
        val antes = r.ahora()
        real -= 3_600_000 // El móvil corrige su reloj una hora hacia atrás.
        val despues = r.ahora()
        assertTrue(despues > antes)
        // Cuando el reloj vuelve a superar lo último sellado, se sigue con él.
        real += 2 * 3_600_000
        assertEquals(real, r.ahora())
    }

    @Test
    fun loQueSeCambiaDespuesDeRecibirDelOtroMovilQuedaPorEncima() {
        val r = reloj()
        r.ahora()
        val delOtro = real + 5 * 60_000 // El otro móvil lleva el reloj cinco minutos adelantado.
        r.visto(delOtro)
        assertEquals(delOtro + 1, r.ahora())
        // Lo que llega con una hora anterior no cambia nada.
        r.visto(real)
        assertEquals(delOtro + 2, r.ahora())
    }

    @Test
    fun unaHoraDisparatadaNoSeArrastra() {
        val r = reloj()
        r.visto(real + 3 * RelojDeCambios.MAXIMO_ADELANTO_MS)
        assertEquals(real, r.ahora())

        // Tampoco si es lo recordado de antes (el reloj del móvil estuvo un rato en otro año).
        val otro = reloj(recordado = real + 400L * RelojDeCambios.MAXIMO_ADELANTO_MS)
        assertEquals(real, otro.ahora())
    }

    @Test
    fun trasReiniciarLaAppNoBajaDeLoUltimoSellado() {
        val r = reloj()
        real -= 60_000
        r.visto(real + 120_000)
        val ultimo = r.ahora()
        // Otro proceso: empieza con lo que se guardó.
        val nuevo = reloj(recordado = guardados.last())
        assertTrue(nuevo.ahora() > ultimo)
    }

    @Test
    fun guardaPorTramosYNoEnCadaLlamada() {
        val r = reloj()
        repeat(1_000) { r.ahora() }
        assertEquals(1, guardados.size)
        real += RelojDeCambios.RESERVA_MS + 1_001
        r.ahora()
        assertEquals(2, guardados.size)
        assertTrue(guardados.last() >= real)
    }

    @Test
    fun siNoSePuedeGuardarElRelojSigueValiendo() {
        val r = RelojDeCambios({ real }, 0L) { error("sin sitio") }
        val uno = r.ahora()
        assertTrue(r.ahora() > uno)
    }
}
