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
 * inventados, con los formatos de los bancos: «COMPRA TARJ.», «PAGO MOVIL EN», «RECIBO», «TRANSF.», «BIZUM»… en
 * Ibercaja, y en la tarjeta de Trade Republic el comercio como contraparte, sin concepto, con el código de un pago con
 * tarjeta y a veces su tipo de comercio.
 */
class ExtractosEspanolesTest {

    private fun categoria(texto: String, centimos: Long = -2_345, contraparte: String? = null, reglas: List<ReglaCategoria> = ReglasIniciales.reglas): Categoria? =
        Categorizador.aplicar(listOf(mov("m", IBERCAJA, "2026-10-02", centimos, texto, contraparte)), CUENTAS, emptyList(), reglas).single().categoria

    /** Un pago con la tarjeta de Trade Republic: sin concepto, con el comercio como contraparte. */
    private fun tarjetaTr(comercio: String, mcc: String? = null, centimos: Long = -2_345): Categoria? {
        val m = mov("m", TR_P1, "2026-10-02", centimos, contraparte = comercio).copy(mcc = mcc, codigoBanco = "CCRD: Kartentransaktion")
        return Categorizador.aplicar(listOf(m), CUENTAS, emptyList(), ReglasIniciales.reglas).single().categoria
    }

    private fun comprobar(esperada: Categoria, vararg textos: String, centimos: Long = -2_345) {
        for (texto in textos) assertEquals("«$texto»", esperada, categoria(texto, centimos))
    }

    private fun comprobarTr(esperada: Categoria, vararg comercios: String) {
        for (comercio in comercios) assertEquals("Trade Republic «$comercio»", esperada, tarjetaTr(comercio))
    }

    @Test
    fun supermercados() {
        comprobar(
            Categoria.SUPERMERCADO,
            "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA 02/10", "PAGO MOVIL EN LIDL ZARAGOZA",
            "COMPRA TARJ. 5402XXXX SABECO UTEBO", "COMPRA TARJ. 5402XXXX PANADERIA LA ESPIGA",
            "COMPRA TARJ. 5402XXXX FRUTERIA PEPE ZARAGOZA", "COMPRA TARJETA CARREFOUR MARKET 01/10", "PAGO MOVIL EN DIA %ESTRELLA",
        )
        comprobarTr(Categoria.SUPERMERCADO, "MERCADONA", "ALCAMPO SA", "ALDI UTEBO", "BM SUPERMERCADOS", "ALIMERKA OVIEDO")
    }

    @Test
    fun restaurantes() {
        comprobar(
            Categoria.RESTAURANTES,
            "PAGO MOVIL EN BAR LA ESQUINA", "COMPRA TARJ. 5402XXXX TELEPIZZA ZARAGOZA", "COMPRA INTERNET EN GLOVO",
            "COMPRA TARJ. 5402XXXX CAFETERIA EL RINCON", "PAGO MOVIL EN CAFE DEL MERCADO HOSPITALET",
            "COMPRA TARJ. 5402XXXX RESTAURANTE CASA PASCUAL", "COMPRA TARJ. 5402XXXX 100 MONTADITOS",
        )
        comprobarTr(Categoria.RESTAURANTES, "UBER EATS", "JUST EAT ES", "GOIKO GRILL", "PANS & COMPANY", "TGB ZARAGOZA")
    }

    @Test
    fun transporte() {
        comprobar(
            Categoria.TRANSPORTE,
            "COMPRA TARJ. RENFE VIAJEROS", "PAGO MOVIL EN TRANVIA DE ZARAGOZA", "COMPRA TARJ. 5402XXXX ALSA GRUPO",
            "PAGO MOVIL EN TAXI 1234 ZARAGOZA", "COMPRA INTERNET EN CABIFY", "COMPRA TARJ. METRO DE MADRID",
        )
        comprobarTr(Categoria.TRANSPORTE, "UBER *TRIP", "BOLT.EU", "FREENOW", "OUIGO ESPANA", "IRYO", "BICIMAD")
    }

    @Test
    fun coche() {
        comprobar(
            Categoria.COCHE,
            "COMPRA TARJ. 5402XXXX REPSOL E.S. VIA HISPANIDAD", "COMPRA TARJ. 5402XXXX PLENOIL ZARAGOZA",
            "PAGO MOVIL EN PARKING PILAR", "COMPRA TARJ. 5402XXXX ESTACION DE SERVICIO CARREFOUR", "RECIBO VIA-T AUTOPISTAS",
            "COMPRA TARJ. 5402XXXX ITV APPLUS ZARAGOZA", "COMPRA TARJ. NORAUTO PUERTO VENECIA", "PAGO MOVIL EN EASYPARK",
            "RECIBO ALQUILER PLAZA DE GARAJE OCTUBRE",
        )
        comprobarTr(Categoria.COCHE, "CEPSA ESTACION", "BALLENOIL", "TELPARK", "MIDAS TALLER", "IONITY", "AUTOLAVADO EL SOL")
    }

    @Test
    fun viajes() {
        comprobar(
            Categoria.VIAJES,
            "COMPRA INTERNET EN RYANAIR", "COMPRA TARJ. 5402XXXX HOTEL NH CALDERON", "COMPRA INTERNET EN BOOKING.COM",
            "COMPRA INTERNET EN AIRBNB * HMXY", "COMPRA TARJ. VUELING AIRLINES", "COMPRA INTERNET EN EDREAMS",
            "COMPRA TARJ. 5402XXXX EUROPCAR AEROPUERTO", "COMPRA TARJ. VIAJES EL CORTE INGLES",
        )
        comprobarTr(Categoria.VIAJES, "IBERIA LAE SA", "MELIA HOTELS", "SIXT RENT A CAR", "EXPEDIA", "BALEARIA", "HILTON MADRID")
    }

    @Test
    fun viviendaLuzAguaYGasYHogar() {
        comprobar(
            Categoria.VIVIENDA,
            "RECIBO COMUNIDAD PROP. CALLE MAYOR 5", "TRANSFERENCIA A FAVOR DE JUAN PEREZ ALQUILER OCTUBRE",
            "RECIBO CUOTA HIPOTECA PRESTAMO 1234", "RECIBO ADMINISTRACION DE FINCAS LOPEZ", "TRANSF. DERRAMA ASCENSOR",
        )
        comprobar(
            Categoria.SUMINISTROS,
            "RECIBO IBERDROLA CLIENTES SAU", "RECIBO ENDESA ENERGIA", "RECIBO AGUAS DE ZARAGOZA", "RECIBO REPSOL LUZ Y GAS",
            "RECIBO NATURGY IBERIA", "RECIBO HOLALUZ CLIDOM", "RECIBO OCTOPUS ENERGY ESPANA", "RECIBO CANAL DE ISABEL II",
            "RECIBO AQUALIA", "RECIBO TOTALENERGIES CLIENTES",
        )
        comprobar(
            Categoria.HOGAR,
            "COMPRA TARJ. 5402XXXX LEROY MERLIN", "COMPRA TARJ. 5402XXXX IKEA ZARAGOZA", "COMPRA TARJ. BRICOMART",
            "COMPRA TARJ. 5402XXXX BRICO DEPOT", "COMPRA TARJ. CONFORAMA", "COMPRA TARJ. 5402XXXX ZARA HOME",
            "TRANSF. A FAVOR DE ROSA EMPLEADA DE HOGAR",
        )
        comprobarTr(Categoria.HOGAR, "IKEA", "BAUHAUS", "JYSK", "MAISONS DU MONDE", "FLYING TIGER")
    }

    @Test
    fun telefonoYSuscripciones() {
        comprobar(Categoria.TELEFONO, "RECIBO MOVISTAR", "RECIBO DIGI SPAIN TELECOM", "ADEUDO SEPA VODAFONE ESPANA SAU 123456")
        comprobar(
            Categoria.SUSCRIPCIONES,
            "RECIBO MOVISTAR PLUS+", "PAYPAL *NETFLIX 35314369001", "COMPRA TARJ. SPOTIFY P1A2B3C4", "APPLE.COM/BILL",
            "COMPRA INTERNET EN AMAZON PRIME", "COMPRA INTERNET EN PLAYSTATION PLUS",
        )
        comprobarTr(Categoria.SUSCRIPCIONES, "NETFLIX.COM", "DISNEY PLUS", "HBO MAX", "OPENAI *CHATGPT", "GOOGLE ONE")
    }

    @Test
    fun ropaYCalzado() {
        comprobar(
            Categoria.ROPA,
            "COMPRA TARJ. ZARA ZARAGOZA", "COMPRA TARJ. 5402XXXX BERSHKA PUERTO VENECIA", "PAGO MOVIL EN PRIMARK",
            "COMPRA INTERNET EN ZALANDO", "COMPRA TARJ. 5402XXXX MASSIMO DUTTI", "COMPRA TARJ. FOOT LOCKER", "COMPRA TARJ. H&M",
            "COMPRA INTERNET EN VINTED", "COMPRA TARJ. 5402XXXX ZAPATERIA LA BOTA",
        )
        comprobarTr(Categoria.ROPA, "MANGO", "PULL&BEAR", "STRADIVARIUS", "LEFTIES", "KIABI", "SPRINGFIELD", "UNIQLO")
    }

    @Test
    fun compras() {
        comprobar(
            Categoria.COMPRAS,
            "COMPRA INTERNET EN AMAZON.ES", "AMZN MKTP ES", "COMPRA TARJ. 5402XXXX MEDIA MARKT", "COMPRA TARJ. EL CORTE INGLES",
            "COMPRA INTERNET EN ALIEXPRESS", "COMPRA TARJ. 5402XXXX FNAC",
        )
        comprobarTr(Categoria.COMPRAS, "AMAZON.ES", "TEMU.COM", "PCCOMPONENTES", "WORTEN", "WALLAPOP")
    }

    @Test
    fun cuidadoPersonal() {
        comprobar(
            Categoria.CUIDADO_PERSONAL,
            "PELUQUERIA ANA", "COMPRA TARJ. 5402XXXX DRUNI ZARAGOZA", "PAGO MOVIL EN PRIMOR", "COMPRA TARJ. SEPHORA",
            "COMPRA TARJ. 5402XXXX BARBERIA EL TUPE", "COMPRA TARJ. CENTRO DE ESTETICA LUNA", "COMPRA TARJ. RITUALS",
        )
        comprobarTr(Categoria.CUIDADO_PERSONAL, "DOUGLAS", "KIKO MILANO", "MARCO ALDANY", "LUSH", "YVES ROCHER")
    }

    @Test
    fun deporte() {
        comprobar(
            Categoria.DEPORTE,
            "GIMNASIO DELICIAS CUOTA", "RECIBO BASIC-FIT SPAIN", "COMPRA TARJ. 5402XXXX DECATHLON UTEBO", "RECIBO ALTAFIT",
            "PAGO MOVIL EN PLAYTOMIC", "RECIBO GO FIT", "COMPRA TARJ. SPRINTER", "RECIBO CLUB DEPORTIVO EL OLIVAR",
        )
        comprobarTr(Categoria.DEPORTE, "MCFIT", "VIVAGYM", "FORUM SPORT", "ANYTIME FITNESS", "DIR CLUB", "INTERSPORT")
    }

    @Test
    fun ocio() {
        comprobar(
            Categoria.OCIO,
            "COMPRA TARJ. CINES PALAFOX", "COMPRA INTERNET EN TICKETMASTER", "COMPRA TARJ. 5402XXXX YELMO CINES",
            "COMPRA INTERNET EN ENTRADAS.COM", "PAGO MOVIL EN LOTERIAS Y APUESTAS DEL ESTADO", "COMPRA TARJ. CUPON ONCE",
            "COMPRA INTERNET EN STEAM", "COMPRA TARJ. MUSEO PABLO SERRANO", "COMPRA TARJ. 5402XXXX CASA DEL LIBRO",
        )
        comprobarTr(Categoria.OCIO, "CINESA", "KINEPOLIS", "FEVER", "PLAYSTATION NETWORK", "NINTENDO", "BET365", "CODERE")
    }

    @Test
    fun saludMascotasYEducacion() {
        comprobar(
            Categoria.SALUD,
            "COMPRA TARJ. FARMACIA LDO PEREZ", "RECIBO SANITAS", "COMPRA TARJ. 5402XXXX CLINICA DENTAL SONRISA",
            "COMPRA TARJ. OPTICA UNIVERSITARIA", "TRANSF. FISIOTERAPIA PEREZ", "COMPRA TARJ. PARAFARMACIA",
        )
        comprobar(
            Categoria.MASCOTAS,
            "COMPRA TARJ. 5402XXXX VETERINARIO SAN ANTON", "COMPRA TARJ. 5402XXXX KIWOKO", "COMPRA INTERNET EN ZOOPLUS",
            "COMPRA TARJ. TIENDANIMAL", "COMPRA TARJ. CLINICA VETERINARIA LOS GATOS", "COMPRA TARJ. PELUQUERIA CANINA GUAU",
            "RECIBO SEGURO MASCOTA BARKIBU",
        )
        comprobarTr(Categoria.MASCOTAS, "MISCOTA", "MAXI ZOO", "HOSPITAL VETERINARIO", "TIENDA DE ANIMALES PIPO", "BITIBA")
        comprobar(
            Categoria.EDUCACION,
            "RECIBO GUARDERIA LOS PEQUES", "RECIBO ESCUELA INFANTIL EL SOL", "RECIBO COLEGIO SANTA ANA", "COMPRA TARJ. AUTOESCUELA PEREZ",
            "COMPRA INTERNET EN UDEMY", "TRANSF. MATRICULA UNIVERSIDAD DE ZARAGOZA", "RECIBO ACADEMIA DE INGLES",
        )
        comprobarTr(Categoria.EDUCACION, "COURSERA", "DOMESTIKA", "UNED", "PAPELERIA LA PLUMA", "ABACUS COOP")
    }

    @Test
    fun regalosYDonaciones() {
        comprobar(
            Categoria.REGALOS,
            "RECIBO CRUZ ROJA ESPANOLA", "RECIBO CARITAS DIOCESANA", "RECIBO UNICEF COMITE ESPANOL", "COMPRA TARJ. FLORISTERIA LAS ROSAS",
            "COMPRA INTERNET EN INTERFLORA", "RECIBO MEDICOS SIN FRONTERAS",
        )
        comprobarTr(Categoria.REGALOS, "SAVE THE CHILDREN", "GREENPEACE", "SMARTBOX", "FLORISTERIA JAZMIN", "INTERMON OXFAM")
    }

    @Test
    fun segurosImpuestosYComisiones() {
        comprobar(Categoria.SEGUROS, "RECIBO MAPFRE SEGUROS", "RECIBO LINEA DIRECTA ASEGURADORA", "RECIBO SEGURO HOGAR CASER")
        comprobar(
            Categoria.IMPUESTOS,
            "RECIBO AYUNTAMIENTO DE ZARAGOZA IBI", "AGENCIA TRIBUTARIA MODELO 100", "RECIBO IMPUESTO DE CIRCULACION",
            "DGT TASA PERMISO", "RECIBO TASA DE BASURAS", "TGSS CUOTA AUTONOMO",
        )
        comprobar(
            Categoria.COMISIONES,
            "COMISION MANTENIMIENTO", "CUOTA ANUAL TARJETA", "LIQUIDACION INTERESES", "COMISION POR DESCUBIERTO",
            "INTERESES DEUDORES", "GASTOS DE RECLAMACION POSICION DEUDORA",
        )
    }

    @Test
    fun efectivoYBizum() {
        comprobar(Categoria.EFECTIVO, "REINTEGRO CAJERO IBERCAJA", "RETIRADA EFECTIVO CAJERO")
        comprobar(Categoria.BIZUM, "BIZUM A MARIA GIL CUMPLE")
        // Todo Bizum va a Bizum, diga lo que diga su concepto.
        comprobar(Categoria.BIZUM, "BIZUM A MARIA GIL CENA VIERNES", "BIZUM A ANA GIL REGALO BODA")
    }

    @Test
    fun ingresosSoloLoQueEntra() {
        comprobar(Categoria.NOMINA, "NOMINA OCTUBRE EMPRESA FICTICIA", centimos = 210_000)
        comprobar(Categoria.INTERESES, "LIQUIDACION INTERESES", "DIVIDENDO ACCIONES", centimos = 312)
        // Una nómina de una cadena de supermercados es una nómina.
        comprobar(Categoria.NOMINA, "TRANSF. NOMINA MERCADONA SA", centimos = 150_000)
        // Pagar la nómina de quien os ayuda en casa no es un ingreso.
        assertNotEquals(Categoria.NOMINA, categoria("TRANSFERENCIA NOMINA EMPLEADA HOGAR", -80_000))
        // Unos intereses de una hipoteca son de la hipoteca.
        assertEquals(Categoria.VIVIENDA, categoria("LIQUIDACION INTERESES PRESTAMO HIPOTECARIO", -45_000))
    }

    @Test
    fun ayudasYPrestaciones() {
        comprobar(
            Categoria.AYUDAS,
            "TRANSF. SEPE PRESTACION DESEMPLEO", "INSS PRESTACION NACIMIENTO Y CUIDADO", "ABONO SEGURIDAD SOCIAL PRESTACION",
            "TRANSF. INGRESO MINIMO VITAL", "TRANSF. BECA MINISTERIO EDUCACION", "TRANSF. BONO ALQUILER JOVEN",
            centimos = 95_000,
        )
        // La Seguridad Social que se paga (la cuota de autónomos) es un impuesto, no una ayuda.
        assertEquals(Categoria.IMPUESTOS, categoria("RECIBO SEGURIDAD SOCIAL CUOTA", -29_400))
    }

    @Test
    fun ventas() {
        comprobar(
            Categoria.VENTAS,
            "TRANSF. DE WALLAPOP SL", "TRANSF. VINTED UAB PAGO", "TRANSFERENCIA DE MILANUNCIOS", "ABONO EBAY VENTA",
            "TRANSF. CASH CONVERTERS",
            centimos = 4_500,
        )
        // Lo mismo, si sale, es una compra.
        assertEquals(Categoria.COMPRAS, categoria("COMPRA TARJ. WALLAPOP", -4_500))
        assertEquals(Categoria.ROPA, categoria("COMPRA INTERNET EN VINTED", -2_500))
    }

    @Test
    fun palabrasQueNoSeConfundenConOtras() {
        // «alsa» no está en «SALSA», «zara» no está en «ZARAGOZA», «hospital» no está en «HOSPITALET», «consum» no está
        // en «CONSUMO», «spar» no está en «SPARPLAN», «opera» no está en «OPERACION», «curso» no está en «RECURSOS» y
        // «ropa» no está en «EUROPA».
        assertNotEquals(Categoria.TRANSPORTE, categoria("COMPRA TARJ. SALSA JEANS"))
        assertNotEquals(Categoria.ROPA, categoria("COMPRA TARJ. CERAMICAS ZARAGOZA"))
        assertNotEquals(Categoria.SALUD, categoria("COMPRA TARJ. ARTESANIA HOSPITALET"))
        assertNotEquals(Categoria.SUPERMERCADO, categoria("RECIBO CONSUMO ELECTRICO PERIODO"))
        assertEquals(Categoria.INVERSION, categoria("Sparplan Ausführung"))
        assertNotEquals(Categoria.OCIO, categoria("TRANSF. OPERACION 1234"))
        assertNotEquals(Categoria.EDUCACION, categoria("TRANSF. RECURSOS HUMANOS"))
        assertEquals(Categoria.VIAJES, categoria("COMPRA INTERNET EN AIR EUROPA"))
        assertNotEquals(Categoria.EDUCACION, categoria("COMPRA TARJ. MASTERCARD 1234 FERRETERIA PEPE"))
    }

    /**
     * Palabras cortas que iban dentro de apellidos, pueblos y palabras corrientes: «agua» en «AGUADO» o «AGUADULCE»,
     * «mueble» en «INMUEBLES» (el IBI), «interes» en «INTERESANTE», «dental» en «ACCIDENTAL», «aldi» en «VALDIVIA»,
     * «ocine» en «COCINEROS» y «nomina» en «CHEQUE NOMINATIVO». Ahora solo cuentan enteras, y lo que decían sigue igual.
     */
    @Test
    fun palabrasCortasQueIbanDentroDeApellidosYPueblos() {
        assertEquals(Categoria.SALUD, categoria("COMPRA TARJ. 5402XXXXXXXX1234 FARMACIA LOPEZ AGUADULCE"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE MARIA AGUADO PEREZ"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE MARTA AGUAYO"))
        assertEquals(Categoria.IMPUESTOS, categoria("RECIBO AYTO ZARAGOZA IMP BIENES INMUEBLES"))
        assertEquals(Categoria.OTROS_INGRESOS, categoria("TRANSFERENCIA DE ROSA INTERESANTE", centimos = 5_000))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE REPARACIONES ACCIDENTAL SL"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE LUIS VALDIVIA"))
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE LOS COCINEROS SL"))
        assertEquals(Categoria.OTROS_INGRESOS, categoria("INGRESO CHEQUE NOMINATIVO", centimos = 50_000))

        // Lo que de verdad es eso sigue en su sitio.
        comprobar(Categoria.SUMINISTROS, "RECIBO AGUA ZARAGOZA", "RECIBO AGUAS MUNICIPALES DE VIGO", "RECIBO AGUAS DE ZARAGOZA")
        comprobar(Categoria.HOGAR, "COMPRA TARJ. 5402XXXX MUEBLES LA FABRICA", "COMPRA TARJ. 5402XXXX MUEBLERIA PEPE")
        comprobar(Categoria.SALUD, "COMPRA TARJ. 5402XXXX CLINICA DENTAL SONRISA")
        comprobar(Categoria.SUPERMERCADO, "COMPRA TARJ. 5402XXXX ALDI UTEBO")
        comprobar(Categoria.OCIO, "COMPRA TARJ. 5402XXXX OCINE ZARAGOZA")
        comprobar(Categoria.NOMINA, "NOMINA OCTUBRE EMPRESA INVENTADA SL", "ABONO NOMINAS", centimos = 180_000)
        comprobar(Categoria.INTERESES, "LIQUIDACION INTERES CUENTA", centimos = 120)
    }

    @Test
    fun laMasLargaGana() {
        // «repsol luz» (luz, agua y gas) a «repsol» (coche), «zara home» (hogar) a «zara» (ropa), «seguro mascota»
        // (mascotas) a «seguro» (seguros), «clinica veterinaria» (mascotas) a «clinica» (salud).
        comprobar(Categoria.SUMINISTROS, "RECIBO REPSOL LUZ Y GAS")
        comprobar(Categoria.COCHE, "COMPRA TARJ. REPSOL ESTACION")
        comprobar(Categoria.HOGAR, "COMPRA TARJ. ZARA HOME")
        comprobar(Categoria.MASCOTAS, "RECIBO SEGURO MASCOTA", "COMPRA TARJ. CLINICA VETERINARIA")
        comprobar(Categoria.SUSCRIPCIONES, "COMPRA INTERNET EN PLAYSTATION PLUS")
        comprobar(Categoria.OCIO, "COMPRA INTERNET EN PLAYSTATION STORE")
    }

    @Test
    fun unPagoConTarjetaEnUnComercioQueNoSeConoceEsUnaCompra() {
        comprobar(Categoria.COMPRAS, "COMPRA TARJ. 5402XXXX ARTESANIA EL TORNO", "PAGO MOVIL EN LA TIENDITA DE LUCIA")
        assertEquals(Categoria.COMPRAS, tarjetaTr("ARTESANIA EL TORNO"))
        // Una transferencia a alguien, sin más, no dice de qué es.
        assertEquals(Categoria.OTROS_GASTOS, categoria("TRANSFERENCIA A FAVOR DE JUAN PEREZ"))
        // Una entrada no es una compra.
        assertEquals(Categoria.OTROS_INGRESOS, categoria("TRANSFERENCIA DE JUAN PEREZ", 5_000))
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
        // Una entrada con un ISIN, o que dice que es una venta, es lo que vuelve de la cartera: inversión, no un ingreso.
        assertEquals(Categoria.INVERSION, categoria("Sell trade IE00B4L5Y983", 12_000))
        assertEquals(Categoria.INVERSION, categoria("Venta de valores · IE00B4L5Y983 iShares Core MSCI World", 50_000))
        assertEquals(Categoria.INVERSION, categoria("WERTPAPIERVERKAUF", 50_000))
        // Un dividendo con su ISIN es un dividendo.
        assertEquals(Categoria.INTERESES, categoria("Dividendo · US0378331005 Apple", 321))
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

    /** Los tipos de comercio de *Categorías* en docs/PLAN.md, cada uno con su categoría, en un pago de Trade Republic. */
    @Test
    fun cadaTipoDeComercioVaASuCategoria() {
        val esperadas = mapOf(
            Categoria.MASCOTAS to listOf("0742", "5995"),
            Categoria.OCIO to listOf("7832", "7922", "7929", "7991", "7995", "7996", "7998", "7999"),
            Categoria.VIAJES to listOf("3000", "3100", "3350", "3351", "3500", "3501", "3999", "4511", "4722", "7011", "7512"),
            Categoria.COCHE to listOf("5541", "5542", "5172", "7523", "4784", "7538", "7542", "5533"),
            Categoria.TRANSPORTE to listOf("4111", "4112", "4121", "4131"),
            Categoria.ROPA to listOf("5651", "5661", "5691", "5699", "5611", "5621", "5641"),
            Categoria.CUIDADO_PERSONAL to listOf("7230", "7298", "5977"),
            Categoria.DEPORTE to listOf("7997", "5941", "7941"),
            Categoria.EDUCACION to listOf("8211", "8220", "8241", "8244", "8249", "8299", "8351", "5943"),
            Categoria.REGALOS to listOf("8398", "8661", "5992"),
            Categoria.SUMINISTROS to listOf("4900"),
            Categoria.HOGAR to listOf("5712", "5200", "5251", "5211", "5722", "5719", "7349"),
            Categoria.VIVIENDA to listOf("6513"),
            Categoria.SUPERMERCADO to listOf("5411"),
            Categoria.RESTAURANTES to listOf("5812", "5814"),
            Categoria.SALUD to listOf("5912", "8011"),
            Categoria.EFECTIVO to listOf("6011"),
        )
        for ((categoria, codigos) in esperadas) for (mcc in codigos) {
            val m = mov("m", TR_P1, "2026-10-02", -1_999).copy(mcc = mcc)
            val r = Categorizador.aplicar(listOf(m), CUENTAS, emptyList(), ReglasIniciales.reglas).single()
            assertEquals("MCC $mcc", categoria, r.categoria)
            assertEquals("MCC $mcc", OrigenCategoria.AUTO, r.origenCategoria)
        }
    }

    @Test
    fun laOperacionDelBancoTambienLaLeenLasPalabras() {
        val m = mov("m", IBERCAJA, "2026-10-02", -5_620).copy(codigoBanco = "PMNT/IDDT: RECIBO IBERDROLA CLIENTES")
        val r = Categorizador.aplicar(listOf(m), CUENTAS, emptyList(), ReglasIniciales.reglas).single()
        assertEquals(Categoria.SUMINISTROS, r.categoria)
        assertEquals(OrigenCategoria.REGLA, r.origenCategoria)
    }

    @Test
    fun unaPalabraVuestraLeGanaALaDeFabricaConLaMismaPalabra() {
        // Llega la de fábrica a un móvil que ya tenía «lidl» en compras: vale la vuestra.
        val vuestra = ReglaCategoria("propia-compras-lidl", "lidl", Categoria.COMPRAS, 600)
        assertEquals(Categoria.COMPRAS, categoria("PAGO MOVIL EN LIDL ZARAGOZA", reglas = ReglasIniciales.reglas + vuestra))
    }
}
