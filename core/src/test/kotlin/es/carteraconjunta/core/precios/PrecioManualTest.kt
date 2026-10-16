package es.carteraconjunta.core.precios

import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PrecioManualTest {

    private val isin = "IE00B4L5Y983"
    private val hoy = LocalDate.parse("2026-10-02")

    private fun valido(r: PrecioManual.Resultado): Precio {
        assertTrue("Se esperaba válido: $r", r is PrecioManual.Resultado.Valido)
        return (r as PrecioManual.Resultado.Valido).precio
    }

    private fun invalido(r: PrecioManual.Resultado) {
        assertTrue("Se esperaba inválido: $r", r is PrecioManual.Resultado.Invalido)
    }

    @Test
    fun construyeUnPrecioManual() {
        val precio = valido(PrecioManual.crear(isin, hoy, "98,25", hoy))
        assertEquals(Precio(isin, hoy, BigDecimal("98.25"), FuentePrecio.MANUAL), precio)
    }

    @Test
    fun aceptaPuntoDecimalYMiles() {
        assertEquals(BigDecimal("98.25"), valido(PrecioManual.crear(isin, hoy, "98.25", hoy)).precio)
        assertEquals(BigDecimal("1234.5"), valido(PrecioManual.crear(isin, hoy, "1.234,50\u00A0€", hoy)).precio)
    }

    @Test
    fun quitaCerosSobrantes() {
        assertEquals(BigDecimal("100"), valido(PrecioManual.crear(isin, hoy, BigDecimal("100.000"), hoy)).precio)
    }

    @Test
    fun rechazaCeroNegativosYTexto() {
        invalido(PrecioManual.crear(isin, hoy, "0", hoy))
        invalido(PrecioManual.crear(isin, hoy, "-3,5", hoy))
        invalido(PrecioManual.crear(isin, hoy, "abc", hoy))
        invalido(PrecioManual.crear(isin, hoy, "", hoy))
    }

    @Test
    fun rechazaDemasiadosDecimales() {
        invalido(PrecioManual.crear(isin, hoy, "98,1234567", hoy))
        valido(PrecioManual.crear(isin, hoy, "98,123456", hoy))
    }

    @Test
    fun rechazaFechasFuturasYFondoVacio() {
        invalido(PrecioManual.crear(isin, hoy.plusDays(1), "98,25", hoy))
        invalido(PrecioManual.crear(" ", hoy, "98,25", hoy))
    }

    @Test
    fun admiteFechasPasadas() {
        assertEquals(LocalDate.parse("2026-09-30"), valido(PrecioManual.crear(isin, LocalDate.parse("2026-09-30"), "97", hoy)).fecha)
    }
}
