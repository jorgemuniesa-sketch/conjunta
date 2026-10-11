package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportesEnTextoTest {

    private fun uno(texto: String): Triple<Long, String, Int> =
        ImportesEnTexto.leer(texto).single().let { Triple(it.importe.centimos, it.moneda, it.signo) }

    @Test
    fun aLaEspanolaYALaInglesaConYSinSigno() {
        assertEquals(Triple(1_250L, "EUR", 0), uno("Has pagado 12,50 € en X"))
        assertEquals(Triple(1_250L, "EUR", -1), uno("MERCADONA · -12,50 €"))
        assertEquals(Triple(1_250L, "EUR", -1), uno("MERCADONA · −12,50 €"))
        assertEquals(Triple(1_250L, "EUR", 1), uno("DECATHLON +12,50 €"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("12,50 EUR"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("12,50 euros"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("You paid €12.50"))
        assertEquals(Triple(1_250L, "EUR", -1), uno("-€12.50"))
        assertEquals(Triple(1_250L, "EUR", -1), uno("€-12.50"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("EUR 12.50"))
        assertEquals(Triple(1_200L, "EUR", 0), uno("12 €"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("12,5 €"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("12,50 €"))
    }

    @Test
    fun milesYOtrasMonedas() {
        assertEquals(Triple(123_456L, "EUR", 0), uno("1.234,56 €"))
        assertEquals(Triple(123_456L, "EUR", 0), uno("€1,234.56"))
        assertEquals(Triple(123_400L, "EUR", 0), uno("1.234 €"))
        assertEquals(Triple(12_345_678L, "EUR", 0), uno("123.456,78 €"))
        assertEquals(Triple(2_000L, "USD", 0), uno("20,00 $"))
        assertEquals(Triple(320L, "GBP", 0), uno("£3.20"))
        assertEquals(Triple(4_500L, "CHF", 0), uno("CHF 45.00"))
        assertEquals(Triple(4_500L, "USD", 0), uno("US$45"))
    }

    @Test
    fun unNumeroSinMonedaNoEsUnImporteYUnGuionSueltoNoEsUnSigno() {
        assertEquals(emptyList<ImportesEnTexto.Importe>(), ImportesEnTexto.leer("3 participaciones · tarjeta 4821 · 13:42 · 5 %"))
        assertEquals(Triple(1_250L, "EUR", 0), uno("MERCADONA - 12,50 €"))
        assertEquals(emptyList<ImportesEnTexto.Importe>(), ImportesEnTexto.leer("ETF 12,50"))
        // Pegado a una letra o a otra cifra no es un importe.
        assertEquals(emptyList<ImportesEnTexto.Importe>(), ImportesEnTexto.leer("IE00B4L5Y983EUR"))
    }

    @Test
    fun variosEnSuOrden() {
        val todos = ImportesEnTexto.leer("Has pagado 10,00 USD (9,21 €) en Walgreens")
        assertEquals(listOf(Dinero(1_000), Dinero(921)), todos.map { it.importe })
        assertEquals(listOf("USD", "EUR"), todos.map { it.moneda })
    }
}
