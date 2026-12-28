package es.carteraconjunta.app.cartera

import org.junit.Assert.assertEquals
import org.junit.Test

/** El nombre de un ETF en una fila: sin lo que llevan todos, y con todo lo que lo distingue. Nombres de ejemplo. */
class NombreCortoTest {

    @Test
    fun `se quita UCITS ETF y se queda la clase y la divisa`() {
        assertEquals("iShares Core MSCI Emerging Markets IMI USD (Acc)", nombreCorto("iShares Core MSCI Emerging Markets IMI UCITS ETF USD (Acc)"))
        assertEquals("Vanguard FTSE All-World USD Accumulating", nombreCorto("Vanguard FTSE All-World UCITS ETF USD Accumulating"))
        assertEquals("Amundi MSCI World", nombreCorto("Amundi MSCI World Ucits ETF"))
    }

    @Test
    fun `dos clases del mismo fondo no se confunden`() {
        val acumula = nombreCorto("iShares Core MSCI World UCITS ETF USD (Acc)")
        val reparte = nombreCorto("iShares Core MSCI World UCITS ETF USD (Dist)")
        assertEquals("iShares Core MSCI World USD (Acc)", acumula)
        assertEquals("iShares Core MSCI World USD (Dist)", reparte)
    }

    @Test
    fun `lo que no lo lleva se queda igual`() {
        assertEquals("MSCI World Acc", nombreCorto("MSCI World Acc"))
        assertEquals("IE00B4L5Y983", nombreCorto("IE00B4L5Y983"))
    }
}
