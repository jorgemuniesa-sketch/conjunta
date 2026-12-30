package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class CsvTradeRepublicTest {

    private fun recurso(nombre: String): String =
        checkNotNull(javaClass.getResource("/inversiones/$nombre")) { "Falta $nombre" }.readText()

    private val coma = recurso("tr_coma.csv")
    private val puntoYComa = recurso("tr_punto_y_coma.csv")

    /*
     * Muestra inventada (tr_coma.csv):
     *   World: compra 10 por 1.000 € + 1 € de comisión; compra 0,5 por 50 €; venta de 2,5.
     *          Coste 1.051 € para 10,5 → la venta se lleva 1.051 × 2,5 / 10,5 = 250,238… → quedan 8 a 100,095238 €.
     *   S&P:   compra 0,2 por 100 € → 0,2 a 500 €.
     *   La fila t-0003 está repetida. Última operación: 22/01/2026.
     */
    private val esperadas = listOf(
        Participaciones(Persona.P1, WORLD, BigDecimal("8"), BigDecimal("100.095238"), d("2026-01-22"), OrigenParticipaciones.CSV),
        Participaciones(Persona.P1, SP500, BigDecimal("0.2"), BigDecimal("500.000000"), d("2026-01-22"), OrigenParticipaciones.CSV),
    ).sortedBy { it.isin }

    @Test
    fun leeElCsvConComas() {
        val lectura = CsvTradeRepublic.leer(coma, Persona.P1)
        assertEquals(7, lectura.operaciones.size)
        assertEquals(1, lectura.repetidas)
        assertEquals(0, lectura.ignoradas)
        val compra = lectura.operaciones.first { it.transactionId == "t-0002" }
        assertEquals(WORLD, compra.isin)
        assertEquals(euros("-1000.00"), compra.importe)
        assertEquals(euros("-1.00"), compra.comision)
        assertEquals(euros("-1001.00"), compra.efectivo)
        assertTrue(compra.esCompra)
        // Campo entre comillas con una coma dentro.
        assertEquals("Panaderia Inventada, S.L.", lectura.operaciones.first { it.transactionId == "t-0006" }.contraparte)
        assertEquals(esperadas, CsvTradeRepublic.participaciones(Persona.P1, lectura.operaciones))
    }

    @Test
    fun leeElCsvConPuntoYComaIgual() {
        assertEquals(CsvTradeRepublic.leer(coma, Persona.P1), CsvTradeRepublic.leer(puntoYComa, Persona.P1))
    }

    @Test
    fun importarDosVecesNoDuplica() {
        val primera = CsvTradeRepublic.importar(coma, Persona.P1, emptyList())
        assertEquals(7, primera.nuevas.size)
        assertEquals(1, primera.repetidas)
        assertEquals(esperadas, primera.participaciones)
        assertEquals(d("2026-01-22"), primera.asOf)
        assertEquals(d("2026-01-02"), primera.primeraFecha)
        assertEquals(d("2026-01-22"), primera.ultimaFecha)

        val segunda = CsvTradeRepublic.importar(coma, Persona.P1, primera.nuevas)
        assertTrue(segunda.nuevas.isEmpty())
        assertEquals(8, segunda.repetidas)
        assertEquals(primera.participaciones, segunda.participaciones)

        // La variante con punto y coma trae las mismas operaciones: tampoco añade nada.
        assertTrue(CsvTradeRepublic.importar(puntoYComa, Persona.P1, primera.nuevas).nuevas.isEmpty())
    }

    @Test
    fun lasOperacionesDeLaOtraPersonaNoSeMezclan() {
        val deP2 = CsvTradeRepublic.importar(coma, Persona.P2, emptyList()).nuevas
        val p1 = CsvTradeRepublic.importar(coma, Persona.P1, deP2)
        assertEquals(7, p1.nuevas.size)
        assertEquals(esperadas, p1.participaciones)
    }

    @Test
    fun filasDeEfectivoConComisionesEImpuestos() {
        val filas = CsvTradeRepublic.importar(coma, Persona.P1, emptyList()).efectivo
        assertEquals(
            listOf("1000.00", "-1001.00", "-50.00", "271.00", "-100.00", "-12.50", "0.30").map { euros(it) },
            filas.map { it.importe },
        )
        val tarjeta = filas.first { it.fecha == d("2026-01-21") }
        assertEquals("Pago con tarjeta · Panaderia Inventada, S.L.", tarjeta.descripcion)
        assertEquals(
            "Plan de inversión · $WORLD iShares Core MSCI World, 0,5 participaciones a 100 €",
            filas.first { it.fecha == d("2026-01-12") }.descripcion,
        )
    }

    @Test
    fun completaLosMovimientosSinConceptoSinTocarLosDemas() {
        val filas = CsvTradeRepublic.importar(coma, Persona.P1, emptyList()).efectivo
        val movimientos = listOf(
            mov("m1", "2026-01-12", "-50.00"),
            mov("m2", "2026-01-21", "-12.50", categoria = null),
            mov("m3", "2026-01-21", "-12.50", categoria = null),
            mov("m4", "2026-01-02", "1000.00", categoria = null, descripcion = "Del banco"),
        )
        val completados = CompletarConCsv.completar(movimientos, filas)
        assertEquals("Plan de inversión · $WORLD iShares Core MSCI World, 0,5 participaciones a 100 €", completados[0].descripcion)
        assertEquals("Pago con tarjeta · Panaderia Inventada, S.L.", completados[1].descripcion)
        // Solo hay una fila de -12,50 ese día: el segundo movimiento se queda como estaba.
        assertEquals("", completados[2].descripcion)
        assertEquals("Del banco", completados[3].descripcion)
        assertEquals(completados, CompletarConCsv.completar(completados, filas))
    }

    @Test
    fun lasComprasDeducidasHastaLaFechaDelCsvDejanDeContar() {
        val partida = CsvTradeRepublic.importar(coma, Persona.P1, emptyList()).participaciones
        val movimientos = listOf(mov("antes", "2026-01-19", "-50.00"), mov("despues", "2026-01-26", "-50.00"))
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, partida, emptyList(), HistoricoPrecios.VACIO)
        assertEquals(listOf("despues"), compras.map { it.movimientoId })
    }

    @Test
    fun filasSinIdentificadorTampocoSeDuplican() {
        val csv = "date,category,type,symbol,shares,amount,transaction_id\n" +
            "2026-02-02,TRADING,BUY,$WORLD,1,-100.00,\n" +
            "2026-02-02,TRADING,BUY,$WORLD,1,-100.00,\n"
        val primera = CsvTradeRepublic.importar(csv, Persona.P1, emptyList())
        assertEquals(2, primera.nuevas.size)
        assertEquals(BigDecimal("2"), primera.participaciones.single().participaciones)
        assertTrue(CsvTradeRepublic.importar(csv, Persona.P1, primera.nuevas).nuevas.isEmpty())
    }

    @Test
    fun ventaDeTodoDejaElEtfACero() {
        val csv = "date;category;type;symbol;shares;amount;fee;transaction_id\r\n" +
            "2026-02-02;TRADING;BUY;$WORLD;1.5;-150.00;-1.00;a\r\n" +
            "2026-02-09;TRADING;SELL;$WORLD;-1.5;160.00;-1.00;b\r\n"
        val holding = CsvTradeRepublic.importar(csv, Persona.P1, emptyList()).participaciones.single()
        assertEquals(0, BigDecimal.ZERO.compareTo(holding.participaciones))
        assertEquals(0, BigDecimal.ZERO.compareTo(holding.precioMedio))
        assertEquals(d("2026-02-09"), holding.aFecha)
    }

    private val cabeceraCorta = "datetime,date,category,type,symbol,shares,amount,fee,transaction_id"

    /*
     * Cuatro operaciones inventadas del mismo ETF. El lunes 9 hay una venta a las 09:00 y una compra a las 15:00, y
     * el identificador de la venta es mayor que el de la compra: por hora iría antes la venta y por identificador,
     * la compra.
     *   Compra 10 por 1.000 € + 1 €; el día 9, compra 2 por 240 € y venta de 4; compra 1 por 130 €.
     *   Con las compras del día antes que las ventas: 12 con coste 1.241 € → la venta se lleva 1.241 × 4 / 12 →
     *   quedan 8 con coste 827,333… → 9 con coste 957,333… → 106,370370 €.
     */
    private val compraInicial = "2026-03-02T10:00:00.000000Z,2026-03-02,TRADING,BUY,$WORLD,10,-1000.00,-1.00,t-0100"
    private val ventaManana = "2026-03-09T09:00:00.000000Z,2026-03-09,TRADING,SELL,$WORLD,-4,440.00,,t-0900"
    private val compraTarde = "2026-03-09T15:00:00.000000Z,2026-03-09,TRADING,BUY,$WORLD,2,-240.00,,t-0200"
    private val compraFinal = "2026-03-16T07:30:00.000000Z,2026-03-16,TRADING,BUY,$WORLD,1,-130.00,,t-0300"

    private fun archivo(vararg filas: String) = (listOf(cabeceraCorta) + filas).joinToString("\n")

    /** Como vuelven de `tr_trades`: sin hora, sin nombre y sin contraparte. */
    private fun guardadas(operaciones: List<OperacionCsv>) =
        operaciones.map { it.copy(momento = it.fecha.toString(), nombre = null, contraparte = null) }

    /** Importa los archivos uno tras otro, guardando las filas nuevas de cada uno, y devuelve el último resultado. */
    private fun importarSeguidos(vararg archivos: String): ImportacionCsv {
        var guardado = emptyList<OperacionCsv>()
        lateinit var ultimo: ImportacionCsv
        for (texto in archivos) {
            ultimo = CsvTradeRepublic.importar(texto, Persona.P1, guardado)
            guardado = guardado + guardadas(ultimo.nuevas)
        }
        return ultimo
    }

    @Test
    fun elMismoContenidoEnUnArchivoOEnDosDaLasMismasParticipaciones() {
        val todo = archivo(compraInicial, ventaManana, compraTarde, compraFinal)
        val uno = importarSeguidos(todo)
        val esperado = Participaciones(Persona.P1, WORLD, BigDecimal("9"), BigDecimal("106.370370"), d("2026-03-16"), OrigenParticipaciones.CSV)
        assertEquals(listOf(esperado), uno.participaciones)

        // Dos exportaciones que se solapan en el día 9, importadas en los dos órdenes.
        val primero = archivo(compraInicial, ventaManana, compraTarde)
        val segundo = archivo(ventaManana, compraTarde, compraFinal)
        assertEquals(uno.participaciones, importarSeguidos(primero, segundo).participaciones)
        assertEquals(uno.participaciones, importarSeguidos(segundo, primero).participaciones)

        // Una exportación hecha a mediodía del día 9 (sin la compra de la tarde) y otra posterior.
        val aMediodia = archivo(compraInicial, ventaManana)
        assertEquals(uno.participaciones, importarSeguidos(aMediodia, segundo).participaciones)
        assertEquals(uno.participaciones, importarSeguidos(segundo, aMediodia).participaciones)

        // Y con el archivo completo otra vez encima, o con sus filas en otro orden.
        assertEquals(uno.participaciones, importarSeguidos(primero, segundo, todo).participaciones)
        assertEquals(uno.participaciones, importarSeguidos(archivo(compraFinal, compraTarde, ventaManana, compraInicial)).participaciones)
    }

    @Test
    fun lasParticipacionesNoDependenDelOrdenDeLaListaNiDeLaHora() {
        val operaciones = CsvTradeRepublic.leer(archivo(compraInicial, ventaManana, compraTarde, compraFinal), Persona.P1).operaciones
        val esperadas = CsvTradeRepublic.participaciones(Persona.P1, operaciones)
        assertEquals(esperadas, CsvTradeRepublic.participaciones(Persona.P1, operaciones.reversed()))
        assertEquals(esperadas, CsvTradeRepublic.participaciones(Persona.P1, guardadas(operaciones).shuffled(java.util.Random(7))))
        // Mitad con hora (del archivo) y mitad sin ella (de la base de datos): lo mismo.
        assertEquals(esperadas, CsvTradeRepublic.participaciones(Persona.P1, guardadas(operaciones.take(2)) + operaciones.drop(2)))
    }

    @Test
    fun unaVentaYUnaCompraElMismoDiaNoDejanParticipacionesDeMas() {
        // Compra por la mañana y venta de todo por la tarde, con el identificador de la venta por delante.
        val csv = archivo(
            "2026-03-09T15:00:00.000000Z,2026-03-09,TRADING,SELL,$WORLD,-3,330.00,,a-venta",
            "2026-03-09T09:00:00.000000Z,2026-03-09,TRADING,BUY,$WORLD,3,-300.00,,b-compra",
        )
        val importacion = CsvTradeRepublic.importar(csv, Persona.P1, emptyList())
        assertEquals(0, BigDecimal.ZERO.compareTo(importacion.participaciones.single().participaciones))
        // Recalculado solo con lo guardado (sin hora) sigue a cero: antes quedaban las 3 de la compra.
        val recalculado = CsvTradeRepublic.participaciones(Persona.P1, guardadas(importacion.nuevas)).single()
        assertEquals(0, BigDecimal.ZERO.compareTo(recalculado.participaciones))
    }

    @Test
    fun filasIlegiblesSeIgnoranYSinColumnasObligatoriasFalla() {
        val csv = "date,category,type,amount,transaction_id\n" +
            "no-es-fecha,CASH,CARD_TRANSACTION,-5.00,x1\n" +
            "2026-02-02,CASH,CARD_TRANSACTION,abc,x2\n" +
            "2026-02-02,CASH,CARD_TRANSACTION,-5.00,x3\n"
        val lectura = CsvTradeRepublic.leer(csv, Persona.P1)
        assertEquals(2, lectura.ignoradas)
        assertEquals(listOf("x3"), lectura.operaciones.map { it.transactionId })

        // Una fila sin categoría o sin tipo se ignora como las demás ilegibles: antes tumbaba toda la importación.
        val sinTipo = csv + "2026-02-03,CASH,,-7.00,x4\n" + "2026-02-03,,CARD_TRANSACTION,-7.00,x5\n"
        val conHuecos = CsvTradeRepublic.importar(sinTipo, Persona.P1, emptyList())
        assertEquals(4, conHuecos.ignoradas)
        assertEquals(listOf("x3"), conHuecos.nuevas.map { it.transactionId })

        val error = assertThrows(IllegalArgumentException::class.java) {
            CsvTradeRepublic.leer("date,category,type\n2026-02-02,CASH,X\n", Persona.P1)
        }
        assertTrue(error.message!!.contains("amount"))
        assertThrows(IllegalArgumentException::class.java) { CsvTradeRepublic.leer("", Persona.P1) }
    }
}
