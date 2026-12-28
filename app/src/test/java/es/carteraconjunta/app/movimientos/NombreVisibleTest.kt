package es.carteraconjunta.app.movimientos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Cómo se ve el nombre de un movimiento en las listas: el texto del banco, inventado, sin sus mayúsculas ni su ruido. */
class NombreVisibleTest {

    @Test
    fun unaCompraConTarjetaSeQuedaEnElComercio() {
        assertEquals("Zara Puerto Venecia", NombreVisible.de("COMPRA TARJ. 5402XXXX ZARA PUERTO VENECIA"))
        assertEquals("Mercadona Zaragoza", NombreVisible.de("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        assertEquals("Bar la Esquina", NombreVisible.de("PAGO MOVIL EN BAR LA ESQUINA"))
        assertEquals("Amazon", NombreVisible.de("COMPRA INTERNET EN AMAZON.ES"))
        assertEquals("Netflix", NombreVisible.de("PAYPAL *NETFLIX 35314369001"))
        assertEquals("Vodafone Espana", NombreVisible.de("ADEUDO RECIBO VODAFONE ESPANA SAU 1234567"))
    }

    @Test
    fun loQueNoEsUnaCompraDiceQueOperacionEs() {
        assertEquals("Bizum de Marta Gil", NombreVisible.de("BIZUM DE MARTA GIL"))
        assertEquals("Transferencia de un Amigo Inventado", NombreVisible.de("TRANSFERENCIA DE UN AMIGO INVENTADO"))
        assertEquals("Traspaso a Cuenta de Casa", NombreVisible.de("TRASPASO A CUENTA DE CASA"))
        assertEquals("Nomina Talleres del Ebro", NombreVisible.de("NOMINA TALLERES DEL EBRO SL"))
    }

    @Test
    fun siglasMarcasCortasYTextosEscritosSeDejan() {
        assertEquals("IKEA", NombreVisible.de("IKEA"))
        assertEquals("SXR8", NombreVisible.de("SXR8"))
        assertEquals("Repsol E.S. Via Hispanidad", NombreVisible.de("REPSOL E.S. VIA HISPANIDAD"))
        assertEquals("Mercadona Avda. Goya", NombreVisible.de("MERCADONA AVDA. GOYA"))
        assertEquals("Pago con tarjeta · Gasolineras", NombreVisible.de("Pago con tarjeta · Gasolineras"))
        assertEquals("Transferencia enviada · ES91 2100 0418", NombreVisible.de("Transferencia enviada · ES91 2100 0418"))
        // Si no queda nada que enseñar (un ISIN suelto), el texto tal cual.
        assertEquals("IE00B4L5Y983", NombreVisible.de("IE00B4L5Y983"))
        assertEquals("Compra 12", NombreVisible.de("COMPRA 12"))
    }

    @Test
    fun sinTextoDelBancoNoHayNombre() {
        val m = Movimiento("tr", "1", LocalDate.of(2026, 10, 1), Dinero(-5_000), "", null, OrigenMovimiento.BANCO, null, null, null)
        assertNull(NombreVisible.de(m))
        assertEquals("Restaurante Casa Pascual", NombreVisible.de(m.copy(descripcion = "RESTAURANTE CASA PASCUAL")))
    }

    @Test
    fun loQuePusoUnaNotificacionEsElComercio() {
        val m = Movimiento("tr", "1", LocalDate.of(2026, 10, 1), Dinero(-5_000), "Pago con tarjeta · MERCADONA", null, OrigenMovimiento.BANCO, null, null, null)
        assertEquals("Mercadona", NombreVisible.de(m))
        assertEquals("Casa del Libro", NombreVisible.de(m.copy(descripcion = "Pago con tarjeta · Casa del Libro")))
        assertEquals("Devolución · Zara Puerto Venecia", NombreVisible.de(m.copy(descripcion = "Devolución · ZARA PUERTO VENECIA")))
        // Sin comercio no hay otro nombre que lo que fue.
        assertEquals("Pago con tarjeta", NombreVisible.de(m.copy(descripcion = "Pago con tarjeta")))
        // Lo que dice el banco del tipo de comercio no es un nombre: sigue diciendo que se pagó con tarjeta.
        assertEquals("Pago con tarjeta · Gasolineras", NombreVisible.de(m.copy(descripcion = "", mcc = "5541", codigoBanco = "CCRD/POSD")))
        assertEquals("Transferencia enviada · Marta", NombreVisible.de(m.copy(descripcion = "Transferencia enviada · Marta")))
    }
}
