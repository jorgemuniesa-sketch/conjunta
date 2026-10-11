package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.mov
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El comercio sacado del texto del banco. Extractos inventados con los formatos de los bancos españoles. */
class NombreComercioTest {

    private fun nombre(texto: String) = NombreComercio.de(texto)?.nombre
    private fun palabra(texto: String) = NombreComercio.de(texto)?.palabra

    @Test
    fun `quita lo que pone el banco delante, la tarjeta, la ciudad y la fecha`() {
        assertEquals("Mercadona", nombre("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA 02/10"))
        assertEquals("mercadona", palabra("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA 02/10"))
        assertEquals("Mercadona", nombre("COMPRA TARJETA 4B11****7788 MERCADONA, S.A. ZARAGOZA"))
        assertEquals("Lidl", nombre("PAGO MOVIL EN LIDL ZARAGOZA"))
        assertEquals("Fruteria el Huerto", nombre("COMPRA TARJ. 4821 FRUTERIA EL HUERTO 03/10"))
        assertEquals("fruteria el huerto", palabra("COMPRA TARJ. 4821 FRUTERIA EL HUERTO 03/10"))
        assertEquals("Repsol E.S. Via Hispanidad", nombre("COMPRA TARJ. 5402XXXX REPSOL E.S. VIA HISPANIDAD"))
    }

    @Test
    fun `recibos, transferencias y bizum`() {
        assertEquals("Iberdrola Clientes", nombre("RECIBO IBERDROLA CLIENTES SAU"))
        assertEquals("Juan Perez Garcia", nombre("TRANSFERENCIA A FAVOR DE JUAN PEREZ GARCIA"))
        assertEquals("Ana Lopez", nombre("TRANSF. INMEDIATA DE ANA LOPEZ"))
        assertEquals("Maria Gil", nombre("BIZUM DE MARIA GIL"))
        assertEquals("Vodafone", nombre("ADEUDO SEPA VODAFONE ESPANA SAU 123456789"))
    }

    @Test
    fun `los pagos con intermediario y las direcciones web`() {
        assertEquals("Netflix", nombre("PAYPAL *NETFLIX 35314369001"))
        assertEquals("netflix", palabra("PAYPAL *NETFLIX 35314369001"))
        assertEquals("Amazon", nombre("WWW.AMAZON.ES"))
        assertEquals("amazon", palabra("WWW.AMAZON.ES"))
        assertEquals("Amazon", nombre("AMZN MKTP ES"))
    }

    @Test
    fun `un nombre que es de una ciudad no pierde la ciudad`() {
        assertEquals("Ayuntamiento de Zaragoza", nombre("RECIBO AYUNTAMIENTO DE ZARAGOZA 2026/123"))
        assertEquals("ayuntamiento de zaragoza", palabra("RECIBO AYUNTAMIENTO DE ZARAGOZA 2026/123"))
    }

    @Test
    fun `las siglas siguen en mayusculas`() {
        assertEquals("BP Olivar", nombre("E.S. BP OLIVAR"))
        assertEquals("DGT", nombre("RECIBO DGT"))
        assertEquals("H&M", nombre("COMPRA TARJ. 1234 H&M MADRID"))
    }

    @Test
    fun `sin comercio no hay nada`() {
        assertNull(NombreComercio.de(""))
        assertNull(NombreComercio.de("COMPRA TARJ. 5402XXXX 02/10"))
        assertNull(NombreComercio.de("123456789"))
        assertNull(NombreComercio.de("RECIBO"))
    }

    @Test
    fun `del movimiento, la contraparte si es un nombre y si no la descripcion`() {
        val conNombre = mov("a", IBERCAJA, "2026-10-02", -4_567, "COMPRA TARJ. 5402XXXX MERCADONA 02/10", contraparte = "MERCADONA SA")
        assertEquals("Mercadona", NombreComercio.de(conNombre)?.nombre)
        val conCuenta = mov("b", IBERCAJA, "2026-10-02", -26_000, "ALQUILER OCTUBRE", contraparte = "ES91 2100 0418 4502 0005 1332")
        assertEquals("Alquiler Octubre", NombreComercio.de(conCuenta)?.nombre)
        assertNull(NombreComercio.de(mov("c", IBERCAJA, "2026-10-02", -26_000, "", contraparte = "ES91 2100 0418 4502 0005 1332")))
        assertTrue(NombreComercio.pareceCuenta("ES91 2100 0418 4502 0005 1332"))
    }

    @Test
    fun `la palabra siempre esta en el texto del movimiento`() {
        val textos = listOf(
            "COMPRA TARJ. 5402XXXX MERCADONA VALENCIA 02/10", "PAGO MOVIL EN BAR LA ESQUINA, ZARAGOZA",
            "RECIBO SANITAS SA DE SEGUROS", "TRANSF. A FAVOR DE COMUNIDAD PROP. CALLE MAYOR 5", "WWW.AMAZON.ES",
            "PAYPAL *SPOTIFY", "COMPRA TARJ. CAFETERÍA EL RINCÓN 02-10-2026",
        )
        for (texto in textos) {
            val m = mov("m", IBERCAJA, "2026-10-02", -1_000, texto)
            val palabra = NombreComercio.de(m)?.palabra
            assertTrue("«$texto» da «$palabra»", palabra != null && Texto.contiene(Texto.normalizar(texto), palabra, completa = false))
        }
    }
}
