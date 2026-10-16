package es.carteraconjunta.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class FechasTest {
    @Test
    fun laFechaQueSeVeEsDiaMesAbreviadoYAno() {
        assertEquals("2 oct 2026", Fechas.corta("2026-10-02"))
        assertEquals("29 feb 2028", Fechas.corta("2028-02-29"))
        assertEquals("18 sept 2026", Fechas.corta(LocalDate.of(2026, 9, 18)))
    }

    @Test
    fun sinElAnoSoloSiEsDeEsteAno() {
        val hoy = LocalDate.of(2026, 10, 16)
        assertEquals("18 feb", Fechas.corta(LocalDate.of(2026, 2, 18), hoy))
        assertEquals("18 feb 2025", Fechas.corta(LocalDate.of(2025, 2, 18), hoy))
        assertEquals("3 ene 2027", Fechas.corta(LocalDate.of(2027, 1, 3), hoy))
    }

    @Test
    fun laQueSeEscribeSigueSiendoConBarras() {
        assertEquals("02/10/2026", Fechas.escrita(LocalDate.of(2026, 10, 2)))
        assertEquals(LocalDate.of(2026, 10, 2), Fechas.parsearCorta(Fechas.escrita(LocalDate.of(2026, 10, 2))))
    }

    @Test
    fun seLeeTambienUnaFechaCopiadaDeLaApp() {
        assertEquals(LocalDate.of(2026, 2, 18), Fechas.parsearCorta("18 feb 2026"))
        assertEquals(LocalDate.of(2026, 9, 18), Fechas.parsearCorta(Fechas.corta(LocalDate.of(2026, 9, 18))))
        assertEquals(LocalDate.of(2026, 9, 18), Fechas.parsearCorta("18 sep. 2026"))
        assertEquals(LocalDate.of(2026, 10, 2), Fechas.parsearCorta("2 de octubre de 2026"))
        assertEquals(LocalDate.of(2026, 10, 2), Fechas.parsearCorta(" 2 Oct 2026 "))
        assertNull(Fechas.parsearCorta("30 feb 2026"))
        assertNull(Fechas.parsearCorta("2 xx 2026"))
        assertNull(Fechas.parsearCorta("2 oct"))
    }
}
