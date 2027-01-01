package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.pdf.LectorPdf
import es.carteraconjunta.core.pdf.PaginaPdf
import es.carteraconjunta.core.pdf.Palabra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** El extracto de cuenta en PDF. Los archivos, inventados, salen de `herramientas/extracto-de-prueba.py`. */
class ExtractoTradeRepublicTest {

    private fun leer(nombre: String, persona: Persona = Persona.P1) =
        ExtractoTradeRepublic.leer(LectorPdf.leer(javaClass.getResourceAsStream("/extracto/$nombre.pdf")!!.readBytes()), persona)

    @Test
    fun leeCadaMovimientoConSuDiaSuTextoYSuSigno() {
        val leido = leer("chromium-comprimido")
        assertEquals(33, leido.operaciones.size)
        assertEquals(0, leido.ignoradas)
        assertEquals(true, leido.cuadra)
        val filas = CsvTradeRepublic.filasEfectivo(leido.operaciones)
        assertEquals(
            listOf(
                "Intereses de Trade Republic",
                "Pago con tarjeta · PANADERIA INVENTADA",
                "Transferencia enviada · Marta Inventada",
                "Transferencia recibida · TALLERES INVENTADOS Y ASOCIADOS, S.L.",
                "Saveback",
                "Plan de inversión · IE00B4L5Y983 iShares Core MSCI World UCITS ETF USD (Acc), 0,674458 participaciones a 222,4008 €",
                "Compra de valores · IE00B5BMR087 iShares Core S&P 500 UCITS ETF USD (Acc), 0,046672 participaciones a 564,5783 €",
                "Pago con tarjeta · CAFE INVENTADO",
                "Pago con tarjeta · CAFE INVENTADO",
                "Devolución · TIENDA Ñ & CÍA. 24H",
                "Dividendo · IE00B5BMR087",
                "Trade Republic Card",
                "Bizum enviado · Marta Inventada",
                "Pago con tarjeta · COMERCIO INVENTADO 13",
            ),
            filas.take(14).map { it.descripcion },
        )
        assertEquals(listOf("1.23", "-6.40", "-300.00", "1552.25").map(::euros), filas.take(4).map { it.importe })
        assertEquals("ES91 2100 0418 4502 0005 1332", filas[2].cuentaOtraParte)
        assertEquals("ES79 2100 0813 6101 2345 6789", filas[3].cuentaOtraParte)
        // Los que pasan de página siguen siendo los suyos.
        assertEquals(d("2026-10-31") to "Pago con tarjeta · COMERCIO INVENTADO 31", filas[31].let { it.fecha to it.descripcion })
        assertEquals(d("2026-11-01"), filas[32].fecha)
        assertTrue(filas[32].descripcion.startsWith("Venta de valores · IE00B5BMR087"))
        val plan = leido.operaciones[5]
        assertEquals(0, BigDecimal("0.674458").compareTo(plan.participaciones))
        assertTrue(ExtractoTradeRepublic.esDeExtracto(plan))
    }

    /** El mismo extracto hecho con otros programas, o cifrado, da lo mismo. */
    @Test
    fun noDependeDelProgramaQueHizoElPdf() {
        val bien = leer("chromium-comprimido")
        listOf("wkhtmltopdf", "libreoffice", "rc4", "aes128", "aes256").forEach { assertEquals(it, bien, leer(it)) }
    }

    /** Dos extractos que se pisan no repiten nada, y dos cafés iguales el mismo día son dos. */
    @Test
    fun cadaFilaTieneSiempreElMismoIdentificador() {
        val ids = leer("chromium-comprimido").operaciones.map { it.transactionId }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids, leer("wkhtmltopdf").operaciones.map { it.transactionId })
        assertTrue(ids.intersect(leer("chromium-comprimido", Persona.P2).operaciones.map { it.transactionId }.toSet()).isEmpty())
    }

    // --- Tablas escritas a mano, palabra a palabra ---

    private fun linea(y: Double, vararg celdas: Pair<Double, String>): List<Palabra> = celdas.flatMap { (x, texto) ->
        var x0 = x
        texto.split(' ').map { w -> Palabra(w, x0, x0 + w.length * 2.2, y, 8.0).also { x0 += w.length * 2.2 + 1.8 } }
    }

    private val titulos = linea(100.0, 20.0 to "FECHA", 70.0 to "TIPO", 150.0 to "DESCRIPCIÓN", 380.0 to "ENTRADA", 440.0 to "SALIDA", 500.0 to "BALANCE")

    private fun leer(vararg lineas: List<Palabra>) = ExtractoTradeRepublic.leer(listOf(PaginaPdf(595.0, 842.0, lineas.toList())), Persona.P1)

    @Test
    fun siNoSeSabeElSaldoDeAntesMiraLaColumna() {
        // Sin el resumen del principio, y con un hueco entre las dos últimas.
        val leido = leer(
            titulos,
            linea(120.0, 20.0 to "01 oct 2026", 70.0 to "Transferencia", 150.0 to "Incoming transfer from Marta Inventada", 380.0 to "10,00 €", 500.0 to "110,00 €"),
            linea(140.0, 20.0 to "02 oct 2026", 70.0 to "Transacción con tarjeta", 150.0 to "BAR INVENTADO", 440.0 to "5,00 €", 500.0 to "105,00 €"),
            linea(160.0, 20.0 to "09 oct 2026", 70.0 to "Transacción con tarjeta", 150.0 to "OTRO BAR", 440.0 to "7,00 €", 500.0 to "50,00 €"),
        )
        assertEquals(listOf("10.00", "-5.00", "-7.00").map(::euros), leido.operaciones.map { it.importe })
        assertNull(leido.cuadra)
    }

    @Test
    fun loQueVaDetrasDeLosMovimientosNoEsUnMovimiento() {
        val fila = linea(120.0, 20.0 to "01 oct 2026", 70.0 to "Recompensa", 150.0 to "Your Saveback payment", 380.0 to "1,00 €", 500.0 to "101,00 €")
        val detras = arrayOf(
            linea(160.0, 20.0 to "RESUMEN DEL BALANCE"),
            linea(170.0, 20.0 to "CUENTAS COLECTIVAS", 300.0 to "SALDO"),
            linea(185.0, 20.0 to "Fondo Inventado", 380.0 to "1,00 €", 500.0 to "101,00 €"),
        )
        assertEquals(1, leer(titulos, fila, *detras).operaciones.size)
        // Tampoco en la página siguiente.
        val otra = PaginaPdf(595.0, 842.0, listOf(linea(50.0, 20.0 to "01 oct 2026", 70.0 to "Compra", 380.0 to "1,00 €", 500.0 to "100,00 €")))
        assertEquals(1, ExtractoTradeRepublic.leer(listOf(PaginaPdf(595.0, 842.0, listOf(titulos, fila, *detras)), otra), Persona.P1).operaciones.size)
    }

    @Test
    fun unaFilaSinDiaSeCuentaComoIgnorada() {
        val leido = leer(
            titulos,
            linea(120.0, 70.0 to "Recompensa", 150.0 to "Your Saveback payment", 380.0 to "1,00 €", 500.0 to "101,00 €"),
            linea(140.0, 20.0 to "02 oct 2026", 70.0 to "Transacción con tarjeta", 150.0 to "BAR", 440.0 to "5,00 €", 500.0 to "96,00 €"),
        )
        assertEquals(1, leido.operaciones.size)
        assertEquals(1, leido.ignoradas)
    }

    @Test
    fun otroPdfSeRechazaSinDecirLoQuePone() {
        val error = assertThrows(IllegalArgumentException::class.java) { leer(linea(100.0, 20.0 to "Contrato secreto")) }
        assertEquals("no parece el extracto de cuenta de Trade Republic (1 pág., 2 palabras, 0 importes)", error.message)
        assertThrows(IllegalArgumentException::class.java) { leer(titulos) }
    }

    @Test
    fun losTextosDeLosExtractosDeAntes() {
        fun fila(y: Double, tipo: String, texto: String, sale: Boolean, importe: String, saldo: String) =
            linea(y, 20.0 to "03 may 2026", 70.0 to tipo, 150.0 to texto, (if (sale) 440.0 else 380.0) to "$importe €", 500.0 to "$saldo €")
        val ops = leer(
            titulos,
            fila(120.0, "Transferencia", "Ingreso aceptado: ES9121000418450200051332 a DE89370400440532013000", false, "100,00", "200,00"),
            fila(140.0, "Transferencia", "PayOut to transit", true, "50,00", "150,00"),
            fila(160.0, "Comercio", "Ejecución Negociación Compra directa Compra IE00B4L5Y983 ISHSIII-CORE MSCI WLD 8006180120260503 KW", true, "30,00", "120,00"),
            fila(180.0, "Transferencia", "Outgoing transfer for ES9121000418450200051332 Marta Inventada", true, "20,00", "100,00"),
        ).operaciones
        val filas = CsvTradeRepublic.filasEfectivo(ops)
        assertEquals(
            listOf("Transferencia recibida", "Transferencia enviada", "Compra de valores · IE00B4L5Y983 ISHSIII-CORE MSCI WLD", "Transferencia enviada · Marta Inventada"),
            filas.map { it.descripcion },
        )
        assertEquals(listOf("ES91 2100 0418 4502 0005 1332", null, null, "ES91 2100 0418 4502 0005 1332"), filas.map { it.cuentaOtraParte })
    }

    /** La cuenta de la otra parte no tiene columna en `tr_trades`: tiene que salir otra vez de la descripción. */
    @Test
    fun laCuentaNoSePierdeAlGuardarLaFila() {
        val leidas = leer("chromium-comprimido").operaciones + leer(
            titulos,
            linea(120.0, 20.0 to "03 may 2026", 70.0 to "Transferencia", 150.0 to "Ingreso aceptado: ES9121000418450200051332 a DE89370400440532013000", 380.0 to "100,00 €", 500.0 to "200,00 €"),
        ).operaciones
        val guardadas = leidas.map { it.copy(cuentaContraparte = null, momento = "") }
        assertEquals(CsvTradeRepublic.filasEfectivo(leidas), CsvTradeRepublic.filasEfectivo(guardadas))
        assertEquals("ES91 2100 0418 4502 0005 1332", CsvTradeRepublic.filasEfectivo(guardadas).last().cuentaOtraParte)
    }

    @Test
    fun loQueYaVieneEnUnCsvNoCuentaDosVeces() {
        fun fila(id: String, dia: String, importe: String) = leer(
            titulos,
            linea(120.0, 20.0 to "01 oct 2026", 70.0 to "Transacción con tarjeta", 150.0 to "BAR", 440.0 to "5,00 €", 500.0 to "95,00 €"),
        ).operaciones.single().copy(transactionId = id, fecha = d(dia), importe = euros(importe))
        val csv = listOf(fila("a", "2026-10-01", "-5.00"), fila("b", "2026-10-08", "-5.00"))
        val extracto = listOf(
            fila("pdf-1", "2026-10-02", "-5.00"), fila("pdf-2", "2026-10-08", "-5.00"),
            // Otra del mismo día y una de otro importe no están en el CSV.
            fila("pdf-3", "2026-10-08", "-5.00"), fila("pdf-4", "2026-10-08", "-6.00"), fila("pdf-5", "2026-09-20", "-5.00"),
        )
        assertEquals(listOf("a", "b", "pdf-5", "pdf-3", "pdf-4"), ExtractoTradeRepublic.sinRepetir(extracto + csv).map { it.transactionId })
        assertEquals(extracto, ExtractoTradeRepublic.sinRepetir(extracto))
        assertEquals(csv, ExtractoTradeRepublic.sinRepetir(csv))
    }

    @Test
    fun lasFechasYLosImportesSeEntiendenComoVengan() {
        listOf("01 sept 2026", "1 Sep 2026", "Sep 1, 2026", "01.09.2026", "01 de septiembre de 2026", "01 sept. 2026").forEach { assertEquals(it, d("2026-09-01"), ExtractoTradeRepublic.fecha(it)) }
        assertEquals(d("2026-12-31"), ExtractoTradeRepublic.fecha("31 Dez. 2026"))
        assertNull(ExtractoTradeRepublic.fecha("32 ene 2026"))
        assertNull(ExtractoTradeRepublic.fecha("2026"))
        listOf("1.234,56" to 123_456L, "1,234.56" to 123_456L, "€0.07" to 7L, "-12,30" to -1_230L, "1234,56€" to 123_456L).forEach { (t, c) -> assertEquals(t, c, ExtractoTradeRepublic.centimos(t)) }
        listOf("1.234", "12,3", "0.674458", "IE00", "").forEach { assertNull(it, ExtractoTradeRepublic.centimos(it)) }
    }
}
