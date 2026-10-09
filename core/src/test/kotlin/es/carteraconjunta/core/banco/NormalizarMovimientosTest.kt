package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.OrigenMovimiento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NormalizarMovimientosTest {

    private fun pagina(nombre: String): List<TransaccionBanco> =
        ClienteEnableBanking.JSON.decodeFromString(TransaccionesJson.serializer(), Utiles.recurso(nombre)).transactions

    private val descarga = pagina("movimientos_p1.json") + pagina("movimientos_p3.json")
    private val movimientos = NormalizarMovimientos.normalizar("cuenta-1", descarga)

    @Test
    fun `descarta los pendientes`() {
        assertEquals(6, movimientos.size)
        assertTrue(movimientos.none { it.descripcion.contains("PENDIENTE") })
    }

    @Test
    fun `solo cuentan los contabilizados, y los demas no cambian la numeracion de los iguales`() {
        // Trade Republic: dos cafés iguales contabilizados y, entre ellos, uno igual en cada uno de los demás estados.
        val cafe = TransaccionBanco(importe = ImporteJson("EUR", "1.50"), indicador = "DBIT", status = "BOOK", fechaContable = "2026-09-29")
        val otros = listOf("PDNG", "HOLD", "OTHR", "SCHD", "CNCL", "RJCT").map { cafe.copy(status = it) }
        val conTodo = NormalizarMovimientos.normalizar("tr", listOf(cafe) + otros + cafe)
        val soloContabilizados = NormalizarMovimientos.normalizar("tr", listOf(cafe, cafe))
        assertEquals(soloContabilizados, conTodo)
        assertEquals(2, conTodo.map { it.id }.toSet().size)
        // El que estaba pendiente y se contabiliza es el mismo movimiento la siguiente vez, con su id de siempre.
        val pendiente = cafe.copy(status = "PDNG", entryReference = "ER-9")
        assertTrue(NormalizarMovimientos.normalizar("tr", listOf(pendiente)).isEmpty())
        assertEquals("er:ER-9", NormalizarMovimientos.normalizar("tr", listOf(pendiente.copy(status = "BOOK"))).single().id)
    }

    @Test
    fun `signo por CRDT y DBIT aunque el banco mande el importe con signo`() {
        val porDescripcion = movimientos.associateBy { it.descripcion }
        assertEquals(Dinero(-4567), porDescripcion.getValue("COMPRA TARJETA SUPERMERCADO INVENTADO").importe)
        assertEquals(Dinero(200000), porDescripcion.getValue("NOMINA SEPTIEMBRE").importe)
        val soloId = movimientos.single { it.importe == Dinero(-1230) }
        assertEquals(Dinero(-1230), soloId.importe)
        assertEquals(Dinero(5000), movimientos.last().importe)
    }

    @Test
    fun `fecha de contabilizacion, si falta la de valor y si falta la de operacion`() {
        assertEquals(LocalDate.of(2026, 9, 28), movimientos.single { it.id == "er:ER-0001" }.fecha)
        assertEquals(LocalDate.of(2026, 9, 25), movimientos.single { it.importe == Dinero(-1230) }.fecha)
        assertEquals(LocalDate.of(2026, 9, 24), movimientos.last().fecha)
    }

    @Test
    fun `descripcion en una linea y contraparte segun el sentido`() {
        val compra = movimientos.single { it.id == "er:ER-0001" }
        assertEquals("COMPRA TARJETA SUPERMERCADO INVENTADO", compra.descripcion)
        assertEquals("SUPERMERCADO INVENTADO SL", compra.contraparte)
        val nomina = movimientos.single { it.descripcion == "NOMINA SEPTIEMBRE" }
        assertEquals("EMPRESA FICTICIA SA", nomina.contraparte)
        val sinDatos = movimientos.last()
        assertEquals("", sinDatos.descripcion)
        assertNull(sinDatos.contraparte)
    }

    @Test
    fun `sin categoria y con origen banco`() {
        assertTrue(movimientos.all { it.categoria == null && it.origenCategoria == null && it.parId == null })
        assertTrue(movimientos.all { it.origen == OrigenMovimiento.BANCO && it.cuentaId == "cuenta-1" })
    }

    @Test
    fun `entry_reference va antes que transaction_id`() {
        assertTrue(movimientos.any { it.id == "er:ER-0001" })
        assertTrue(movimientos.none { it.id == "tx:tx-volatil-1" })
    }

    @Test
    fun `sin entry_reference no se usa el transaction_id, que cambia en cada lectura`() {
        // Trade Republic: el transaction_id cambia al volver a pedir la lista; el identificador tiene que ser el mismo.
        assertTrue(movimientos.none { it.id.startsWith("tx:") })
        val soloId = movimientos.single { it.importe == Dinero(-1230) }
        assertTrue(soloId.id.startsWith("h:"))
        val otraVez = NormalizarMovimientos.normalizar("cuenta-1", descarga)
        assertTrue(otraVez.any { it.id == soloId.id })
    }

    @Test
    fun `dos cafes iguales el mismo dia son dos movimientos con ID estable`() {
        val cafes = movimientos.filter { it.descripcion == "CAFE" }
        assertEquals(2, cafes.size)
        assertNotEquals(cafes[0].id, cafes[1].id)
        assertTrue(cafes.all { it.id.startsWith("h:") && it.id.length == 34 })
        // Otra descarga (la del otro móvil o la del día siguiente) da los mismos identificadores.
        val otraVez = NormalizarMovimientos.normalizar("cuenta-1", pagina("movimientos_p1.json"))
        assertEquals(cafes.map { it.id }.toSet(), otraVez.filter { it.descripcion == "CAFE" }.map { it.id }.toSet())
        assertEquals(movimientos.map { it.id }.toSet().size, movimientos.size)
    }

    @Test
    fun `el hash cambia si cambia cualquier dato`() {
        val base = descarga.first { it.concepto == listOf("CAFE") }
        fun id(t: TransaccionBanco) = NormalizarMovimientos.normalizar("c", listOf(t)).single().id
        val original = id(base)
        assertNotEquals(original, id(base.copy(fechaContable = "2026-09-30")))
        assertNotEquals(original, id(base.copy(importe = ImporteJson("EUR", "1.51"))))
        assertNotEquals(original, id(base.copy(concepto = listOf("TE"))))
        assertNotEquals(original, id(base.copy(creditor = ParteJson("OTRA CAFETERIA"))))
        assertEquals(original, id(base.copy(transactionId = "")))
    }

    @Test
    fun `importes con mas de dos decimales se redondean a centimos sin Double`() {
        val t = descarga.first().copy(importe = ImporteJson("EUR", "0.105"), entryReference = null, transactionId = null)
        assertEquals(Dinero(-11), NormalizarMovimientos.normalizar("c", listOf(t)).single().importe)
    }
}
