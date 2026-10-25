package es.carteraconjunta.tester.logica

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Árboles grabados (inventados) con la forma que da Compose, para comprobar que el resumen los lee como TalkBack:
 * el rol en un hijo sin texto y el texto en otro se juntan en un solo elemento, y la pestaña elegida sale como
 * «elegida», no como algo que no se puede pulsar.
 */
class ArbolesGrabadosTest {

    private fun arbol(nombre: String): Nodo {
        val texto = requireNotNull(javaClass.getResource("/arboles/$nombre")) { "falta $nombre" }.readText()
        return nodo(Json.parseToJsonElement(texto).jsonObject)
    }

    private fun nodo(o: JsonObject): Nodo {
        fun t(c: String) = (o[c] as? JsonPrimitive)?.contentOrNull
        fun b(c: String) = (o[c] as? JsonPrimitive)?.booleanOrNull ?: false
        val l = (o["limites"] as JsonArray).map { it.jsonPrimitive.int }
        return Nodo(
            limites = Rect(l[0], l[1], l[2], l[3]),
            texto = t("texto"),
            descripcion = t("descripcion"),
            estado = t("estado"),
            clase = t("clase"),
            rolDescripcion = t("rolDescripcion"),
            pulsable = b("pulsable"),
            marcable = b("marcable"),
            marcado = b("marcado"),
            seleccionado = b("seleccionado"),
            enfocableLector = b("enfocableLector"),
            posicion = (o["posicion"] as? JsonPrimitive)?.intOrNull,
            hijos = (o["hijos"] as? JsonArray)?.map { nodo(it.jsonObject) }.orEmpty(),
        )
    }

    @Test
    fun laFilaConElRolEnUnHijoSeLeeEntera() {
        val r = Resumidor.resumir(arbol("fila_rol_en_hijo.json"), 1080, 2400)
        val lineas = r.texto.lines()
        assertEquals(3, r.elementos.size)
        assertEquals("[1] texto «Avisos» (48,160)-(1032,240) 984×80", lineas[0])
        // Un solo elemento con nombre, rol y estado, como lo dice TalkBack; nada de «interruptor» suelto sin nombre.
        assertEquals(
            "[2] interruptor «Avisos de gastos grandes, Cuando un cargo pase del límite» · No seleccionado (0,300)-(1080,444) 1080×144 [pulsable]",
            lineas[1],
        )
        assertFalse(r.texto, "SIN ETIQUETA" in r.texto)
        val fila = r.elemento(2)!!
        assertEquals("Switch", fila.rol)
        assertEquals("No seleccionado", fila.estado)
        assertTrue(fila.esInterruptor)
        // Pulsarla cambiaría el ajuste: el filtro la bloquea aunque el rol venga de un hijo.
        assertNotNull(FiltroAcciones.motivoBloqueo(fila))
        // La fila de al lado, que solo abre una pantalla, sí se puede pulsar.
        assertEquals("[3] botón «Ver los avisos de este mes» (0,460)-(1080,560) 1080×100 [pulsable]", lineas[2])
        assertNull(FiltroAcciones.motivoBloqueo(r.elemento(3)!!))
    }

    @Test
    fun laPestanaElegidaSaleElegidaYNoSePulsa() = runTest {
        val r = Resumidor.resumir(arbol("pestana_elegida.json"), 1080, 2400)
        val lineas = r.texto.lines()
        assertEquals("[1] pestaña «Inicio» (0,2220)-(270,2400) 270×180 [elegida, posición 1]", lineas[0])
        assertEquals("[2] pestaña «Movimientos» (270,2220)-(540,2400) 270×180 [pulsable, posición 2]", lineas[1])
        assertEquals("[3] pestaña «Cartera» (540,2220)-(810,2400) 270×180 [pulsable, posición 3]", lineas[2])
        assertEquals(3, r.elementos.size)
        assertFalse(r.texto, "SIN ETIQUETA" in r.texto)
        assertTrue(r.elemento(1)!!.elegido)
        assertNull(FiltroAcciones.motivoBloqueo(r.elemento(2)!!))

        // Si Claude pide pulsar la ya elegida, no se toca nada y se le dice por qué.
        val pulsados = mutableListOf<String>()
        val movil = object : Dispositivo {
            override suspend fun paqueteDelante() = Paquetes.REAL
            override fun testerDelante() = false
            override suspend fun abrir(paquete: String) = true
            override suspend fun capturar() = Captura(Paquetes.REAL, null, 1080, 2400, 1080, 2400, arbol("pestana_elegida.json"))
            override suspend fun pulsar(e: Elemento): Boolean { pulsados += e.etiqueta; return true }
            override suspend fun desplazar(direccion: Direccion, zona: Elemento?) = true
            override suspend fun atras() = true
            override suspend fun esperar(ms: Long) = Unit
        }
        val peticiones = mutableListOf<JsonObject>()
        val modelo = Modelo { p ->
            peticiones += p
            val llamada = if (peticiones.size == 1) {
                Llamada("t1", "pulsar", JsonObject(mapOf("elemento" to JsonPrimitive(1), "pantalla" to JsonPrimitive("Inicio"))))
            } else {
                Llamada("t2", "terminar", JsonObject(mapOf("motivo" to JsonPrimitive("fin"))))
            }
            Respuesta(emptyList(), listOf(llamada), "tool_use", Tokens())
        }
        Agente(modelo, movil, Paquetes.REAL, Limites()).recorrer()
        assertTrue(pulsados.isEmpty())
        val segundo = peticiones[1].toString()
        assertTrue(segundo, "ya está elegida" in segundo)
    }

    @Test
    fun elPromptDelRecorridoNoCuentaComoFalloElRepartoDeLosHijos() {
        val p = Prompts.recorrido(Paquetes.REAL)
        assertTrue("nunca por cómo están repartidos los nodos hijos" in p)
        assertTrue("«elegida»" in p)
    }
}
