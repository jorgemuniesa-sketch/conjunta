package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.inversiones.ConceptoInversion.Tipo
import es.carteraconjunta.core.inversiones.ConceptoInversion.Via
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** Conceptos inventados con la forma de los de Trade Republic, en español, inglés y alemán. */
class ConceptoInversionTest {

    private val world = Fondo(WORLD, "EUNL", "iShares Core MSCI World", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo(SP500, "SXR8", "iShares Core S&P 500", Indice.SP500, BigDecimal("0.07"))
    private val fondos = listOf(world, sp500)

    private fun leer(texto: String, contraparte: String? = null) = ConceptoInversion.leer(texto, contraparte)

    @Test
    fun ejecucionDelPlanEnInglesConParticipaciones() {
        val l = leer("Savings plan execution IE00B4L5Y983 iShares Core MSCI World USD (Acc), quantity: 0.270833")
        assertEquals(listOf(WORLD), l.isins)
        assertEquals(Tipo.PLAN, l.tipo)
        assertEquals(BigDecimal("0.270833"), l.participaciones)
        assertNull(l.precio)
        assertEquals("iShares Core MSCI World USD (Acc)", l.nombre)
    }

    @Test
    fun ejecucionDelPlanEnAlemanConParticipacionesYPrecio() {
        val l = leer("Sparplanausführung IE00B4L5Y983 iShares Core MSCI World, Menge 0,270833, Kurs 92,31 EUR")
        assertEquals(Tipo.PLAN, l.tipo)
        assertEquals(BigDecimal("0.270833"), l.participaciones)
        assertEquals(BigDecimal("92.31"), l.precio)
        assertEquals("iShares Core MSCI World", l.nombre)
    }

    @Test
    fun ejecucionDelPlanEnEspanol() {
        // Con el espacio normal de un banco (\u0020: el guion de herramientas/pruebas-formato.py no lo toca).
        val l = leer("Ejecución del plan de ahorro IE00B4L5Y983 · 0,270833 participaciones a 92,31\u0020€")
        assertEquals(Tipo.PLAN, l.tipo)
        assertEquals(BigDecimal("0.270833"), l.participaciones)
        assertEquals(BigDecimal("92.31"), l.precio)
        assertNull(l.nombre)
    }

    @Test
    fun unPrecioCopiadoDeLaAppConSuEspacioQueNoSeParte() {
        val l = leer("Ejecución del plan de ahorro IE00B4L5Y983 · 0,270833 participaciones a 92,31\u00A0€")
        assertEquals(BigDecimal("0.270833"), l.participaciones)
        assertEquals(BigDecimal("92.31"), l.precio)
    }

    @Test
    fun comprasSueltasEnLosTresIdiomas() {
        val kauf = leer("Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR")
        assertEquals(Tipo.COMPRA, kauf.tipo)
        assertEquals(BigDecimal("3"), kauf.participaciones)
        assertEquals(BigDecimal("512.40"), kauf.precio)

        val buy = leer("Buy trade IE00B5BMR087 3 × 512.40")
        assertEquals(Tipo.COMPRA, buy.tipo)
        assertEquals(BigDecimal("3"), buy.participaciones)
        assertEquals(BigDecimal("512.40"), buy.precio)

        val compra = leer("Compra IE00B5BMR087")
        assertEquals(Tipo.COMPRA, compra.tipo)
        assertEquals(listOf(SP500), compra.isins)
        assertNull(compra.participaciones)
        assertNull(compra.precio)
        assertTrue(compra.esCompraDeValores)
    }

    @Test
    fun preciosConMilesYArroba() {
        assertEquals(BigDecimal("1234.56"), leer("Buy trade IE00B5BMR087 price: 1,234.56").precio)
        assertEquals(BigDecimal("1234.56"), leer("Kauf IE00B5BMR087 Kurs 1.234,56 EUR").precio)
        assertEquals(BigDecimal("98.70"), leer("Buy IE00B5BMR087 2 shares @ 98.70").precio)
        assertEquals(BigDecimal("2"), leer("Buy IE00B5BMR087 2 shares @ 98.70").participaciones)
    }

    @Test
    fun unIsinConElDigitoDeControlMalNoEsUnIsin() {
        val l = leer("Kauf IE00B4L5Y984")
        assertTrue(l.isins.isEmpty())
        assertFalse(l.esCompraDeValores)
    }

    @Test
    fun elIsinTambienSeLeeDeLaContraparte() {
        assertEquals(listOf(SP500), leer("", "Trade Republic IE00B5BMR087").isins)
    }

    @Test
    fun unaVentaNoEsUnaCompra() {
        val l = leer("Verkauf IE00B5BMR087 1 Stk. zu 510,00 EUR")
        assertEquals(Tipo.VENTA, l.tipo)
        assertFalse(l.esCompraDeValores)
    }

    @Test
    fun unPagoConTarjetaNoDiceNada() {
        val l = leer("Einkauf REWE Markt 2026")
        assertNull(l.tipo)
        assertTrue(l.isins.isEmpty())
        assertNull(l.participaciones)
        assertNull(l.precio)
    }

    @Test
    fun elEtfPorIsinTickerONombre() {
        val porIsin = ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Savings plan execution IE00B4L5Y983"), fondos)
        assertEquals(ConceptoInversion.EtfDelConcepto(WORLD, Via.ISIN, true), porIsin)

        val nuevo = ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Compra IE00BK5BQT80"), fondos)
        assertEquals(ConceptoInversion.EtfDelConcepto("IE00BK5BQT80", Via.ISIN, false), nuevo)

        val porTicker = ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Sparplan SXR8"), fondos)
        assertEquals(ConceptoInversion.EtfDelConcepto(SP500, Via.TICKER, true), porTicker)

        val porNombre = ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Plan de inversión iShares Core S&P 500 Acc"), fondos)
        assertEquals(ConceptoInversion.EtfDelConcepto(SP500, Via.NOMBRE, true), porNombre)
    }

    @Test
    fun conVariosEtfPosiblesNoSeElige() {
        // Dos tickers de dos ETF distintos.
        assertNull(ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Sparplan EUNL SXR8"), fondos))
        // Dos ISIN que no están en Cartera.
        assertNull(ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Kauf IE00BK5BQT80 IE00B4K48X80"), fondos))
        // Con dos ISIN, vale el que está en Cartera.
        assertEquals(WORLD, ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Kauf IE00BK5BQT80 IE00B4L5Y983"), fondos)?.isin)
    }

    @Test
    fun elNombreMasLargoGana() {
        val small = Fondo("IE00BF4RFH31", "IUSN", "iShares MSCI World Small Cap", Indice.OTRO, null)
        val corto = world.copy(nombre = "MSCI World")
        val etf = ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Kauf iShares MSCI World Small Cap"), listOf(corto, small))
        assertEquals(small.isin, etf?.isin)
        // Sin palabras completas no hay nombre: «worldline» no es «world».
        assertNull(ConceptoInversion.etf(mov("m", "2026-01-05", "-25.00", descripcion = "Kauf MSCI Worldline"), listOf(corto)))
    }

    @Test
    fun elNombreDeTradeRepublicDentroDelDeLaApp() {
        // El nombre de la app es más largo que el de Trade Republic: antes, sin el nombre entero en el texto, no había ETF.
        val sp = sp500.copy(nombre = "iShares Core S&P 500 UCITS ETF USD (Acc)")
        val wo = world.copy(nombre = "iShares Core MSCI World UCITS ETF USD (Acc)")
        val plan = mov("m", "2026-01-05", "-30.00", descripcion = "Plan de inversión · Core S&P 500 USD (Acc)")
        assertEquals(ConceptoInversion.EtfDelConcepto(SP500, Via.NOMBRE, true), ConceptoInversion.etf(plan, listOf(sp, wo)))
        // «MSCI World» está en el World de una persona y en el World SRI de la otra: vale el de la persona de la salida.
        val sri = Fondo("IE00BYX2JD69", "SUSW", "iShares MSCI World SRI UCITS ETF", Indice.WORLD, null)
        val delWorld = mov("m", "2026-01-05", "-30.00", descripcion = "Plan de inversión · MSCI World")
        assertNull(ConceptoInversion.etf(delWorld, listOf(sp, wo, sri)))
        assertEquals(WORLD, ConceptoInversion.etf(delWorld, listOf(sp, wo, sri), suyos = listOf(sp, wo))?.isin)
        assertEquals(sri.isin, ConceptoInversion.etf(delWorld, listOf(sp, wo, sri), suyos = listOf(sri))?.isin)
        // Una palabra suelta o la operación sola no son un nombre.
        assertNull(ConceptoInversion.etf(mov("m", "2026-01-05", "-30.00", descripcion = "Plan de inversión · World"), listOf(wo)))
        assertNull(ConceptoInversion.etf(mov("m", "2026-01-05", "-30.00", descripcion = "Plan de inversión ejecutado"), listOf(wo)))
    }

    @Test
    fun lasCifrasDelConceptoSoloValenSiCuadran() {
        val l = leer("Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR")
        // 3 × 512,40 = 1.537,20: lo que salió (1.538,20) menos el euro de comisión.
        assertEquals(BigDecimal("3.000000") to BigDecimal("512.40"), ConceptoInversion.cifrasDeLaCompra(l, euros("1538.20"), euros("1537.20"), null))
        // Si no cuadra con lo que salió de la cuenta, el concepto se ha leído mal: no se usa.
        assertNull(ConceptoInversion.cifrasDeLaCompra(l, euros("25.00"), euros("24.00"), null))
        // Solo las participaciones: el precio es lo comprado entre ellas, si se parece al cierre.
        val solo = leer("Savings plan execution IE00B4L5Y983 quantity: 0.25")
        assertEquals(BigDecimal("0.250000") to BigDecimal("100.0000"), ConceptoInversion.cifrasDeLaCompra(solo, euros("25.00"), euros("25.00"), BigDecimal("101")))
        assertNull(ConceptoInversion.cifrasDeLaCompra(solo, euros("25.00"), euros("25.00"), BigDecimal("300")))
    }

    @Test
    fun unaLetraQueCreceAlPonerlaEnMayusculasNoDescuadraElIsin() {
        // «ß» en mayúsculas es «SS»: el ISIN se buscaba en el texto en mayúsculas y se borraba en el original, uno más
        // corto, y la lectura fallaba con un índice fuera de rango (en el detalle de un movimiento, la app se cerraba).
        val l = leer("Kauf Großhandel $WORLD iShares Core MSCI World, 2 Stk. zu 100,00 EUR")
        assertEquals(listOf(WORLD), l.isins)
        assertEquals(BigDecimal("2"), l.participaciones)
        assertEquals("iShares Core MSCI World", l.nombre)
        assertEquals(listOf(WORLD), leer("Straße $WORLD").isins)
        assertEquals(listOf(WORLD), leer("ﬁﬂ ŉ $WORLD", "ǰ").isins)
    }

    @Test
    fun numerosConPuntoOComa() {
        assertEquals(BigDecimal("0.270833"), ConceptoInversion.numero("0,270833"))
        assertEquals(BigDecimal("0.270833"), ConceptoInversion.numero("0.270833"))
        assertEquals(BigDecimal("1234.56"), ConceptoInversion.numero("1.234,56"))
        assertEquals(BigDecimal("1234.56"), ConceptoInversion.numero("1,234.56"))
        assertEquals(BigDecimal("1234567"), ConceptoInversion.numero("1.234.567"))
    }
}
