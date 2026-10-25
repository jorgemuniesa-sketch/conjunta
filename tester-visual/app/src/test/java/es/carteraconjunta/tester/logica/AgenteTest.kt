package es.carteraconjunta.tester.logica

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** El bucle de la revisión con un móvil y un modelo de mentira: sin red ni Android. */
class AgenteTest {

    private val elegido = Paquetes.REAL

    /** Un móvil con una pantalla fija: un botón «Movimientos», un botón «Borrar» y un campo de texto. */
    private inner class MovilFalso : Dispositivo {
        var delante: String? = elegido
        var testerVisible = false
        val pulsados = mutableListOf<String>()
        val abiertos = mutableListOf<String>()
        var desplazamientos = 0
        var atrases = 0
        var capturas = 0

        val arbol = Nodo(
            Rect(0, 0, 1000, 2000),
            hijos = listOf(
                Nodo(Rect(0, 1800, 250, 1900), texto = "Movimientos", pulsable = true),
                Nodo(Rect(800, 100, 900, 200), descripcion = "Borrar", pulsable = true),
                Nodo(Rect(0, 300, 1000, 400), editable = true, pista = "Buscar"),
            ),
        )

        override suspend fun paqueteDelante() = delante
        override fun testerDelante() = testerVisible
        override suspend fun abrir(paquete: String): Boolean {
            abiertos += paquete
            delante = paquete
            return true
        }
        override suspend fun capturar(): Captura {
            capturas++
            return Captura(delante, "SU1BR0VO", 500, 1000, 1000, 2000, arbol)
        }
        override suspend fun pulsar(e: Elemento): Boolean {
            pulsados += e.etiqueta
            return true
        }
        override suspend fun desplazar(direccion: Direccion, zona: Elemento?): Boolean {
            desplazamientos++
            return true
        }
        override suspend fun atras(): Boolean {
            atrases++
            return true
        }
        override suspend fun esperar(ms: Long) = Unit
    }

    /** Un modelo que responde lo que le toque en cada paso y guarda lo que le llega. */
    private class ModeloFalso(private val pasos: List<List<Llamada>>, private val tokensPorPaso: Long = 1000) : Modelo {
        val peticiones = mutableListOf<JsonObject>()
        override suspend fun enviar(peticion: JsonObject): Respuesta {
            peticiones += peticion
            val llamadas = pasos.getOrElse(peticiones.size - 1) { listOf(ll("terminar", "motivo" to "fin")) }
            return Respuesta(emptyList(), llamadas, "tool_use", Tokens(entrada = tokensPorPaso))
        }
    }

    private companion object {
        fun ll(nombre: String, vararg campos: Pair<String, Any>) = Llamada(
            "toolu_$nombre",
            nombre,
            JsonObject(campos.associate { (k, v) -> k to if (v is Int) JsonPrimitive(v) else JsonPrimitive(v.toString()) }),
        )
    }

    private fun texto(p: JsonObject): String =
        p["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray.last().jsonObject["text"]!!.jsonPrimitive.content

    @Test
    fun anotaPulsaLoSeguroBloqueaLoPeligrosoYTermina() = runTest {
        val movil = MovilFalso()
        val modelo = ModeloFalso(
            listOf(
                listOf(
                    ll("anotar", "pantalla" to "Inicio", "gravedad" to "alta", "categoria" to "colores_contraste", "titulo" to "Poco contraste", "detalle" to "x"),
                    ll("pulsar", "elemento" to 2, "pantalla" to "Inicio"),
                ),
                listOf(ll("pulsar", "elemento" to 1, "pantalla" to "Inicio")),
                listOf(ll("pulsar", "elemento" to 3, "pantalla" to "Movimientos")),
                listOf(ll("desplazar", "direccion" to "abajo", "pantalla" to "Movimientos"), ll("atras", "pantalla" to "Movimientos")),
                listOf(ll("terminar", "motivo" to "Visto todo")),
            ),
        )
        val agente = Agente(modelo, movil, elegido, Limites(pasosMax = 20))
        agente.recorrer()

        assertEquals("Claude terminó el recorrido", agente.motivoFin)
        assertEquals(5, agente.paso)
        // «Borrar» (2) y el campo de texto (3) no llegan al móvil; «Movimientos» (1) sí.
        assertEquals(listOf("Movimientos"), movil.pulsados)
        // Solo una acción por paso: el desplazamiento sí, el «atrás» del mismo paso no.
        assertEquals(1, movil.desplazamientos)
        assertEquals(0, movil.atrases)
        assertEquals(1, agente.hallazgos.size)
        assertEquals(Gravedad.ALTA, agente.hallazgos[0].gravedad)
        assertEquals(Categoria.COLORES, agente.hallazgos[0].categoria)
        assertEquals(Tokens(entrada = 5000), agente.tokens)

        // Claude se entera de lo bloqueado en el paso siguiente.
        val segundo = texto(modelo.peticiones[1])
        assertTrue(segundo, "BLOQUEADO por el tester" in segundo && "«Borrar»" in segundo)
        val cuarto = texto(modelo.peticiones[3])
        assertTrue(cuarto, "campo de texto" in cuarto && "BLOQUEADO" in cuarto)
        val quinto = texto(modelo.peticiones[4])
        assertTrue(quinto, "Se ignoró «atras»" in quinto)
        // El historial lleva lo anotado y las pantallas vistas.
        assertTrue(segundo, "- [alta] Inicio: Poco contraste" in segundo)
        assertTrue(segundo, "Pantallas vistas (veces): Inicio (1)" in segundo)
        // Cada paso lleva la captura antes del texto.
        val contenido = modelo.peticiones[0]["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        assertEquals("image", contenido[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertTrue(texto(modelo.peticiones[0]).contains("reducida a 500×1000"))
    }

    @Test
    fun siLaAppSeSaleLaVuelveAAbrir() = runTest {
        val movil = MovilFalso()
        var veces = 0
        val modelo = Modelo { _ ->
            veces++
            // Tras el primer paso, la app «se va» al escritorio.
            if (veces == 1) movil.delante = "com.nothing.launcher"
            Respuesta(emptyList(), listOf(if (veces < 2) ll("atras", "pantalla" to "Inicio") else ll("terminar", "motivo" to "fin")), "tool_use", Tokens())
        }
        val agente = Agente(modelo, movil, elegido, Limites())
        agente.recorrer()
        // Una al empezar y otra al salirse.
        assertEquals(listOf(elegido, elegido), movil.abiertos)
        // El «atrás» no se hizo: delante ya no estaba la app elegida.
        assertEquals(0, movil.atrases)
        assertEquals(2, agente.paso)
    }

    @Test
    fun conElTesterDelanteEsperaSinCapturarNiPreguntar() = runTest {
        val movil = MovilFalso()
        movil.testerVisible = true
        var esperas = 0
        val conEspera = object : Dispositivo by movil {
            override suspend fun esperar(ms: Long) {
                esperas++
                if (esperas == 5) movil.testerVisible = false
            }
        }
        val modelo = ModeloFalso(emptyList())
        val agente = Agente(modelo, conEspera, elegido, Limites())
        agente.recorrer()
        assertTrue(esperas >= 5)
        assertEquals(1, modelo.peticiones.size)
        assertEquals(1, movil.capturas)
    }

    @Test
    fun respetaElMaximoDePasosYElTopeDeTokens() = runTest {
        val sinFin = List(100) { listOf(ll("desplazar", "direccion" to "abajo", "pantalla" to "Lista")) }
        val porPasos = Agente(ModeloFalso(sinFin), MovilFalso(), elegido, Limites(pasosMax = 3))
        porPasos.recorrer()
        assertEquals(3, porPasos.paso)
        assertTrue(porPasos.motivoFin.contains("máximo de 3 pasos"))

        val porTokens = Agente(ModeloFalso(sinFin, tokensPorPaso = 40_000), MovilFalso(), elegido, Limites(pasosMax = 80, tokensMax = 100_000))
        porTokens.recorrer()
        assertEquals(3, porTokens.paso)
        assertTrue(porTokens.motivoFin.contains("tope"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun noRevisaOtrosPaquetes() {
        Agente(ModeloFalso(emptyList()), MovilFalso(), "com.android.settings", Limites())
    }

    @Test
    fun elCierreUsaLaEntregaDeClaude() = runTest {
        val movil = MovilFalso()
        val pasos = listOf(
            listOf(ll("anotar", "pantalla" to "Inicio", "gravedad" to "media", "categoria" to "textos", "titulo" to "Errata", "detalle" to "x"), ll("terminar", "motivo" to "ya")),
            listOf(ll("entregar", "informe" to "INFORME DE CLAUDE", "prompt_arreglo" to "PROMPT DE CLAUDE")),
        )
        val modelo = ModeloFalso(pasos, tokensPorPaso = 10)
        val agente = Agente(modelo, movil, elegido, Limites(), ahora = { 1_700_000_000_000 })
        agente.recorrer()
        val r = agente.cerrar()
        assertTrue(r.deClaude)
        assertEquals("INFORME DE CLAUDE", r.informe)
        assertEquals("PROMPT DE CLAUDE", r.promptArreglo)
        assertEquals(20, r.tokens.total)
        assertEquals(1_700_000_000_000, r.fecha)
        // La última petición va con la herramienta de entrega y los hallazgos en bruto.
        val final = modelo.peticiones.last()
        assertEquals("entregar", final["tools"]!!.jsonArray.single().jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(texto(final).contains("[Media] Errata"))
        assertFalse(final["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray.any { it.jsonObject["type"]!!.jsonPrimitive.content == "image" })
    }

    @Test
    fun sinEntregaQuedaElInformeLocal() = runTest {
        val modelo = ModeloFalso(listOf(listOf(ll("anotar", "pantalla" to "Cartera", "gravedad" to "critica", "categoria" to "uso", "titulo" to "No se ve el total", "detalle" to "x"), ll("terminar", "motivo" to "ya"))))
        val agente = Agente(modelo, MovilFalso(), elegido, Limites())
        agente.recorrer()
        val r = agente.cerrar()
        assertFalse(r.deClaude)
        assertTrue(r.informe, r.informe.contains("Crítica (1)"))
        assertTrue(r.promptArreglo, r.promptArreglo.contains("A1. [Crítica · Uso] Cartera: No se ve el total"))
        assertTrue(r.promptArreglo.contains("docs/DISENO.md"))
    }
}
