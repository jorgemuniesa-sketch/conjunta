package es.carteraconjunta.core.banco

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * El tipo de comercio (`merchant_category_code`) y el código de operación del banco (`bank_transaction_code`): se leen
 * si llegan, en cualquier forma, y nada raro hace fallar la lectura ni cambia el identificador. Datos inventados.
 */
class MccYCodigoBancoTest {

    private fun pagina(nombre: String): List<TransaccionBanco> =
        ClienteEnableBanking.JSON.decodeFromString(TransaccionesJson.serializer(), Utiles.recurso(nombre)).transactions

    private val transacciones = pagina("movimientos_datos_banco.json")
    private val movimientos = NormalizarMovimientos.normalizar("tr", transacciones)
    private val porImporte = movimientos.associateBy { it.importe.centimos }

    private fun id(t: TransaccionBanco) = NormalizarMovimientos.normalizar("tr", listOf(t)).single().id

    @Test
    fun `una pagina con formas raras se lee entera y sin el pendiente`() {
        assertEquals(10, movimientos.size)
        assertTrue(movimientos.none { it.importe.centimos == -500L })
    }

    @Test
    fun `un pago con tarjeta trae su tipo de comercio y su codigo de operacion`() {
        val m = movimientos.single { it.id == "er:TR-0001" }
        assertEquals("5812", m.mcc)
        assertEquals("CCRD/POSD: Card transaction", m.codigoBanco)
        // El banco no da concepto: lo que dice de la operación va aparte, no en la descripción.
        assertEquals("", m.descripcion)
        assertNull(m.contraparte)
    }

    @Test
    fun `el tipo de comercio solo si son cuatro cifras`() {
        assertEquals("6011", porImporte.getValue(-6_000).mcc) // un número
        assertEquals("0742", porImporte.getValue(-1_200).mcc) // un número sin el cero de delante
        assertEquals("5411", porImporte.getValue(-475).mcc) // un texto con espacios
        assertNull(porImporte.getValue(-840).mcc) // con una letra
        assertNull(porImporte.getValue(-990).mcc) // un objeto
        assertNull(porImporte.getValue(-100).mcc) // 0000 no es ningún comercio
        assertNull(porImporte.getValue(-200).mcc) // cinco cifras
        assertNull(porImporte.getValue(312).mcc) // null
        assertNull(porImporte.getValue(-15_000).mcc) // no viene
        assertNull(NormalizarMovimientos.mcc(JsonPrimitive("742")))
        assertNull(NormalizarMovimientos.mcc(JsonPrimitive(54.11)))
        assertNull(NormalizarMovimientos.mcc(JsonPrimitive(true)))
        assertNull(NormalizarMovimientos.mcc(buildJsonArray { }))
    }

    @Test
    fun `el codigo de operacion en todas sus formas`() {
        assertEquals("PMNT-CCRD-CWDL", porImporte.getValue(-6_000).codigoBanco)
        assertEquals("SECU/SETT: Compra de valores", porImporte.getValue(-15_000).codigoBanco)
        // Con los espacios juntos y sin los de los extremos.
        assertEquals("INTR: Abono de intereses", porImporte.getValue(312).codigoBanco)
        // Un texto suelto: sin espacios es un código; con ellos, una descripción.
        assertEquals("PMNT-RCDT-ESCT", porImporte.getValue(-1_200).codigoBanco)
        assertEquals(": Transferencia recibida", porImporte.getValue(-100).codigoBanco)
        // Un número vale como texto, y la barra de un código no se confunde con la que separa el subcódigo.
        assertEquals("17/02-B: Liquidación periódica", porImporte.getValue(-475).codigoBanco)
        // Una lista, o un objeto sin nada, es como si no viniera.
        assertNull(porImporte.getValue(-840).codigoBanco)
        assertNull(porImporte.getValue(-990).codigoBanco)
    }

    @Test
    fun `una descripcion muy larga se recorta`() {
        val largo = porImporte.getValue(-200).codigoBanco!!
        assertEquals(CodigoBanco.LARGO_MAXIMO, largo.length)
        assertTrue(largo.startsWith(": Pago con tarjeta en un comercio con un nombre larguísimo"))
        assertTrue(largo.endsWith("…"))
        // Un código de más de 35 caracteres, también.
        val codigo = CodigoBanco.crear("X".repeat(80), null, null)!!
        assertEquals(CodigoBanco.LARGO_CODIGO, codigo.codigo!!.length)
        // Sin partir un emoji en dos.
        val emoji = CodigoBanco.crear(null, null, "a".repeat(116) + "😀" + "b".repeat(10))!!
        assertTrue(emoji.texto.length <= CodigoBanco.LARGO_MAXIMO)
        assertTrue(emoji.texto.none { Character.isHighSurrogate(it) })
    }

    @Test
    fun `lo guardado se vuelve a leer igual`() {
        val casos = listOf(
            CodigoBanco("PMNT", "CCRD", "Pago con tarjeta"),
            CodigoBanco("CCRD", null, null),
            CodigoBanco(null, "POSD", null),
            CodigoBanco(null, null, "Intereses: liquidación de septiembre"),
            CodigoBanco("17", "02-B", "Liquidación periódica"),
        )
        for (c in casos) assertEquals(c.texto, c, CodigoBanco.deTexto(c.texto))
        assertEquals("PMNT/CCRD: Pago con tarjeta", casos[0].texto)
        assertEquals("/POSD", casos[2].texto)
        assertEquals(": Intereses: liquidación de septiembre", casos[3].texto)
        assertNull(CodigoBanco.deTexto(null))
        assertNull(CodigoBanco.deTexto("  "))
        // Lo que se lee dos veces no cambia: el recorte también es estable.
        for (m in movimientos.filter { it.codigoBanco != null }) assertEquals(m.codigoBanco, CodigoBanco.deTexto(m.codigoBanco)!!.texto)
    }

    @Test
    fun `las partes de los codigos en mayusculas`() {
        assertEquals(listOf("PMNT", "CCRD", "POSD"), CodigoBanco("PMNT-ccrd", "posd", "Pago con tarjeta").partes)
        assertEquals(emptyList<String>(), CodigoBanco(null, null, "SECU").partes)
        val objeto = buildJsonObject {
            put("code", "  SECU ")
            put("sub_code", "")
            put("description", "\tCompra\u0000 de valores\n")
        }
        assertEquals(CodigoBanco("SECU", null, "Compra de valores"), CodigoBanco.leer(objeto))
    }

    @Test
    fun `el identificador no cambia por traer o no estos datos`() {
        // Con entry_reference.
        val tarjeta = transacciones.first { it.entryReference == "TR-0001" }
        assertEquals(id(tarjeta), id(tarjeta.copy(mcc = null, codigoBanco = null)))
        assertEquals("er:TR-0001", id(tarjeta))
        // Sin él: el hash de fecha, importe, texto y repetición, que no los lleva.
        val cajero = transacciones[1]
        assertTrue(id(cajero).startsWith("h:"))
        assertEquals(id(cajero), id(cajero.copy(mcc = null, codigoBanco = null)))
        assertEquals(id(cajero), id(cajero.copy(mcc = JsonPrimitive("5411"), codigoBanco = JsonPrimitive("OTRO-CODIGO"))))
        assertEquals(
            NormalizarMovimientos.idPorHash(
                java.time.LocalDate.parse("2026-09-28"), es.carteraconjunta.core.Dinero(-6_000), "", null, 1,
            ),
            id(cajero),
        )
    }

    @Test
    fun `dos salidas iguales sin texto se numeran igual tengan o no datos del banco`() {
        // Trade Republic: dos pagos iguales el mismo día, uno con tipo de comercio y otro sin él.
        val base = TransaccionBanco(importe = ImporteJson("EUR", "20.00"), indicador = "DBIT", status = "BOOK", fechaContable = "2026-09-28")
        val antes = NormalizarMovimientos.normalizar("tr", listOf(base, base)).map { it.id }
        val ahora = NormalizarMovimientos.normalizar("tr", listOf(base.copy(mcc = JsonPrimitive("5411")), base)).map { it.id }
        assertEquals(antes, ahora)
        assertEquals(2, ahora.toSet().size)
    }

    @Test
    fun `las paginas de siempre se leen igual, sin estos datos`() {
        val viejas = NormalizarMovimientos.normalizar("c", pagina("movimientos_p1.json") + pagina("movimientos_p3.json"))
        assertEquals(6, viejas.size)
        assertTrue(viejas.all { it.mcc == null && it.codigoBanco == null })
    }

    @Test
    fun `el cliente lee la pagina con formas raras sin fallar`() {
        MockWebServer().use { servidor ->
            servidor.start()
            servidor.enqueue(MockResponse.Builder().code(200).body(Utiles.recurso("movimientos_datos_banco.json")).build())
            val reloj = Clock.fixed(Instant.parse("2026-10-02T08:00:00Z"), ZoneOffset.UTC)
            val cliente = ClienteEnableBanking(Utiles.APP_ID, Utiles.clave, servidor.url("/").toString(), reloj = reloj)
            val lectura = cliente.transacciones("uid-tr", null, null)
            assertTrue(lectura.completa)
            assertEquals(11, lectura.transacciones.size)
            assertEquals(movimientos, NormalizarMovimientos.normalizar("tr", lectura.transacciones))
        }
    }
}
