package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.categorias.Datos.CUENTAS
import es.carteraconjunta.core.categorias.Datos.IBERCAJA
import es.carteraconjunta.core.categorias.Datos.TR_P1
import es.carteraconjunta.core.categorias.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.ReglaCategoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Lo que de verdad sale en los extractos de Ibercaja y Trade Republic, cada cosa en su categoría. Los textos son
 * inventados, con los formatos de los bancos: «COMPRA TARJ.», «PAGO MOVIL EN», «RECIBO», «TRANSF.», «BIZUM»…
 */
class ExtractosEspanolesTest {

    private fun categoria(texto: String, centimos: Long = -2_345, contraparte: String? = null, reglas: List<ReglaCategoria> = ReglasIniciales.reglas): Categoria? =
        Categorizador.aplicar(listOf(mov("m", IBERCAJA, "2026-10-02", centimos, texto, contraparte)), CUENTAS, emptyList(), reglas).single().categoria

    private fun comprobar(esperada: Categoria, vararg textos: String, centimos: Long = -2_345) {
        for (texto in textos) assertEquals("«$texto»", esperada, categoria(texto, centimos))
    }

    @Test
    fun supermercados() = comprobar(
        Categoria.SUPERMERCADO,
        "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA 02/10", "PAGO MOVIL EN LIDL ZARAGOZA",
        "COMPRA TARJ. 5402XXXX SABECO UTEBO", "COMPRA TARJ. 5402XXXX PANADERIA LA ESPIGA",
        "COMPRA TARJ. 5402XXXX FRUTERIA PEPE ZARAGOZA", "COMPRA TARJETA CARREFOUR MARKET 01/10", "PAGO MOVIL EN DIA %ESTRELLA",
    )

    @Test
    fun restaurantes() = comprobar(
        Categoria.RESTAURANTES,
        "PAGO MOVIL EN BAR LA ESQUINA", "COMPRA TARJ. 5402XXXX TELEPIZZA ZARAGOZA", "COMPRA INTERNET EN GLOVO",
        "COMPRA TARJ. 5402XXXX CAFETERIA EL RINCON", "PAGO MOVIL EN CAFE DEL MERCADO HOSPITALET",
        "COMPRA TARJ. 5402XXXX RESTAURANTE CASA PASCUAL", "COMPRA TARJ. 5402XXXX 100 MONTADITOS",
    )

    @Test
    fun transporteYViajes() = comprobar(
        Categoria.TRANSPORTE,
        "COMPRA TARJ. 5402XXXX REPSOL E.S. VIA HISPANIDAD", "COMPRA TARJ. 5402XXXX PLENOIL ZARAGOZA",
        "COMPRA TARJ. RENFE VIAJEROS", "PAGO MOVIL EN TRANVIA DE ZARAGOZA", "COMPRA INTERNET EN RYANAIR",
        "COMPRA TARJ. 5402XXXX HOTEL NH CALDERON", "COMPRA INTERNET EN BOOKING.COM", "PAGO MOVIL EN PARKING PILAR",
    )

    @Test
    fun hogarYSuministros() = comprobar(
        Categoria.HOGAR,
        "RECIBO IBERDROLA CLIENTES SAU", "RECIBO ENDESA ENERGIA", "RECIBO AGUAS DE ZARAGOZA",
        "RECIBO COMUNIDAD PROP. CALLE MAYOR 5", "TRANSFERENCIA A FAVOR DE JUAN PEREZ ALQUILER OCTUBRE",
        "RECIBO REPSOL LUZ Y GAS", "COMPRA TARJ. 5402XXXX LEROY MERLIN", "RECIBO GUARDERIA LOS PEQUES",
    )

    @Test
    fun telefonoYSuscripciones() {
        comprobar(Categoria.TELEFONO, "RECIBO MOVISTAR", "RECIBO DIGI SPAIN TELECOM", "ADEUDO SEPA VODAFONE ESPANA SAU 123456")
        comprobar(
            Categoria.SUSCRIPCIONES,
            "RECIBO MOVISTAR PLUS+", "PAYPAL *NETFLIX 35314369001", "COMPRA TARJ. SPOTIFY P1A2B3C4", "APPLE.COM/BILL",
            "COMPRA INTERNET EN AMAZON PRIME",
        )
    }

    @Test
    fun comprasYOcio() = comprobar(
        Categoria.COMPRAS,
        "COMPRA INTERNET EN AMAZON.ES", "AMZN MKTP ES", "COMPRA TARJ. ZARA ZARAGOZA", "COMPRA TARJ. 5402XXXX KIWOKO",
        "COMPRA TARJ. CINES PALAFOX", "COMPRA TARJ. 5402XXXX DECATHLON UTEBO",
    )

    @Test
    fun saludSegurosEImpuestos() {
        comprobar(
            Categoria.SALUD,
            "COMPRA TARJ. FARMACIA LDO PEREZ", "GIMNASIO DELICIAS CUOTA", "PELUQUERIA ANA",
            "COMPRA TARJ. 5402XXXX VETERINARIO SAN ANTON",
        )
        comprobar(Categoria.SEGUROS, "RECIBO MAPFRE SEGUROS", "RECIBO LINEA DIRECTA ASEGURADORA")
        comprobar(
            Categoria.IMPUESTOS,
            "RECIBO AYUNTAMIENTO DE ZARAGOZA IBI", "COMISION MANTENIMIENTO", "CUOTA ANUAL TARJETA",
            "LIQUIDACION INTERESES",
        )
    }

    @Test
    fun efectivoYBizum() {
        comprobar(Categoria.EFECTIVO, "REINTEGRO CAJERO IBERCAJA", "RETIRADA EFECTIVO CAJERO")
        comprobar(Categoria.BIZUM, "BIZUM A MARIA GIL CUMPLE")
        // El concepto del Bizum dice de qué es el gasto.
        comprobar(Categoria.RESTAURANTES, "BIZUM A MARIA GIL CENA VIERNES")
    }

    @Test
    fun ingresosSoloLoQueEntra() {
        comprobar(Categoria.NOMINA, "NOMINA OCTUBRE EMPRESA FICTICIA", centimos = 210_000)
        comprobar(Categoria.INTERESES, "LIQUIDACION INTERESES", centimos = 312)
        // Pagar la nómina de quien os ayuda en casa no es un ingreso.
        assertNotEquals(Categoria.NOMINA, categoria("TRANSFERENCIA NOMINA EMPLEADA HOGAR", -80_000))
        // Unos intereses de una hipoteca son de la hipoteca.
        assertEquals(Categoria.HOGAR, categoria("LIQUIDACION INTERESES PRESTAMO HIPOTECARIO", -45_000))
    }

    @Test
    fun palabrasQueNoSeConfundenConOtras() {
        // «alsa» no está en «SALSA», «zara» no está en «ZARAGOZA», «hospital» no está en «HOSPITALET», «consum» no está
        // en «CONSUMO» y «spar» no está en «SPARPLAN».
        assertNotEquals(Categoria.TRANSPORTE, categoria("COMPRA TARJ. SALSA JEANS"))
        assertNotEquals(Categoria.COMPRAS, categoria("COMPRA TARJ. CERAMICAS ZARAGOZA"))
        assertNotEquals(Categoria.SALUD, categoria("COMPRA TARJ. ARTESANIA HOSPITALET"))
        assertNotEquals(Categoria.SUPERMERCADO, categoria("RECIBO CONSUMO ELECTRICO PERIODO"))
        assertEquals(Categoria.INVERSION, categoria("Sparplan Ausführung"))
    }

    @Test
    fun inversionPorElTexto() {
        comprobar(
            Categoria.INVERSION,
            "Savings plan execution", "PLAN DE INVERSION MENSUAL", "COMPRA DE VALORES", "Buy trade IE00B4L5Y983 iShares Core MSCI World",
            "SUSCRIPCION DE FONDOS",
        )
        // Un ISIN con el dígito de control mal no es un ISIN.
        assertNotEquals(Categoria.INVERSION, categoria("REF IE00B4L5Y984 PEDIDO"))
        // Una entrada con un ISIN no es una inversión: es lo que vuelve de la cartera, y eso lo decide quien la marca.
        assertNotEquals(Categoria.INVERSION, categoria("Sell trade IE00B4L5Y983", 12_000))
    }

    @Test
    fun trConElTipoDeComercioYSinTexto() {
        val r = Categorizador.aplicar(
            listOf(
                mov("super", TR_P1, "2026-10-02", -3_210).copy(mcc = "5411"),
                mov("lidl", TR_P1, "2026-10-02", -1_450, contraparte = "LIDL"),
                mov("nada", TR_P1, "2026-10-03", -26_000),
            ),
            CUENTAS, emptyList(), ReglasIniciales.reglas,
        ).associateBy(Movimiento::id)
        assertEquals(Categoria.SUPERMERCADO, r.getValue("super").categoria)
        assertEquals(Categoria.SUPERMERCADO, r.getValue("lidl").categoria)
        // Lo único que se queda sin saber: un movimiento sin ningún texto ni dato del banco.
        assertEquals(Categoria.OTROS_GASTOS, r.getValue("nada").categoria)
    }

    @Test
    fun laOperacionDelBancoTambienLaLeenLasPalabras() {
        val m = mov("m", IBERCAJA, "2026-10-02", -5_620).copy(codigoBanco = "PMNT/IDDT: RECIBO IBERDROLA CLIENTES")
        val r = Categorizador.aplicar(listOf(m), CUENTAS, emptyList(), ReglasIniciales.reglas).single()
        assertEquals(Categoria.HOGAR, r.categoria)
        assertEquals(OrigenCategoria.REGLA, r.origenCategoria)
    }

    @Test
    fun unaPalabraVuestraLeGanaALaDeFabricaConLaMismaPalabra() {
        // Llega la de fábrica a un móvil que ya tenía «lidl» en compras: vale la vuestra.
        val vuestra = ReglaCategoria("propia-compras-lidl", "lidl", Categoria.COMPRAS, 600)
        assertEquals(Categoria.COMPRAS, categoria("PAGO MOVIL EN LIDL ZARAGOZA", reglas = ReglasIniciales.reglas + vuestra))
    }
}
