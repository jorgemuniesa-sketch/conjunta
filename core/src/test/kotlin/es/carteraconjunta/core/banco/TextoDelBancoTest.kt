package es.carteraconjunta.core.banco

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todo el texto útil que da el banco va a la descripción y a la contraparte, sin repetir, y el identificador de un
 * movimiento sin `entry_reference` se sigue calculando como siempre. Respuestas grabadas e inventadas.
 */
class TextoDelBancoTest {

    private fun pagina(nombre: String): List<TransaccionBanco> =
        ClienteEnableBanking.JSON.decodeFromString(TransaccionesJson.serializer(), Utiles.recurso(nombre)).transactions

    private val transacciones = pagina("movimientos_textos.json")
    private val movimientos = NormalizarMovimientos.normalizar("conjunta", transacciones)

    @Test
    fun `lee la nota, las cuentas y los textos con etiquetas sin hacer fallar la pagina`() {
        assertEquals(7, movimientos.size)
    }

    @Test
    fun `el concepto y detras la nota, sin repetir`() {
        assertEquals("COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA VALENCIA 02/10 · Compra de la semana", movimientos[0].descripcion)
        // Las líneas repetidas cuentan una vez y la que es solo un número (el teléfono del Bizum) se quita.
        assertEquals("BIZUM DE ANA GIL", movimientos[3].descripcion)
        assertEquals("ANA GIL", movimientos[3].contraparte)
    }

    @Test
    fun `sin concepto, la operacion del banco si dice algo mas que el tipo`() {
        assertEquals("RECIBO IBERDROLA CLIENTES SAU", movimientos[2].descripcion)
        assertTrue(NormalizarMovimientos.diceMasQueLaOperacion("RECIBO IBERDROLA CLIENTES SAU"))
        // «TRANSFERENCIA EMITIDA» o «Savings plan execution» solo dicen qué operación es: no se copian.
        assertFalse(NormalizarMovimientos.diceMasQueLaOperacion("TRANSFERENCIA EMITIDA"))
        assertFalse(NormalizarMovimientos.diceMasQueLaOperacion("Savings plan execution"))
        assertFalse(NormalizarMovimientos.diceMasQueLaOperacion("Card transaction"))
        assertFalse(NormalizarMovimientos.diceMasQueLaOperacion("Abono de intereses"))
        assertEquals("", movimientos[1].descripcion)
    }

    @Test
    fun `sin nombre ni concepto, el IBAN de la otra parte`() {
        assertEquals("ES91 2100 0418 4502 0005 1332", movimientos[1].contraparte)
        assertEquals("PMNT/ICDT: TRANSFERENCIA EMITIDA", movimientos[1].codigoBanco)
        // Con concepto no hace falta: la contraparte sigue siendo el nombre.
        assertEquals("ANA GIL", movimientos[3].contraparte)
        assertEquals("ES91 2100 0418 4502 0005 1332", NormalizarMovimientos.iban("es91 2100 0418 4502 0005 1332"))
        assertNull(NormalizarMovimientos.iban("ES91"))
    }

    @Test
    fun `la cuenta de la otra parte se guarda aparte, haya concepto o no`() {
        assertEquals("ES91 2100 0418 4502 0005 1332", movimientos[1].cuentaOtraParte)
        // Con concepto y nombre: la contraparte es el nombre, pero la cuenta de quien manda el Bizum también queda.
        assertEquals("ES76 2077 0024 0031 0257 5766", movimientos[3].cuentaOtraParte)
        // Otra identificación que no es un IBAN, o algo que no lo parece, no.
        assertNull(movimientos[0].cuentaOtraParte)
        assertNull(movimientos[5].cuentaOtraParte)
        assertNull(movimientos[6].cuentaOtraParte)
    }

    @Test
    fun `de un concepto SEPA con etiquetas queda el para que y quien`() {
        assertEquals("Cuota Oktober Gimnasio Inventado", movimientos[4].descripcion)
        assertEquals("Gimnasio Inventado GmbH", movimientos[4].contraparte)
    }

    @Test
    fun `lo que llega sin texto sigue sin texto`() {
        // La ejecución de un plan: la operación solo dice qué es, la otra cuenta no es un IBAN y la nota es un número.
        val plan = movimientos[5]
        assertEquals("", plan.descripcion)
        assertNull(plan.contraparte)
        assertEquals(Dinero(-2_500), plan.importe)
        // Formas raras: una nota que es un objeto, una cuenta que es un texto suelto.
        assertEquals("", movimientos[6].descripcion)
        assertNull(movimientos[6].contraparte)
    }

    @Test
    fun `el identificador es el de siempre aunque cambie la descripcion`() {
        // Lo mismo leído como hasta ahora: sin nota, sin cuentas, sin la operación.
        val antes = transacciones.map { it.copy(nota = null, cuentaAcreedor = null, cuentaDeudor = null, codigoBanco = null) }
        val antiguos = NormalizarMovimientos.normalizar("conjunta", antes)
        assertEquals(antiguos.map { it.id }, movimientos.map { it.id })
        // Y es el hash del concepto y el nombre en bruto, como se guardaba.
        val bizum = transacciones[3]
        assertEquals(
            NormalizarMovimientos.idPorHash(movimientos[3].fecha, Dinero(2_000), "BIZUM DE ANA GIL BIZUM DE ANA GIL 0034600000000", "ANA GIL", 1),
            movimientos[3].id,
        )
        assertEquals("BIZUM DE ANA GIL BIZUM DE ANA GIL 0034600000000", NormalizarMovimientos.descripcion(bizum.concepto))
    }

    @Test
    fun `dos lecturas, una antigua y otra nueva, del mismo movimiento dan el mismo id`() {
        val nueva = transacciones[0]
        val antigua = nueva.copy(nota = null, codigoBanco = null)
        val idNuevo = NormalizarMovimientos.normalizar("c", listOf(nueva)).single().id
        val idAntiguo = NormalizarMovimientos.normalizar("c", listOf(antigua)).single().id
        assertEquals(idAntiguo, idNuevo)
        // Dos iguales en la misma descarga siguen siendo dos.
        assertEquals(2, NormalizarMovimientos.normalizar("c", listOf(nueva, nueva)).map { it.id }.toSet().size)
    }
}
