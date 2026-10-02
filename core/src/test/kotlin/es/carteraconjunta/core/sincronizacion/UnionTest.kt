package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class UnionTest {

    private fun r(clave: String, t: Long, origen: String, borrado: Boolean = false, valor: String = "x") =
        Registro("plans", clave, t, origen, borrado, buildJsonObject { put("amount", valor) })

    @Test
    fun ganaElMasReciente() {
        assertTrue(Union.gana(r("1", 20, "b"), r("1", 10, "a")))
        assertFalse(Union.gana(r("1", 10, "a"), r("1", 20, "b")))
    }

    @Test
    fun enEmpateGanaElOrigenMenor() {
        assertTrue(Union.gana(r("1", 10, "a"), r("1", 10, "b")))
        assertFalse(Union.gana(r("1", 10, "b"), r("1", 10, "a")))
    }

    @Test
    fun unBorradoGanaComoCualquierCambio() {
        assertTrue(Union.gana(r("1", 30, "b", borrado = true), r("1", 20, "a")))
        assertFalse(Union.gana(r("1", 10, "b", borrado = true), r("1", 20, "a")))
    }

    @Test
    fun elDesempateNoDependeDelOrdenDeLosCampos() {
        val a = Registro("t", "1", 5, "a", false, buildJsonObject { put("x", 1); put("y", 2) })
        val b = Registro("t", "1", 5, "a", false, buildJsonObject { put("y", 2); put("x", 1) })
        assertEquals(0, Union.comparar(a, b))
        assertEquals(Union.canonico(a.datos), Union.canonico(b.datos))
    }

    @Test
    fun aplicarDevuelveSoloLoQueCambiaYEsIdempotente() {
        val local = mutableMapOf("1" to r("1", 10, "a"), "2" to r("2", 50, "a"))
        val recibidos = listOf(r("1", 20, "b", valor = "nuevo"), r("2", 40, "b"), r("3", 5, "b"))
        val cambios = Union.aplicar(recibidos) { _, c -> local[c] }
        assertEquals(listOf("1", "3"), cambios.map { it.clave })
        cambios.forEach { local[it.clave] = it }
        assertTrue(Union.aplicar(recibidos) { _, c -> local[c] }.isEmpty())
    }

    @Test
    fun siLlegaDosVecesLaMismaFilaQuedaLaGanadora() {
        val cambios = Union.aplicar(listOf(r("1", 10, "b"), r("1", 30, "b", valor = "buena"), r("1", 20, "b"))) { _, _ -> null }
        assertEquals(1, cambios.size)
        assertEquals(30L, cambios.single().actualizadoEn)
    }

    @Test
    fun laUnionEsConmutativaEIdempotente() {
        val aleatorio = Random(7)
        val origenes = listOf("a", "b", "c")
        fun lote() = List(40) {
            r(
                clave = aleatorio.nextInt(10).toString(),
                t = aleatorio.nextLong(5),
                origen = origenes[aleatorio.nextInt(3)],
                borrado = aleatorio.nextInt(4) == 0,
                valor = aleatorio.nextInt(3).toString(),
            )
        }
        val lotes = List(4) { lote() }
        fun unir(orden: List<List<Registro>>): Map<String, Registro> {
            val estado = mutableMapOf<String, Registro>()
            for (l in orden) Union.aplicar(l) { _, c -> estado[c] }.forEach { estado[it.clave] = it }
            return estado
        }
        val referencia = unir(lotes)
        assertEquals(referencia, unir(lotes.reversed()))
        assertEquals(referencia, unir(listOf(lotes[2], lotes[0], lotes[3], lotes[1])))
        assertEquals(referencia, unir(lotes + lotes))
    }

    @Test
    fun marcaDeAguaPorOrigen() {
        val marca = MarcaDeAgua().avanzar(listOf(r("1", 10, "a"), r("2", 30, "a"), r("3", 5, "b")))
        assertEquals(mapOf("a" to 30L, "b" to 5L), marca.porOrigen)
        assertFalse(marca.necesita(r("x", 29, "a")))
        assertTrue(marca.necesita(r("x", 30, "a")))
        assertTrue(marca.necesita(r("x", 1, "c")))
        assertEquals(marca, marca.avanzar(listOf(r("1", 1, "a"))))
        assertEquals(marca, MarcaDeAgua.deTexto(marca.aTexto()))
    }

    @Test
    fun noSeDevuelveAlOtroLoQueHizoEl() {
        val locales = sequenceOf(r("1", 10, "a"), r("2", 20, "b"), r("3", 30, "b"), r("4", 1, "viejo"))
        val marca = MarcaDeAgua(mapOf("b" to 25L))
        assertEquals(listOf("1", "4"), Union.paraEnviar(locales, marca, idOtro = "c").filter { it.origen != "b" }.map { it.clave })
        assertEquals(listOf("3"), Union.paraEnviar(locales, marca, idOtro = "c").filter { it.origen == "b" }.map { it.clave })
        assertEquals(listOf("2", "3"), Union.paraEnviar(locales, MarcaDeAgua(), idOtro = "a").filter { it.origen == "b" }.map { it.clave })
        assertTrue(Union.paraEnviar(locales, MarcaDeAgua(), idOtro = "a").none { it.origen == "a" })
    }

    @Test
    fun secretosGanaElMasRecienteYEnEmpateElOrigenMenor() {
        val locales = mapOf(
            "eodhd.token" to Secreto("viejo", 10, "a"),
            "eb.p1.pkcs8" to Secreto("local", 50, "a"),
            "sesion.1" to Secreto("s", 20, "b"),
        )
        val recibidos = mapOf(
            "eodhd.token" to Secreto("nuevo", 20, "b"),
            "eb.p1.pkcs8" to Secreto("remoto", 40, "b"),
            "sesion.1" to Secreto("", 20, "a", borrado = true),
            "sesion.2" to Secreto("s2", 1, "b"),
        )
        val cambios = Union.unirSecretos(locales, recibidos)
        assertEquals(setOf("eodhd.token", "sesion.1", "sesion.2"), cambios.keys)
        assertTrue(cambios.getValue("sesion.1").borrado)
    }

    @Test
    fun relojQueNoRetrocede() {
        assertEquals(1000L, Union.siguienteActualizadoEn(1000, 500))
        assertEquals(2001L, Union.siguienteActualizadoEn(1000, 2000))
    }

    @Test
    fun registroSinDatosParaUnBorrado() {
        val borrado = Registro("plans", "1", 1, "a", true, JsonObject(emptyMap()))
        assertTrue(Union.gana(borrado, Registro("plans", "1", 0, "a", false, JsonObject(mapOf("x" to JsonPrimitive(1))))))
    }
}
