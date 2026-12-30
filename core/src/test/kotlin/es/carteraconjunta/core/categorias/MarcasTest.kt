package es.carteraconjunta.core.categorias

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarcasTest {

    @Test
    fun laCompaniaSinSuSociedadNiLoDelBanco() {
        assertEquals("Iberdrola", Marcas.de("Energia Iberdrola Clientes S a"))
        assertEquals("Iberdrola", Marcas.de("RECIBO IBERDROLA CLIENTES SAU"))
        assertEquals("Vodafone", Marcas.de("ADEUDO SEPA VODAFONE ESPANA SAU 123456789"))
        assertEquals("Telefónica", Marcas.de("TELEFÓNICA DE ESPAÑA, S.A.U."))
        assertEquals("Mapfre", Marcas.de("MAPFRE ESPANA COMPANIA DE SEGUROS Y REASEGUROS SA"))
        assertEquals("Mutua Madrileña", Marcas.de("MUTUA MADRILENA SEGUROS"))
        assertEquals("Netflix", Marcas.de("PAGO MOVIL EN NETFLIX.COM"))
        assertEquals("HBO Max", Marcas.de("HBO MAX"))
        assertEquals("O2", Marcas.de("RECIBO O2 FACTURA 0915"))
    }

    @Test
    fun loQueDistingueDosRecibosSeQueda() {
        assertEquals("Endesa Luz", Marcas.de("ENDESA ENERGIA RECIBO LUZ"))
        assertEquals("Endesa Gas", Marcas.de("ENDESA ENERGIA RECIBO GAS"))
        assertEquals("Repsol Luz Gas", Marcas.de("RECIBO REPSOL LUZ Y GAS"))
        assertEquals("Mapfre Hogar", Marcas.de("MAPFRE SEGURO HOGAR 0012345"))
    }

    @Test
    fun conCualquierOtraPalabraNoSeToca() {
        assertNull(Marcas.de("REPSOL E.S. VIA HISPANIDAD"))
        assertNull(Marcas.de("ENDESA X WAY"))
        assertNull(Marcas.de("TRANSFERENCIA A ENDESA"))
        assertNull(Marcas.de("DEVOLUCION RECIBO VODAFONE"))
        assertNull(Marcas.de("ZUMOS ORANGE INVENTADOS"))
        assertNull(Marcas.de("MERCADONA"))
        assertNull(Marcas.de("ENERGIA INVENTADA SL"))
        assertNull(Marcas.de(""))
    }
}
