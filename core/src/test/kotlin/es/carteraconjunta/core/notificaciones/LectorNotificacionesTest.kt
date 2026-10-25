package es.carteraconjunta.core.notificaciones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.notificaciones.FuenteNotificacion.GOOGLE_WALLET
import es.carteraconjunta.core.notificaciones.FuenteNotificacion.TRADE_REPUBLIC
import es.carteraconjunta.core.notificaciones.TipoNotificacion.COMPRA
import es.carteraconjunta.core.notificaciones.TipoNotificacion.DEVOLUCION
import es.carteraconjunta.core.notificaciones.TipoNotificacion.DIVIDENDO
import es.carteraconjunta.core.notificaciones.TipoNotificacion.ENVIO
import es.carteraconjunta.core.notificaciones.TipoNotificacion.INGRESO
import es.carteraconjunta.core.notificaciones.TipoNotificacion.INTERESES
import es.carteraconjunta.core.notificaciones.TipoNotificacion.PAGO
import es.carteraconjunta.core.notificaciones.TipoNotificacion.PLAN
import es.carteraconjunta.core.notificaciones.TipoNotificacion.REDONDEO
import es.carteraconjunta.core.notificaciones.TipoNotificacion.RETIRADA
import es.carteraconjunta.core.notificaciones.TipoNotificacion.SAVEBACK
import es.carteraconjunta.core.notificaciones.TipoNotificacion.VENTA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** Los textos de las notificaciones, en español, inglés y alemán. Todos inventados: no se conocen los reales. */
class LectorNotificacionesTest {

    private fun leida(titulo: String?, texto: String?, fuente: FuenteNotificacion = TRADE_REPUBLIC): NotificacionLeida {
        val lectura = LectorNotificaciones.leer(fuente, titulo, texto)
        assertTrue("No se entiende: $titulo / $texto → $lectura", lectura is Lectura.Entendida)
        return (lectura as Lectura.Entendida).leida
    }

    private fun comprobar(titulo: String?, texto: String?, tipo: TipoNotificacion, centimos: Long, comercio: String?, moneda: String = "EUR") {
        val n = leida(titulo, texto)
        assertEquals("tipo de «$texto»", tipo, n.tipo)
        assertEquals("importe de «$texto»", Dinero(centimos), n.importe)
        assertEquals("moneda de «$texto»", moneda, n.moneda)
        assertEquals("comercio de «$texto»", comercio, n.comercio)
    }

    // ---- Pagos con tarjeta ----

    @Test
    fun pagosEnEspanol() {
        comprobar("Trade Republic", "Has pagado 12,50 € en MERCADONA", PAGO, 1_250, "MERCADONA")
        comprobar(null, "Pago con tarjeta · MERCADONA · -12,50 €", PAGO, 1_250, "MERCADONA")
        comprobar("Pago con tarjeta", "MERCADONA · -12,50 €", PAGO, 1_250, "MERCADONA")
        comprobar(null, "Has pagado 12,50 EUR en Café Plaza Mayor con tu tarjeta", PAGO, 1_250, "Café Plaza Mayor")
        comprobar(null, "Pago de 1.234,56 € en EL CORTE INGLES.", PAGO, 123_456, "EL CORTE INGLES")
        comprobar(null, "Pago con tarjeta en LA TAGLIATELLA: 31,90 €", PAGO, 3_190, "LA TAGLIATELLA")
        comprobar("Trade Republic", "−4,20 € · Panadería Ana", PAGO, 420, "Panadería Ana")
        // El formato de Trade Republic en España (octubre de 2026): el comercio de título y el pago en pasado simple.
        comprobar("Comercio Inventado", "Gastaste 21,78 € en Comercio Inventado", PAGO, 2_178, "Comercio Inventado")
        comprobar(null, "Pagaste 9,99 € en Tienda Inventada", PAGO, 999, "Tienda Inventada")
        comprobar(null, "Compraste 5,40 € en Librería Inventada", PAGO, 540, "Librería Inventada")
    }

    @Test
    fun elRestoEnPasadoSimple() {
        comprobar(null, "Recibiste 100,00 € de Luis Pérez", INGRESO, 10_000, "Luis Pérez")
        comprobar(null, "Enviaste 30,00 € a Marta", ENVIO, 3_000, "Marta")
        comprobar(null, "Sacaste 50,00 € en Cajero Sol", RETIRADA, 5_000, "Cajero Sol")
        comprobar(null, "Te devolvieron 12,50 € de Tienda Inventada", DEVOLUCION, 1_250, "Tienda Inventada")
    }

    @Test
    fun pagosEnAlemanEInglesConNumerosDeLasDosFormas() {
        comprobar(null, "Du hast 12,50 € bei REWE bezahlt", PAGO, 1_250, "REWE")
        comprobar("Kartenzahlung", "Kartenzahlung bei Lidl · 7,99 €", PAGO, 799, "Lidl")
        comprobar(null, "You paid €12.50 at Tesco Express.", PAGO, 1_250, "Tesco Express")
        comprobar(null, "You spent 1,234.50 EUR at IKEA", PAGO, 123_450, "IKEA")
        comprobar(null, "Card payment · Uber · -€8.40", PAGO, 840, "Uber")
    }

    @Test
    fun enOtraMonedaSeGuardaSuMonedaYConLosDosImportesValeElDeEuros() {
        comprobar(null, "Has pagado 20,00 $ en Starbucks Nueva York", PAGO, 2_000, "Starbucks Nueva York", moneda = "USD")
        comprobar(null, "You paid £3.20 at Pret A Manger", PAGO, 320, "Pret A Manger", moneda = "GBP")
        comprobar(null, "Has pagado 10,00 USD (9,21 €) en Walgreens", PAGO, 921, "Walgreens")
    }

    @Test
    fun googleWalletConElComercioDeTitulo() {
        val n = leida("MERCADONA", "12,50 € con Visa •••• 4821", GOOGLE_WALLET)
        assertEquals(PAGO, n.tipo)
        assertEquals(Dinero(1_250), n.importe)
        assertEquals("MERCADONA", n.comercio)
        assertEquals(GOOGLE_WALLET, n.fuente)
        assertEquals("Burger Gran Vía", leida("Burger Gran Vía", "€9.90 with Mastercard ••1234", GOOGLE_WALLET).comercio)
        assertEquals("Lidl", leida("Lidl", "7,99 € · Trade Republic Card", GOOGLE_WALLET).comercio)
    }

    @Test
    fun deGoogleWalletSeIgnoraLaTarjetaDeOtroBanco() {
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(GOOGLE_WALLET, "MERCADONA", "12,50 € con Ibercaja Visa ••1234"))
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(GOOGLE_WALLET, "Zara", "29,95 € · ING Mastercard"))
        // «ing» solo como palabra entera: «Booking» no es ING.
        assertTrue(LectorNotificaciones.leer(GOOGLE_WALLET, "Booking.com", "120,00 €") is Lectura.Entendida)
        // En Trade Republic no se mira: el comercio puede llamarse como un banco.
        assertTrue(LectorNotificaciones.leer(TRADE_REPUBLIC, null, "Has pagado 3,00 € en Cafetería Santander") is Lectura.Entendida)
    }

    // ---- Devoluciones, ingresos, transferencias, cajeros e intereses ----

    @Test
    fun devolucionesEnLosTresIdiomas() {
        comprobar(null, "Devolución de 12,50 € de ZARA", DEVOLUCION, 1_250, "ZARA")
        comprobar(null, "Has recibido un reembolso de 19,99 € de Amazon", DEVOLUCION, 1_999, "Amazon")
        comprobar(null, "Refund of €12.50 from Amazon", DEVOLUCION, 1_250, "Amazon")
        comprobar(null, "Erstattung: 12,50 € von Zalando", DEVOLUCION, 1_250, "Zalando")
        // Un pago con un + delante es lo que vuelve.
        comprobar(null, "Pago con tarjeta · DECATHLON · +25,00 €", DEVOLUCION, 2_500, "DECATHLON")
    }

    @Test
    fun ingresosEnviosCajerosEIntereses() {
        comprobar(null, "Has recibido 100,00 € de Luis Pérez", INGRESO, 10_000, "Luis Pérez")
        comprobar(null, "Du hast 50,00 € von Ana erhalten", INGRESO, 5_000, "Ana")
        comprobar(null, "Has enviado 30,00 € a Marta", ENVIO, 3_000, "Marta")
        comprobar(null, "Retirada de efectivo · 50,00 € · Cajero Sol", RETIRADA, 5_000, "Cajero Sol")
        comprobar(null, "Has recibido 3,12 € de intereses", INTERESES, 312, null)
        comprobar(null, "Zinsen: 3,12 € wurden gutgeschrieben", INTERESES, 312, null)
    }

    // ---- Planes, órdenes y lo demás de la cartera ----

    @Test
    fun planesDeInversion() {
        val es = leida(null, "Tu plan de inversión se ha ejecutado: 25,00 € en iShares Core MSCI World")
        assertEquals(PLAN, es.tipo)
        assertEquals(Dinero(2_500), es.importe)
        assertEquals("iShares Core MSCI World", es.comercio)
        assertNull(es.isin)

        val en = leida("Savings plan executed", "Your savings plan for iShares Core MSCI World (IE00B4L5Y983) was executed: €25.00")
        assertEquals(PLAN, en.tipo)
        assertEquals("IE00B4L5Y983", en.isin)
        assertEquals("iShares Core MSCI World", en.comercio)
        assertEquals(Dinero(2_500), en.importe)

        // «Plan de inversión ejecutado»: el «de» es el del plan; sin nombre del ETF, sin comercio (no «inversión»).
        val sinNombre = leida("Plan de inversión ejecutado", "Plan de inversión ejecutado: 30,00 €")
        assertEquals(PLAN, sinNombre.tipo)
        assertEquals(Dinero(3_000), sinNombre.importe)
        assertNull(sinNombre.comercio)
        assertEquals("Plan de inversión", ConceptoDeNotificacion.de(sinNombre))
        val conNombre = leida("Plan de inversión ejecutado", "Se han invertido 30,00 € en Core S&P 500")
        assertEquals("Core S&P 500", conNombre.comercio)
        val ahorro = leida(null, "Tu plan de ahorro de 30,00 € se ha ejecutado")
        assertEquals(PLAN, ahorro.tipo)
        assertEquals(Dinero(3_000), ahorro.importe)
        assertNull(ahorro.comercio)

        val de = leida(null, "Sparplan ausgeführt: 50,00 € in Vanguard FTSE All-World")
        assertEquals(PLAN, de.tipo)
        assertEquals("Vanguard FTSE All-World", de.comercio)
        assertEquals(Dinero(5_000), de.importe)
    }

    @Test
    fun ordenesConParticipacionesYPrecio() {
        val compra = leida(null, "Orden de compra ejecutada: 3 participaciones de Vanguard FTSE All-World a 105,20 €")
        assertEquals(COMPRA, compra.tipo)
        assertEquals(Dinero(31_560), compra.importe)
        assertEquals("Vanguard FTSE All-World", compra.comercio)
        assertEquals(0, BigDecimal("3").compareTo(compra.participaciones))
        assertEquals(0, BigDecimal("105.20").compareTo(compra.precio))

        val conTotal = leida(null, "Kauforder ausgeführt: 2 Stk. Apple zu 180,00 € · Gesamt: 361,00 €")
        assertEquals(COMPRA, conTotal.tipo)
        assertEquals(Dinero(36_100), conTotal.importe)
        assertEquals("Apple", conTotal.comercio)

        val venta = leida(null, "Orden de venta ejecutada: 1,5 participaciones de IE00B5BMR087 a 512,40 €")
        assertEquals(VENTA, venta.tipo)
        assertEquals("IE00B5BMR087", venta.isin)
        assertEquals(Dinero(76_860), venta.importe)

        val enIngles = leida(null, "Buy order executed: 4 shares of Amundi MSCI Emerging Markets at €5.10")
        assertEquals(COMPRA, enIngles.tipo)
        assertEquals(Dinero(2_040), enIngles.importe)
        assertEquals("Amundi MSCI Emerging Markets", enIngles.comercio)
    }

    @Test
    fun redondeoSavebackYDividendos() {
        assertEquals(REDONDEO, leida(null, "Redondeo invertido: 0,74 € en iShares Core MSCI World").tipo)
        assertEquals(SAVEBACK, leida(null, "Tu Saveback de 1,23 € se ha invertido").tipo)
        val dividendo = leida(null, "Dividendo de 4,56 € de Vanguard FTSE All-World")
        assertEquals(DIVIDENDO, dividendo.tipo)
        assertEquals(Dinero(456), dividendo.importe)
        assertEquals("Vanguard FTSE All-World", dividendo.comercio)
    }

    @Test
    fun soloCuentaElSavebackYaInvertido() {
        // Lo que la cartera puede apuntar como compra: dice que se ha invertido, con su importe.
        comprobar("Saveback", "Tu Saveback de 15,00 € se ha invertido en iShares Core MSCI World", SAVEBACK, 1_500, null)
        comprobar(null, "Your Saveback of €3.21 has been invested", SAVEBACK, 321, null)
        comprobar(null, "Dein Saveback von 3,21 € wurde investiert", SAVEBACK, 321, null)
        // Lo que se acumula o se invertirá más adelante aún no es una compra.
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, "Saveback", "Llevas 12,40 € de Saveback este mes"))
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, null, "Tu Saveback de 12,40 € se invertirá el 2 de noviembre"))
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, null, "Your Saveback of €12.40 will be invested next month"))
    }

    // ---- Lo que no se guarda y lo que no se entiende ----

    @Test
    fun loQueNoHaPasadoYLosAvisosSinDineroNoSeGuardan() {
        listOf(
            "Pago rechazado: 12,50 € en MERCADONA",
            "Payment declined: €12.50 at Tesco",
            "Tu orden de compra de Apple se ha cancelado",
            "Kartenzahlung abgelehnt: 12,50 € bei REWE",
            "Apple ha subido un 5 %: 180,00 €",
            "Tu informe de impuestos está listo",
            "Nuevo inicio de sesión en tu cuenta",
            "Bienvenido a Trade Republic",
        ).forEach { texto ->
            assertEquals(texto, Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, "Trade Republic", texto))
        }
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, null, null))
        assertEquals(Lectura.Ignorada, LectorNotificaciones.leer(TRADE_REPUBLIC, " ", ""))
    }

    @Test
    fun conUnImporteQueNoSeEntiendeSeQuedaConSuTexto() {
        val lectura = LectorNotificaciones.leer(TRADE_REPUBLIC, "Trade Republic", "Movimiento en tu cuenta: 12,50 €")
        assertEquals(Lectura.SinEntender("Trade Republic · Movimiento en tu cuenta: 12,50 €"), lectura)
        // Una devolución con un - delante no se sabe qué es.
        assertTrue(LectorNotificaciones.leer(TRADE_REPUBLIC, null, "Devolución · ZARA · -12,50 €") is Lectura.SinEntender)
        // Un plan sin importe: se sabe qué es, pero no con qué movimiento va. Su formato hace falta.
        assertEquals(
            Lectura.SinEntender("Tu plan de inversión se ha ejecutado"),
            LectorNotificaciones.leer(TRADE_REPUBLIC, null, "Tu plan de inversión se ha ejecutado"),
        )
    }
}
