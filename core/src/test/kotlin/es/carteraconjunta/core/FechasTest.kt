package es.carteraconjunta.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FechasTest {
    @Test
    fun formatoCortoEspanol() {
        assertEquals("02/10/2026", Fechas.corta("2026-10-02"))
        assertEquals("29/02/2028", Fechas.corta("2028-02-29"))
    }
}
