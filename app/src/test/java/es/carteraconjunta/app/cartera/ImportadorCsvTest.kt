package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.WORLD
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ExtractoTradeRepublic
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.pdf.LectorPdf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImportadorCsvTest {

    private val base = BaseDePrueba()
    private val importador = ImportadorCsv(base.db, base.origen, base.ahora)
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)

    @After
    fun cerrar() = base.close()

    /** Exportación inventada con el formato de Trade Republic. */
    private val csv = """
        datetime,date,account_type,category,type,asset_class,name,symbol,shares,price,amount,fee,tax,currency,original_amount,original_currency,fx_rate,description,transaction_id,value_date,counterparty_name,counterparty_iban,payment_reference
        2026-09-01T09:15:00.000000Z,2026-09-01,DEFAULT,CASH,CUSTOMER_INBOUND,,,,,,1000.00,,,EUR,,,,Ingreso inventado,t-0001,2026-09-01,Persona Inventada,,
        2026-09-08T07:30:00.000000Z,2026-09-08,DEFAULT,TRADING,BUY,FUND,MSCI World inventado,IE00B4L5Y983,0.5,100.000000,-50.00,,,EUR,,,,Savings plan execution,t-0002,2026-09-10,,,
        2026-09-15T07:30:00.000000Z,2026-09-15,DEFAULT,TRADING,BUY,FUND,MSCI World inventado,IE00B4L5Y983,0.4,125.000000,-50.00,,,EUR,,,,Savings plan execution,t-0003,2026-09-17,,,
    """.trimIndent()

    @Test
    fun importarDosVecesNoDuplicaNada() = runTest {
        base.cuenta("tr-p1", "p1")
        base.movimiento("tr-p1", "m1", "2026-09-08", -5000)

        val primera = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals(3, primera.nuevas)
        assertEquals(1, primera.etf)
        assertEquals(LocalDate.parse("2026-09-15"), primera.asOf)
        assertEquals(1, primera.movimientosCompletados)
        val sellos = base.db.cartera().participaciones().map { it.actualizadoEn }

        val segunda = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals(0, segunda.nuevas)
        assertEquals(3, segunda.repetidas)
        assertEquals(0, segunda.movimientosCompletados)
        assertEquals(3, base.contar("tr_trades"))
        assertEquals(1, base.contar("imports"))
        assertEquals(1, base.contar("holdings"))
        assertEquals(sellos, base.db.cartera().participaciones().map { it.actualizadoEn })
    }

    @Test
    fun noBorraLosEtfQueElCsvNoMenciona() = runTest {
        // Antes, importar el CSV borraba la partida del S&P 500, que el CSV no menciona.
        val manual = Participaciones(Persona.P1, "IE00B5BMR087", BigDecimal("2"), BigDecimal("400"), LocalDate.parse("2026-01-01"), OrigenParticipaciones.MANUAL)
        val deP2 = manual.copy(persona = Persona.P2)
        cartera.guardarParticipaciones(manual)
        cartera.guardarParticipaciones(deP2)

        importador.importar(csv, Persona.P1, "export.csv")

        val vivas = base.db.cartera().participaciones().mapNotNull { it.aModelo() }
        val world = vivas.single { it.persona == Persona.P1 && it.isin == WORLD.isin }
        assertEquals(0, BigDecimal("0.9").compareTo(world.participaciones))
        assertEquals(LocalDate.parse("2026-09-15"), world.aFecha)
        assertEquals(OrigenParticipaciones.CSV, world.origen)
        assertEquals(manual, vivas.single { it.persona == Persona.P1 && it.isin == "IE00B5BMR087" })
        // Las de la otra persona no se tocan.
        assertTrue(vivas.any { it.persona == Persona.P2 })
    }

    @Test
    fun unCsvQueEmpiezaDespuesDeLaPartidaEsUnCuadre() = runTest {
        // Ana apuntó el 1 de agosto que tenía 10 participaciones del World; el CSV empieza el 1 de septiembre.
        val partida = Participaciones(Persona.P1, WORLD.isin, BigDecimal("10"), BigDecimal("80"), LocalDate.parse("2026-08-01"), OrigenParticipaciones.MANUAL)
        cartera.guardarParticipaciones(partida)

        val preparada = importador.preparar(csv, Persona.P1, "export.csv")
        // Preparar no escribe nada: antes de guardar se enseña «antes → después».
        assertEquals(0, base.contar("tr_trades"))
        assertEquals(0, base.contar("share_checks"))
        val linea = preparada.propuesta.lineas.single()
        assertEquals(0, BigDecimal("10").compareTo(linea.antes))
        assertEquals(0, BigDecimal("10.9").compareTo(linea.despues))

        importador.guardar(preparada)
        // La partida se queda y el CSV deja un cuadre del día de su última fila.
        assertEquals(listOf(partida), base.db.cartera().participaciones().mapNotNull { it.aModelo() })
        val cuadre = base.db.cartera().leerCuadres().mapNotNull { it.aModelo() }.single()
        assertEquals(LocalDate.parse("2026-09-15"), cuadre.fecha)
        assertEquals(0, BigDecimal("10.9").compareTo(cuadre.participaciones))
    }

    @Test
    fun completaElConceptoDeLosMovimientosDeSuCuentaDeTradeRepublic() = runTest {
        base.cuenta("tr-p1", "p1")
        base.cuenta("tr-p2", "p2")
        base.movimiento("tr-p1", "m1", "2026-09-01", 100000, categoria = null)
        base.movimiento("tr-p2", "x1", "2026-09-01", 100000, categoria = null)
        val resumen = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals("Transferencia recibida · Persona Inventada", base.descripcion("tr-p1", "m1"))
        assertEquals("", base.descripcion("tr-p2", "x1"))
        assertEquals(1, resumen.movimientosCompletados)
        assertEquals(0, resumen.sinConcepto)
    }

    /** Pagos inventados con las columnas de la exportación oficial. */
    private val pagos = """
        "datetime","date","account_type","category","type","asset_class","name","symbol","shares","price","amount","fee","tax","currency","original_amount","original_currency","fx_rate","description","transaction_id","counterparty_name","counterparty_iban","payment_reference","mcc_code"
        "2026-10-02T17:42:09.771204Z","2026-10-02","DEFAULT","CASH","CARD_TRANSACTION","","BAR INVENTADO","","","","-6.400000","","","EUR","","","","BAR INVENTADO","p-1","","","","5812"
        "2026-10-03T10:00:00.000000Z","2026-10-03","DEFAULT","CASH","TRANSFER_OUT","","","","","","-300.000000","","","EUR","","","","Outgoing transfer for Marta Inventada (ES9121000418450200051332)","p-2","","","",""
        "2026-10-20T10:00:00.000000Z","2026-10-20","DEFAULT","CASH","CARD_TRANSACTION","","TIENDA INVENTADA","","","","-19.990000","","","EUR","","","","TIENDA INVENTADA","p-3","","","","5651"
    """.trimIndent()

    @Test
    fun elPagoQueElBancoApuntaMasTardeTambienTieneSuComercio() = runTest {
        base.cuenta("tr-p1", "p1")
        // El pago del viernes 2 se apunta el lunes 5.
        base.movimiento("tr-p1", "m1", "2026-10-05", -640, categoria = null)
        base.movimiento("tr-p1", "m2", "2026-10-03", -30000, categoria = null)
        base.movimiento("tr-p1", "m3", "2026-09-01", -1000, categoria = null)

        val resumen = importador.importar(pagos, Persona.P1, "transacciones.csv")
        assertEquals(2, resumen.movimientosCompletados)
        assertEquals(1, resumen.sinConcepto)
        with(base.db.bancos().movimientos("tr-p1", listOf("m1")).single()) {
            assertEquals("Pago con tarjeta · BAR INVENTADO", description)
            assertEquals("5812", mcc)
        }
        with(base.db.bancos().movimientos("tr-p1", listOf("m2")).single()) {
            assertEquals("Transferencia enviada · Marta Inventada", description)
            assertEquals("ES91 2100 0418 4502 0005 1332", counterpartyAccount)
        }

        // El del día 20 llega del banco después de importar el archivo: su concepto se pone al recalcular, sin repetir nada.
        assertEquals(0, importador.completarConLoImportado())
        base.movimiento("tr-p1", "m4", "2026-10-22", -1999, categoria = null)
        assertEquals(1, importador.completarConLoImportado())
        assertEquals("Pago con tarjeta · TIENDA INVENTADA", base.descripcion("tr-p1", "m4"))
        assertEquals("", base.descripcion("tr-p1", "m3"))
        assertEquals(0, importador.completarConLoImportado())
    }

    @Test
    fun soloLosConceptosNoTocaLosEtfYOtroDiaSePuedenImportar() = runTest {
        base.cuenta("tr-p1", "p1")
        base.movimiento("tr-p1", "m1", "2026-09-08", -5000)

        val resumen = importador.guardar(importador.preparar(csv, Persona.P1, "export.csv"), soloConceptos = true)
        assertEquals(1, resumen.movimientosCompletados)
        assertEquals(0, resumen.etf)
        assertEquals(1, resumen.nuevas)
        assertEquals(0, base.contar("holdings"))
        assertEquals(0, base.contar("share_checks"))
        assertTrue(base.descripcion("tr-p1", "m1")!!.startsWith("Plan de inversión · IE00B4L5Y983"))

        // El mismo archivo, entero: ahora sí cambia los ETF.
        val entero = importador.importar(csv, Persona.P1, "export.csv")
        assertEquals(2, entero.nuevas)
        assertEquals(1, entero.repetidas)
        assertEquals(1, entero.etf)
        assertEquals(1, base.contar("holdings"))
    }

    /*
     * Cuatro operaciones inventadas del mismo ETF. El día 9 hay una venta por la mañana y una compra por la tarde, y
     * el identificador de la venta es mayor que el de la compra. `tr_trades` no guarda la hora: el resultado no puede
     * depender de ella. Con las compras del día antes que las ventas quedan 9 participaciones a 106,370370 €.
     */
    private val cabecera = "datetime,date,category,type,symbol,shares,amount,fee,transaction_id"
    private val compraInicial = "2026-03-02T10:00:00.000000Z,2026-03-02,TRADING,BUY,IE00B4L5Y983,10,-1000.00,-1.00,t-0100"
    private val ventaManana = "2026-03-09T09:00:00.000000Z,2026-03-09,TRADING,SELL,IE00B4L5Y983,-4,440.00,,t-0900"
    private val compraTarde = "2026-03-09T15:00:00.000000Z,2026-03-09,TRADING,BUY,IE00B4L5Y983,2,-240.00,,t-0200"
    private val compraFinal = "2026-03-16T07:30:00.000000Z,2026-03-16,TRADING,BUY,IE00B4L5Y983,1,-130.00,,t-0300"

    private fun archivo(vararg filas: String) = (listOf(cabecera) + filas).joinToString("\n")

    private suspend fun partida(b: BaseDePrueba) = b.db.cartera().participaciones().mapNotNull { it.aModelo() }

    @Test
    fun elMismoContenidoEnUnArchivoOEnDosDejaLasMismasParticipaciones() = runTest {
        importador.importar(archivo(compraInicial, ventaManana, compraTarde, compraFinal), Persona.P1, "todo.csv")
        val enUno = partida(base)
        with(enUno.single()) {
            assertEquals(WORLD.isin, isin)
            assertEquals(0, BigDecimal("9").compareTo(participaciones))
            assertEquals(0, BigDecimal("106.370370").compareTo(precioMedio))
            assertEquals(LocalDate.parse("2026-03-16"), aFecha)
        }

        // Dos exportaciones que se solapan en el día 9, importadas en los dos órdenes, y una hecha a mediodía del 9.
        val primero = archivo(compraInicial, ventaManana, compraTarde)
        val segundo = archivo(ventaManana, compraTarde, compraFinal)
        val aMediodia = archivo(compraInicial, ventaManana)
        for (archivos in listOf(listOf(primero, segundo), listOf(segundo, primero), listOf(aMediodia, segundo))) {
            BaseDePrueba().use { otra ->
                val otro = ImportadorCsv(otra.db, otra.origen, otra.ahora)
                archivos.forEachIndexed { i, texto -> otro.importar(texto, Persona.P1, "parte-$i.csv") }
                assertEquals(enUno, partida(otra))
                assertEquals(4, otra.contar("tr_trades"))
            }
        }
    }

    @Test
    fun unArchivoQueNoEsDeTradeRepublicSeRechaza() = runTest {
        val error = runCatching { importador.importar("fecha;importe\n2026-01-01;3", Persona.P1, "otro.csv") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertEquals(0, base.contar("imports"))
    }

    // --- El extracto en PDF ---

    private fun extracto(nombre: String, persona: Persona = Persona.P1) = ImportadorCsv.Extracto(
        "$nombre.pdf",
        ExtractoTradeRepublic.leer(LectorPdf.leer(File("../core/src/test/resources/extracto/$nombre.pdf").readBytes()), persona),
    )

    @Test
    fun elExtractoPoneLosConceptosYNuncaTocaLosEtf() = runTest {
        base.cuenta("tr-p1", "p1")
        base.movimiento("tr-p1", "pan", "2026-10-02", -640)
        val leido = extracto("chromium-comprimido")
        val delPlan = leido.lectura.operaciones.single { it.isin == WORLD.isin }
        base.movimiento("tr-p1", "plan", delPlan.fecha.toString(), delPlan.importe.centimos)

        // El mismo dos veces, hecho con dos programas: ninguna fila se repite.
        val r = importador.guardarExtractos(Persona.P1, listOf(leido, extracto("wkhtmltopdf")))
        assertEquals(listOf(33, 33, 0, 0), listOf(r.nuevas, r.repetidas, r.ignoradas, r.etf))
        assertEquals(true, r.cuadra)
        assertEquals(1, base.contar("imports"))
        assertEquals(0, base.contar("holdings"))
        assertEquals(0, base.contar("share_checks"))
        val textos = base.db.cartera().movimientosDe(listOf("tr-p1")).associate { it.id to it.description }
        assertEquals("Pago con tarjeta · PANADERIA INVENTADA", textos["pan"])
        assertTrue(textos.getValue("plan").startsWith("Plan de inversión · ${WORLD.isin}"))

        val otraVez = importador.guardarExtractos(Persona.P1, listOf(leido))
        assertEquals(listOf(0, 33, 0), listOf(otraVez.nuevas, otraVez.repetidas, otraVez.movimientosCompletados))
        assertEquals(1, base.contar("imports"))
    }

    /** Las compras del extracto también están en el CSV: contarlas dos veces daría el doble de participaciones. */
    @Test
    fun unCsvDespuesDelExtractoNoCuentaSusCompras() = runTest {
        importador.guardarExtractos(Persona.P1, listOf(extracto("chromium-comprimido")))
        importador.importar(csv, Persona.P1, "export.csv")
        val world = base.db.cartera().participaciones().mapNotNull { it.aModelo() }.single()
        assertEquals(0, BigDecimal("0.9").compareTo(world.participaciones))
        assertEquals(LocalDate.parse("2026-09-15"), world.aFecha)
    }

    /** El banco apunta el pago después de importar: su concepto sale de las filas guardadas, con la cuenta de la otra parte. */
    @Test
    fun loQueLlegaDespuesDelExtractoTambienTieneSuConcepto() = runTest {
        importador.guardarExtractos(Persona.P1, listOf(extracto("chromium-comprimido")))
        base.cuenta("tr-p1", "p1")
        base.movimiento("tr-p1", "m", "2026-10-02", -30_000)
        assertEquals(1, importador.completarConLoImportado())
        val m = base.db.cartera().movimientosDe(listOf("tr-p1")).single()
        assertEquals("Transferencia enviada · Marta Inventada" to "ES91 2100 0418 4502 0005 1332", m.description to m.counterpartyAccount)
        assertEquals(0, importador.completarConLoImportado())
    }
}
