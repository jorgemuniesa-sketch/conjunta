package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Las 23 columnas de la exportación oficial de Trade Republic, con datos inventados. */
class ConceptoDeCsvTest {

    private val cabecera = "datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,currency," +
        "original_amount,original_currency,fx_rate,description,transaction_id,counterparty_name,counterparty_iban,payment_reference,mcc_code"

    private var n = 0

    private fun fila(
        tipo: String, importe: String, nombre: String = "", descripcion: String = "", categoria: String = "CASH", isin: String = "",
        participaciones: String = "", precio: String = "", comision: String = "", contraparte: String = "", iban: String = "",
        referencia: String = "", mcc: String = "",
    ): String {
        n++
        return listOf(
            "2026-10-05T17:42:09.771204Z", "2026-10-05", "DEFAULT", categoria, tipo, "", nombre, isin, participaciones, precio, importe, comision, "", "EUR",
            "", "", "", descripcion, "t-$n", contraparte, iban, referencia, mcc,
        ).joinToString(",") { "\"$it\"" }
    }

    private fun leida(fila: String): FilaEfectivo =
        CsvTradeRepublic.filasEfectivo(CsvTradeRepublic.leer("$cabecera\n$fila", Persona.P1).operaciones).single()

    private fun concepto(fila: String) = leida(fila).descripcion

    @Test
    fun unPagoConTarjetaDiceElComercioYSuTipo() {
        val f = leida(fila("CARD_TRANSACTION", "-6.400000", nombre = "PANADERIA INVENTADA", descripcion = "PANADERIA INVENTADA", mcc = "5462"))
        assertEquals("Pago con tarjeta · PANADERIA INVENTADA", f.descripcion)
        assertEquals("5462", f.mcc)
        assertNull(f.contraparte)
        assertEquals("Pago con tarjeta · CAFE DE LISBOA", concepto(fila("CARD_TRANSACTION_INTERNATIONAL", "-3.10", nombre = "CAFE DE LISBOA")))
        assertEquals("Devolución · ZARA", concepto(fila("CARD_TRANSACTION", "20.00", nombre = "ZARA", mcc = "5651")))
        // En un cajero no se compra nada.
        assertEquals("Retirada de efectivo · CAJERO INVENTADO", concepto(fila("CARD_TRANSACTION", "-50.00", nombre = "CAJERO INVENTADO", mcc = "6011")))
        // Lo que cobra Trade Republic por la tarjeta no es un comercio.
        assertEquals("Card ordering fee", concepto(fila("CARD_ORDERING_FEE", "", comision = "-5.00", descripcion = "Card ordering fee")))
    }

    @Test
    fun unaTransferenciaDiceAQuienYDaSuCuentaAparte() {
        val sale = leida(fila("TRANSFER_OUT", "-53.000000", descripcion = "Outgoing transfer for Marta Inventada (ES9121000418450200051332)"))
        assertEquals("Transferencia enviada · Marta Inventada", sale.descripcion)
        assertEquals("Marta Inventada", sale.contraparte)
        assertEquals("ES91 2100 0418 4502 0005 1332", sale.cuentaOtraParte)

        val entra = leida(fila("TRANSFER_INSTANT_INBOUND", "10.00", descripcion = "Incoming transfer from Marta Inventada", iban = "ES9121000418450200051332", referencia = "Cena del jueves"))
        assertEquals("Transferencia recibida · Marta Inventada · Cena del jueves", entra.descripcion)
        assertEquals("ES91 2100 0418 4502 0005 1332", entra.cuentaOtraParte)

        assertEquals("Bizum enviado · Marta Inventada", concepto(fila("TRANSFER_OUT", "-12.00", descripcion = "Bizum", contraparte = "Marta Inventada")))
        assertEquals("Bizum enviado · Marta Inventada", concepto(fila("TRANSFER_OUT", "-12.00", descripcion = "Bizum to Marta Inventada")))
        // Como lo escribe el extracto en PDF: la cuenta delante del nombre, o sola.
        val delante = leida(fila("TRANSFER_OUT", "-53.00", descripcion = "Outgoing transfer for ES9121000418450200051332 Marta Inventada"))
        assertEquals("Transferencia enviada · Marta Inventada" to "ES91 2100 0418 4502 0005 1332", delante.descripcion to delante.cuentaOtraParte)
        val sola = leida(fila("TRANSFER_IN", "53.00", descripcion = "Incoming transfer from ES9121000418450200051332"))
        assertEquals("Transferencia recibida" to "ES91 2100 0418 4502 0005 1332", sola.descripcion to sola.cuentaOtraParte)
        // Sin nombre se deja lo que dice el CSV.
        assertEquals("Card Top up with ****1234", concepto(fila("CUSTOMER_INPAYMENT", "10.10", descripcion = "Card Top up with ****1234", comision = "-0.10")))
    }

    @Test
    fun lasInversionesDicenSuEtfYSusCifras() {
        val plan = concepto(
            fila(
                "BUY", "-50.00", nombre = "Core MSCI World", categoria = "TRADING", isin = WORLD, participaciones = "0.6297700000", precio = "79.39",
                descripcion = "Savings plan execution $WORLD iShares Core MSCI World quantity: 0.629770",
            ),
        )
        assertEquals("Plan de inversión · $WORLD Core MSCI World, 0,62977 participaciones a 79,39 €", plan)
        val compra = fila("BUY", "-100.00", categoria = "TRADING", isin = WORLD, participaciones = "1", precio = "100", comision = "-1.00", descripcion = "Buy trade $WORLD")
        assertEquals("Compra de valores · $WORLD, 1 participaciones a 100 €", concepto(compra))
        val venta = fila("SELL", "110.00", categoria = "TRADING", isin = WORLD, participaciones = "-1", precio = "110", comision = "-1.00")
        assertEquals("Venta de valores · $WORLD, 1 participaciones a 110 €", concepto(venta))
        val redondeo = fila("BUY", "-0.60", categoria = "TRADING", isin = WORLD, participaciones = "0.006", precio = "100", descripcion = "Round up execution")
        assertEquals("Redondeo del plan de inversión · $WORLD, 0,006 participaciones a 100 €", concepto(redondeo))
        assertEquals("Intereses de Trade Republic", concepto(fila("INTEREST_PAYMENT", "1.23", descripcion = "Interest payment")))
        assertEquals("Dividendo · $WORLD Core MSCI World", concepto(fila("DISTRIBUTION", "3.00", nombre = "Core MSCI World", isin = WORLD, descripcion = "Cash Dividend for ISIN $WORLD")))
    }

    @Test
    fun loQueNoSeConoceSeDejaComoViene() {
        assertEquals("Fixed income bonus", concepto(fila("BONUS", "10.00", descripcion = "Fixed income bonus")))
        assertEquals("ALGO_NUEVO", concepto(fila("ALGO_NUEVO", "10.00")))
    }

    /** El concepto y el tipo de comercio dejan cada pago en su categoría, sin que nadie lo toque. */
    @Test
    fun cadaPagoVaASuCategoria() {
        val filas = listOf(
            fila("CARD_TRANSACTION", "-31.20", nombre = "MERCADONA 1234", mcc = "5411") to Categoria.SUPERMERCADO,
            // Un comercio que nadie conoce, por su tipo.
            fila("CARD_TRANSACTION", "-18.50", nombre = "CASA INVENTADA", mcc = "5812") to Categoria.RESTAURANTES,
            fila("CARD_TRANSACTION", "-9.99", nombre = "COSAS INVENTADAS") to Categoria.COMPRAS,
            fila("BUY", "-50.00", categoria = "TRADING", isin = WORLD, participaciones = "0.5", precio = "100", descripcion = "Savings plan execution $WORLD") to Categoria.INVERSION,
            fila("INTEREST_PAYMENT", "1.23", descripcion = "Interest payment") to Categoria.INTERESES,
            fila("TRANSFER_OUT", "-12.00", descripcion = "Bizum", contraparte = "Marta Inventada") to Categoria.BIZUM,
        ).map { (f, c) -> leida(f) to c }
        val sinTexto = filas.mapIndexed { i, (f, _) -> mov("m$i", "2026-10-06", f.importe.aEuros().toPlainString(), categoria = null, origenCategoria = null) }
        val completos = CompletarConCsv.completar(sinTexto, filas.map { it.first })
        val categorias = Categorizador.aplicar(completos, CUENTAS, emptyList(), ReglasIniciales.reglas)
        assertEquals(filas.map { it.second }, categorias.map { it.categoria })
    }
}
