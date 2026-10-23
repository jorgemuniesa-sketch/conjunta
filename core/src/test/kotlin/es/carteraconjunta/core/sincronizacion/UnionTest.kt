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

    // ---- Cuentas: el alias y el titular se unen aparte de lo que viene del banco ----

    /** La cuenta como la tenían los dos móviles: la leyó del banco el móvil b. */
    private val inicial = cuentaInventada(t = 100, origen = "b", saldo = 1_000)

    @Test
    fun elAliasNoVuelveAtrasAunqueElOtroLeaElBancoDespues() {
        // El móvil a cambia el alias y el titular en 200; el b, que aún no lo sabe, lee el banco en 300.
        val conAlias = inicial.conAjustes("Casa", "p1", en = 200, origen = "a")
        val leida = inicial.leidaDelBanco(t = 300, origen = "b", saldo = 2_000)
        val unida = Union.unir(conAlias, leida)
        assertEquals(unida, Union.unir(leida, conAlias))
        assertEquals(2_000L, unida.entero("balance_cents"))
        assertEquals(300L, unida.entero("last_sync"))
        assertEquals("Casa", unida.texto("alias"))
        assertEquals("p1", unida.texto("owner"))
        // La fila conserva la hora y el origen de lo del banco, y los ajustes los suyos.
        assertEquals(300L, unida.actualizadoEn)
        assertEquals("b", unida.origen)
        assertEquals(200L, unida.entero("ajustes_en"))
        assertEquals("a", unida.texto("ajustes_origen"))
        // Unirla otra vez con cualquiera de las dos, o con la de antes de todo, no cambia nada.
        for (vieja in listOf(conAlias, leida, inicial)) {
            assertEquals(unida, Union.unir(unida, vieja))
            assertEquals(unida, Union.unir(vieja, unida))
        }
    }

    @Test
    fun cambiarElAliasNoPisaUnSaldoMasRecienteQueAunNoHabiaLlegado() {
        // Al revés: b lee el banco en 300 y a, con la fila antigua, cambia el alias en 400.
        val leida = inicial.leidaDelBanco(t = 300, origen = "b", saldo = 2_000)
        val conAlias = inicial.conAjustes("Casa", "conjunta", en = 400, origen = "a")
        val unida = Union.unir(leida, conAlias)
        assertEquals(unida, Union.unir(conAlias, leida))
        assertEquals(2_000L, unida.entero("balance_cents"))
        assertEquals("Casa", unida.texto("alias"))
        assertEquals(300L, unida.actualizadoEn)

        // Aunque el cambio de alias hubiera sellado también la fila entera, el saldo que manda es el de la fila que gana.
        val selloEntero = conAlias.copy(actualizadoEn = 250, origen = "a")
        val otra = Union.unir(leida, selloEntero)
        assertEquals(2_000L, otra.entero("balance_cents"))
        assertEquals("Casa", otra.texto("alias"))
    }

    @Test
    fun entreDosCambiosDeAliasGanaElMasRecienteYEnEmpateElOrigenMenor() {
        val deA = inicial.conAjustes("Casa", "p1", en = 200, origen = "a")
        val deB = inicial.conAjustes("Nómina", "p2", en = 250, origen = "b")
        assertEquals("Nómina", Union.unir(deA, deB).texto("alias"))
        assertEquals("p2", Union.unir(deB, deA).texto("owner"))

        val empateB = inicial.conAjustes("Nómina", "p2", en = 200, origen = "b")
        assertEquals("Casa", Union.unir(deA, empateB).texto("alias"))
        assertEquals("Casa", Union.unir(empateB, deA).texto("alias"))
        assertEquals("a", Union.unir(empateB, deA).texto("ajustes_origen"))

        // Quitar el alias también es un cambio: gana si es el más reciente.
        val sinAlias = deB.conAjustes(null, "p2", en = 300, origen = "a")
        assertEquals(null, Union.unir(deB, sinAlias).texto("alias"))
        assertEquals(300L, Union.unir(sinAlias, deB).entero("ajustes_en"))
    }

    @Test
    fun sinSelloDeAjustesLaFilaSeUneEnteraComoSiempre() {
        // Filas de antes de esta regla, o cuentas a las que nadie ha tocado el alias: gana la fila más reciente, entera.
        val vieja = cuentaInventada(t = 100, origen = "a", saldo = 1_000, alias = "Casa", titular = "p1")
        val nueva = cuentaInventada(t = 300, origen = "b", saldo = 2_000, alias = null)
        assertEquals(nueva, Union.unir(vieja, nueva))
        assertEquals(nueva, Union.unir(nueva, vieja))
        assertTrue(Union.aplicar(listOf(vieja)) { _, _ -> nueva }.isEmpty())

        // Un sello que no es de esta app (hora negativa, origen que no es de un móvil) no cuenta como sello.
        val rara = vieja.conAjustes("Rara", "p1", en = -5, origen = "a")
        val sinOrigen = vieja.conAjustes("Rara", "p1", en = 500, origen = "no es un móvil")
        assertEquals(nueva, Union.unir(rara, nueva))
        assertEquals(nueva, Union.unir(nueva, sinOrigen))
        assertEquals(100L, sinOrigen.horaMasAlta)
        assertEquals(500L, vieja.conAjustes("Casa", "p1", en = 500, origen = "a").horaMasAlta)
    }

    @Test
    fun unaCuentaBorradaConservaSusAjustesYUnBorradoSinDatosNoLosInventa() {
        val conAlias = inicial.conAjustes("Casa", "p1", en = 200, origen = "a")
        val borrada = inicial.leidaDelBanco(t = 300, origen = "b", saldo = 0).copy(borrado = true)
        val unida = Union.unir(conAlias, borrada)
        assertTrue(unida.borrado)
        assertEquals("Casa", unida.texto("alias"))
        assertEquals(unida, Union.unir(borrada, conAlias))

        val sinDatos = Registro("accounts", inicial.clave, 300, "b", true, JsonObject(emptyMap()))
        val otra = Union.unir(conAlias, sinDatos)
        assertTrue(otra.borrado)
        assertEquals("Casa", otra.texto("alias"))
        assertEquals(setOf("alias", "owner", "ajustes_en", "ajustes_origen"), otra.datos.keys)
    }

    @Test
    fun aplicarDevuelveLaFilaUnidaYNoCambiaNadaLaSegundaVez() {
        val conAlias = inicial.conAjustes("Casa", "p1", en = 200, origen = "a")
        val leida = inicial.leidaDelBanco(t = 300, origen = "b", saldo = 2_000)
        val esperada = leida.conAjustes("Casa", "p1", en = 200, origen = "a")

        // En a (tiene el alias) llega la lectura de b; en b (tiene la lectura) llega el alias de a.
        assertEquals(listOf(esperada), Union.aplicar(listOf(leida)) { _, _ -> conAlias })
        assertEquals(listOf(esperada), Union.aplicar(listOf(conAlias)) { _, _ -> leida })
        // Repetidos, desordenados o antiguos: ya no cambian nada.
        assertTrue(Union.aplicar(listOf(leida, conAlias, inicial, esperada)) { _, _ -> esperada }.isEmpty())
        // Y si llegan los dos juntos a un móvil que no tenía la cuenta, se guarda ya unida.
        assertEquals(listOf(esperada), Union.aplicar(listOf(inicial, leida, conAlias)) { _, _ -> null })
    }

    @Test
    fun unaFilaUnidaViajaPorSusAjustesAunqueElRestoSeaDelOtro() {
        // En el móvil a: lo del banco es de b (no se le devuelve), pero el alias lo cambió a y b aún no lo tiene.
        val unida = inicial.leidaDelBanco(t = 300, origen = "b", saldo = 2_000).conAjustes("Casa", "p1", en = 200, origen = "a")
        val sinAlias = MarcaDeAgua(mapOf("a" to 150L))
        assertEquals(listOf(unida), Union.paraEnviar(sequenceOf(unida), sinAlias, idOtro = "b"))
        assertTrue(sinAlias.necesita(unida))
        // Cuando b ya lo ha recibido su marca lo cubre, y no se le envía más.
        val conAlias = sinAlias.avanzar(listOf(unida))
        assertEquals(mapOf("a" to 200L, "b" to 300L), conAlias.porOrigen)
        assertTrue(Union.paraEnviar(sequenceOf(unida), MarcaDeAgua(mapOf("a" to 201L)), idOtro = "b").isEmpty())
        // Unos ajustes que hizo el propio b no se le devuelven.
        val deB = unida.conAjustes("Nómina", "p2", en = 400, origen = "b")
        assertTrue(Union.paraEnviar(sequenceOf(deB), MarcaDeAgua(mapOf("a" to 150L)), idOtro = "b").isEmpty())
        // Y al tercero, que no conoce a ninguno de los dos, sí.
        assertEquals(listOf(deB), Union.paraEnviar(sequenceOf(deB), MarcaDeAgua(), idOtro = "c"))
    }

    @Test
    fun laUnionDeCuentasEsConmutativaAsociativaEIdempotente() {
        val aleatorio = Random(11)
        val origenes = listOf("a", "b", "c")
        fun lote() = List(40) {
            val ajustesEn = aleatorio.nextLong(4)
            cuentaInventada(
                t = aleatorio.nextLong(5),
                origen = origenes[aleatorio.nextInt(3)],
                saldo = aleatorio.nextLong(3),
                alias = listOf(null, "Casa", "Nómina")[aleatorio.nextInt(3)],
                titular = listOf("p1", "conjunta")[aleatorio.nextInt(2)],
                ajustesEn = ajustesEn,
                ajustesOrigen = if (ajustesEn == 0L) "" else origenes[aleatorio.nextInt(3)],
                borrado = aleatorio.nextInt(6) == 0,
                clave = "cta-" + aleatorio.nextInt(6),
            )
        }
        val lotes = List(5) { lote() }
        fun unir(orden: List<List<Registro>>): Map<String, Registro> {
            val estado = mutableMapOf<String, Registro>()
            for (l in orden) Union.aplicar(l) { _, c -> estado[c] }.forEach { estado[it.clave] = it }
            return estado
        }
        val referencia = unir(lotes)
        assertEquals(6, referencia.size)
        assertEquals(referencia, unir(lotes.reversed()))
        assertEquals(referencia, unir(listOf(lotes[2], lotes[4], lotes[0], lotes[3], lotes[1])))
        assertEquals(referencia, unir(lotes + lotes.reversed()))
        // De una en una y en otro orden: lo mismo que por lotes.
        assertEquals(referencia, unir(lotes.flatten().shuffled(Random(3)).map { listOf(it) }))
        // Y cada parte es la más reciente de las suyas.
        for ((clave, unida) in referencia) {
            val todas = lotes.flatten().filter { it.clave == clave }
            assertEquals(todas.maxOf { it.actualizadoEn }, unida.actualizadoEn)
            assertEquals(todas.maxOf { it.entero("ajustes_en")!! }, unida.entero("ajustes_en"))
        }
    }

    /**
     * Caso del arreglo de la versión 10: Ana pone «Viajes» a mano en su móvil; el de Luis, antes de sincronizar, relee
     * ese movimiento del banco con un dato nuevo (y su recálculo le pone la categoría automática). Al juntarse, los dos
     * se quedan con lo del banco de Luis y con «Viajes».
     */
    @Test
    fun laCategoriaPuestaAManoNoSePierdeAunqueElOtroLeaElBancoDespues() {
        val inicial = movimientoInventado(t = 100, origen = "a", descripcion = "COMPRA", categoria = "otros_gastos", origenCategoria = "auto")
        val deAna = inicial.aMano("viajes", en = 200, origen = "a")
        val leido = inicial.leidoDelBanco(t = 300, origen = "b", descripcion = "COMPRA CORREGIDA")
        // El recálculo automático del móvil de Luis cambia la categoría sin sello.
        val deLuis = leido.copy(datos = JsonObject(leido.datos + ("category" to JsonPrimitive("compras"))))
        for ((local, recibido) in listOf(deAna to deLuis, deLuis to deAna)) {
            val unida = Union.unir(local, recibido)
            assertEquals("COMPRA CORREGIDA", unida.texto("description"))
            assertEquals(300L, unida.actualizadoEn)
            assertEquals("viajes", unida.texto("category"))
            assertEquals("manual", unida.texto("category_source"))
            assertEquals(200L, unida.entero("categoria_en"))
        }
        // Lo puesto a mano gana aunque sea más viejo que todo lo del otro móvil, y la fila viaja por ello.
        assertEquals(listOf(deAna), Union.paraEnviar(sequenceOf(deAna), MarcaDeAgua(mapOf("a" to 150L, "b" to 999L)), idOtro = "b"))
    }

    @Test
    fun quitarLoPuestoAManoTambienViajaYGanaAlManualAnterior() {
        val inicial = movimientoInventado(t = 100, origen = "a", descripcion = "COMPRA", categoria = null, origenCategoria = null)
        val manual = inicial.aMano("viajes", en = 200, origen = "a")
        val quitado = manual.aMano(null, en = 250, origen = "b", origenCategoria = null)
        // Después, el recálculo del móvil de Luis pone la automática sin tocar el sello.
        val recalculado = quitado.copy(
            actualizadoEn = 260, origen = "b",
            datos = JsonObject(quitado.datos + mapOf("category" to JsonPrimitive("compras"), "category_source" to JsonPrimitive("auto"))),
        )
        for ((local, recibido) in listOf(manual to recalculado, recalculado to manual)) {
            val unida = Union.unir(local, recibido)
            assertEquals("compras", unida.texto("category"))
            assertEquals(250L, unida.entero("categoria_en"))
        }
    }

    @Test
    fun laUnionDeMovimientosEsConmutativaAsociativaEIdempotente() {
        val aleatorio = Random(17)
        val origenes = listOf("a", "b", "c")
        fun lote() = List(40) {
            val en = aleatorio.nextLong(4)
            movimientoInventado(
                t = aleatorio.nextLong(5),
                origen = origenes[aleatorio.nextInt(3)],
                descripcion = listOf("", "COMPRA", "COMPRA CORREGIDA")[aleatorio.nextInt(3)],
                categoria = listOf(null, "viajes", "compras")[aleatorio.nextInt(3)],
                origenCategoria = listOf(null, "auto", "manual")[aleatorio.nextInt(3)],
                categoriaEn = en,
                categoriaOrigen = if (en == 0L) "" else origenes[aleatorio.nextInt(3)],
                clave = "[\"cta\",\"m-" + aleatorio.nextInt(6) + "\"]",
            )
        }
        val lotes = List(5) { lote() }
        fun unir(orden: List<List<Registro>>): Map<String, Registro> {
            val estado = mutableMapOf<String, Registro>()
            for (l in orden) Union.aplicar(l) { _, c -> estado[c] }.forEach { estado[it.clave] = it }
            return estado
        }
        val referencia = unir(lotes)
        assertEquals(referencia, unir(lotes.reversed()))
        assertEquals(referencia, unir(lotes + lotes.reversed()))
        assertEquals(referencia, unir(lotes.flatten().shuffled(Random(5)).map { listOf(it) }))
        for ((clave, unida) in referencia) {
            val todas = lotes.flatten().filter { it.clave == clave }
            assertEquals(todas.maxOf { it.entero("categoria_en")!! }, unida.entero("categoria_en"))
        }
    }
}

/** Una fila inventada de `movements`: lo que viene del banco y la categoría, con su sello aparte. */
fun movimientoInventado(
    t: Long,
    origen: String,
    descripcion: String,
    categoria: String?,
    origenCategoria: String?,
    categoriaEn: Long = 0,
    categoriaOrigen: String = "",
    clave: String = "[\"cta-inventada\",\"er:1\"]",
) = Registro(
    "movements", clave, t, origen, false,
    buildJsonObject {
        put("date", "2026-10-01")
        put("amount_cents", -1234)
        put("description", descripcion)
        put("category", categoria)
        put("category_source", origenCategoria)
        put("pair_id", null as String?)
        put("categoria_en", categoriaEn)
        put("categoria_origen", categoriaOrigen)
    },
)

/** La misma fila con la categoría puesta (o quitada) a mano en [origen] a la hora [en], sin tocar lo del banco. */
fun Registro.aMano(categoria: String?, en: Long, origen: String, origenCategoria: String? = "manual") = copy(
    datos = JsonObject(
        datos + mapOf(
            "category" to JsonPrimitive(categoria),
            "category_source" to JsonPrimitive(origenCategoria),
            "pair_id" to JsonPrimitive(null as String?),
            "categoria_en" to JsonPrimitive(en),
            "categoria_origen" to JsonPrimitive(origen),
        ),
    ),
)

/** Como la lectura del banco en la app: texto y hora nuevos; la categoría y su sello, como estaban. */
fun Registro.leidoDelBanco(t: Long, origen: String, descripcion: String) = copy(
    actualizadoEn = t,
    origen = origen,
    datos = JsonObject(datos + ("description" to JsonPrimitive(descripcion))),
)

/** Una fila inventada de `accounts`: lo que viene del banco (saldo, última lectura) y lo que elige la persona. */
fun cuentaInventada(
    t: Long,
    origen: String,
    saldo: Long,
    alias: String? = null,
    titular: String = "conjunta",
    ajustesEn: Long = 0,
    ajustesOrigen: String = "",
    borrado: Boolean = false,
    clave: String = "cta-inventada",
) = Registro(
    "accounts", clave, t, origen, borrado,
    buildJsonObject {
        put("bank", "Banco Inventado")
        put("balance_cents", saldo)
        put("last_sync", t)
        put("alias", alias)
        put("owner", titular)
        put("ajustes_en", ajustesEn)
        put("ajustes_origen", ajustesOrigen)
    },
)

/** La misma fila con el alias y el titular cambiados en el móvil [origen] a la hora [en], sin tocar lo del banco. */
fun Registro.conAjustes(alias: String?, titular: String, en: Long, origen: String) = copy(
    datos = JsonObject(
        datos + mapOf(
            "alias" to JsonPrimitive(alias),
            "owner" to JsonPrimitive(titular),
            "ajustes_en" to JsonPrimitive(en),
            "ajustes_origen" to JsonPrimitive(origen),
        ),
    ),
)

/** Como la lectura del banco en la app: saldo y hora nuevos, y el alias, el titular y su sello tal como estaban. */
fun Registro.leidaDelBanco(t: Long, origen: String, saldo: Long) = copy(
    actualizadoEn = t,
    origen = origen,
    datos = JsonObject(datos + mapOf("balance_cents" to JsonPrimitive(saldo), "last_sync" to JsonPrimitive(t))),
)

fun Registro.texto(campo: String): String? = (datos[campo] as? JsonPrimitive)?.takeIf { it.isString }?.content

fun Registro.entero(campo: String): Long? = (datos[campo] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()
