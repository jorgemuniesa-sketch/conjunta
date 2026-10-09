package es.carteraconjunta.core.sincronizacion

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom

/** El servicio del buzón, en memoria: dos huecos por buzón y un token por buzón, como el de verdad. */
class BuzonEnMemoria : TransporteBuzon {
    class Bloque(val sobre: ByteArray, val etag: String)

    val tokens = mutableMapOf<String, String>()
    val huecos = mutableMapOf<Pair<String, String>, Bloque>()
    var subidas = 0
    var bajadas = 0
    private var serie = 0

    override fun bajar(idBuzon: String, token: String, hueco: String, etag: String?): Bajada {
        val esperado = tokens[idBuzon] ?: return Bajada.Vacio
        if (esperado != token) throw ErrorBuzon.NoAutorizado()
        val bloque = huecos[idBuzon to hueco] ?: return Bajada.Vacio
        if (bloque.etag == etag) return Bajada.SinCambios
        bajadas++
        return Bajada.Nuevo(bloque.sobre.copyOf(), bloque.etag)
    }

    override fun subir(idBuzon: String, token: String, hueco: String, sobre: ByteArray): String {
        val esperado = tokens.getOrPut(idBuzon) { token }
        if (esperado != token) throw ErrorBuzon.NoAutorizado()
        subidas++
        serie++
        huecos[idBuzon to hueco] = Bloque(sobre.copyOf(), "e$serie")
        return "e$serie"
    }

    /** Como si el buzón hubiera caducado o se hubiera borrado. */
    fun vaciar() {
        tokens.clear()
        huecos.clear()
    }
}

class EstadoEnMemoria : AlmacenEstadoBuzon {
    var guardado: EstadoBuzon? = null

    override fun leer(): EstadoBuzon? = guardado

    override fun guardar(estado: EstadoBuzon) {
        guardado = estado
    }
}

/** Datos inventados: identificadores, claves y registros no son de nadie. */
class BuzonTest {

    private val idA = "movil-a"
    private val idB = "movil-b"
    private val clave = ClaveEmparejamiento.de(ByteArray(32) { (it * 7).toByte() })
    private val otraClave = ClaveEmparejamiento.de(ByteArray(32) { (it * 11 + 3).toByte() })
    private val a = DatosEnMemoria()
    private val b = DatosEnMemoria()
    private val servicio = BuzonEnMemoria()
    private val estadoA = EstadoEnMemoria()
    private val estadoB = EstadoEnMemoria()
    // Sin solape, para poder contar justo lo que viaja; el solape tiene su propia prueba.
    private val buzonA = Buzon(a, idA, servicio, estadoA, solapeMs = 0)
    private val buzonB = Buzon(b, idB, servicio, estadoB, solapeMs = 0)
    private val clavesA = ClavesBuzon.derivar(clave, idA, idB)
    private val clavesB = ClavesBuzon.derivar(clave, idB, idA)

    private fun r(tabla: String, clave: String, t: Long, origen: String, borrado: Boolean = false, valor: String = "") =
        Registro(tabla, clave, t, origen, borrado, buildJsonObject { put("valor", valor) })

    private fun pasaA() = buzonA.pasada(idB, clave)

    private fun pasaB() = buzonB.pasada(idA, clave)

    /** Pasadas alternas hasta que ninguno de los dos tiene nada nuevo que bajar ni que subir. */
    private fun hastaQuedarQuietos(maximo: Int = 6) {
        repeat(maximo) {
            val ra = pasaA()
            val rb = pasaB()
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Tras $maximo rondas los móviles siguen subiendo o bajando bloques")
    }

    private inline fun <reified E : Throwable> fallaCon(bloque: () -> Unit): E {
        try {
            bloque()
        } catch (e: Throwable) {
            assertTrue("Se esperaba ${E::class.simpleName} y llegó ${e::class.simpleName}", e is E)
            return e as E
        }
        fail("No lanzó ${E::class.simpleName}")
        throw AssertionError()
    }

    // ---- Claves ----

    @Test
    fun losDosMovilesLleganAlMismoBuzonYCadaUnoTieneSuHueco() {
        assertEquals(clavesA.idBuzon, clavesB.idBuzon)
        assertEquals(clavesA.token, clavesB.token)
        assertEquals("a", clavesA.huecoPropio)
        assertEquals("b", clavesA.huecoOtro)
        assertEquals(clavesA.huecoPropio, clavesB.huecoOtro)
        assertEquals(clavesA.huecoOtro, clavesB.huecoPropio)
        // 32 bytes en Base64 para URL sin relleno: lo que acepta el servicio.
        val forma = Regex("[A-Za-z0-9_-]{43}")
        assertTrue(forma.matches(clavesA.idBuzon))
        assertTrue(forma.matches(clavesA.token))
        assertNotEquals(clavesA.idBuzon, clavesA.token)
    }

    @Test
    fun otraClaveUOtroMovilDanOtroBuzon() {
        val conOtraClave = ClavesBuzon.derivar(otraClave, idA, idB)
        assertNotEquals(clavesA.idBuzon, conOtraClave.idBuzon)
        assertNotEquals(clavesA.token, conOtraClave.token)
        val conOtroMovil = ClavesBuzon.derivar(clave, idA, "movil-c")
        assertNotEquals(clavesA.idBuzon, conOtroMovil.idBuzon)
        assertNotEquals(clavesA.token, conOtroMovil.token)
    }

    @Test
    fun lasClavesNoSalenEnElTextoNiValenIdentificadoresRaros() {
        assertEquals("ClavesBuzon(ocultas)", clavesA.toString())
        fallaCon<IllegalArgumentException> { ClavesBuzon.derivar(clave, idA, idA) }
        fallaCon<IllegalArgumentException> { ClavesBuzon.derivar(clave, idA, "con espacio") }
    }

    // ---- Sobre cifrado ----

    @Test
    fun elOtroMovilAbreElSobreYNadieMas() {
        val contenido = "contenido inventado".toByteArray()
        val sobre = SobreBuzon.cerrar(clavesA, contenido, SecureRandom())
        assertEquals(contenido.size + SobreBuzon.SOBRECARGA, sobre.size)
        assertTrue(contenido.contentEquals(SobreBuzon.abrir(clavesB, sobre)))

        // Devuelto a quien lo envió: el servicio no puede hacer pasar el bloque de un móvil por el del otro.
        fallaCon<ErrorSincronizacion.MensajeManipulado> { SobreBuzon.abrir(clavesA, sobre) }
        // Con otra clave de emparejamiento, aunque los móviles se llamen igual.
        fallaCon<ErrorSincronizacion.MensajeManipulado> { SobreBuzon.abrir(ClavesBuzon.derivar(otraClave, idB, idA), sobre) }
        // Con un solo bit cambiado, en el nonce, en el contenido o en la etiqueta.
        for (posicion in listOf(1, 13, sobre.size - 1)) {
            val alterado = sobre.copyOf().also { it[posicion] = (it[posicion].toInt() xor 1).toByte() }
            fallaCon<ErrorSincronizacion.MensajeManipulado> { SobreBuzon.abrir(clavesB, alterado) }
        }
        fallaCon<ErrorSincronizacion.MensajeManipulado> { SobreBuzon.abrir(clavesB, sobre.copyOf(SobreBuzon.SOBRECARGA - 1)) }
    }

    @Test
    fun dosSobresDelMismoContenidoSonDistintos() {
        val contenido = ByteArray(64)
        val uno = SobreBuzon.cerrar(clavesA, contenido, SecureRandom())
        val otro = SobreBuzon.cerrar(clavesA, contenido, SecureRandom())
        assertFalse(uno.contentEquals(otro))
    }

    @Test
    fun unSobreDeOtraVersionPideActualizar() {
        val sobre = SobreBuzon.cerrar(clavesA, ByteArray(8), SecureRandom())
        sobre[0] = (VERSION_BUZON + 1).toByte()
        val e = fallaCon<ErrorSincronizacion.VersionDistinta> { SobreBuzon.abrir(clavesB, sobre) }
        assertEquals(VERSION_BUZON, e.local)
        assertEquals(VERSION_BUZON + 1, e.remota)
    }

    @Test
    fun laCompresionVuelveAlOriginalYNoPasaDelMaximo() {
        val datos = ByteArray(200_000) { (it % 7).toByte() }
        val comprimido = Compresion.comprimir(datos)
        assertTrue(comprimido.size < datos.size / 10)
        assertTrue(datos.contentEquals(Compresion.descomprimir(comprimido, datos.size)))
        fallaCon<ErrorSincronizacion.MensajeDemasiadoGrande> { Compresion.descomprimir(comprimido, datos.size - 1) }
        fallaCon<ErrorSincronizacion.ProtocoloInvalido> { Compresion.descomprimir(ByteArray(40) { 9 }, 1000) }
    }

    // ---- Pasadas ----

    @Test
    fun losCambiosDeLosDosLleganSinCoincidir() {
        a.poner(r("plans", "p1", 100, idA, valor = "50 EUR"), r("accounts", "c1", 100, idA, valor = "alias A"))
        b.poner(r("plans", "p2", 200, idB, valor = "25 EUR"), r("accounts", "c1", 150, idB, valor = "alias B"))

        // A sube cuando B no está; B baja y sube más tarde; A baja cuando vuelve.
        val a1 = pasaA()
        assertFalse(a1.bajado)
        assertTrue(a1.subido)
        assertEquals(2, a1.enviados)
        val b1 = pasaB()
        assertTrue(b1.bajado)
        assertEquals(2, b1.recibidos)
        assertEquals(1, b1.cambiados) // c1 de A pierde ante el de B, más reciente.
        val a2 = pasaA()
        assertEquals(2, a2.cambiados)

        assertEquals(a.registros, b.registros)
        assertEquals(3, a.registros.size)
        assertEquals(idB, a.leer("accounts", "c1")!!.origen)
    }

    @Test
    fun cuandoNoHayNadaNuevoNoSeBajaNiSeSube() {
        a.poner(r("plans", "p1", 100, idA), r("plans", "p2", 101, idA))
        b.poner(r("plans", "p3", 102, idB))
        hastaQuedarQuietos()
        assertEquals(a.registros, b.registros)

        val subidas = servicio.subidas
        val bajadas = servicio.bajadas
        val antes = a.registros.toMap()
        val quieto = ResultadoBuzon(idB, bajado = false, recibidos = 0, cambiados = 0, subido = false, enviados = 0, otroEnElBuzon = true, alOtroLeFaltan = 0)
        repeat(3) {
            assertEquals(quieto, pasaA())
            assertEquals(quieto.copy(idOtro = idA), pasaB())
        }
        assertEquals(subidas, servicio.subidas)
        assertEquals(bajadas, servicio.bajadas)
        assertEquals(antes, a.registros)
    }

    @Test
    fun elResultadoDiceSiElOtroPasaPorElBuzonYCuantoLeFalta() {
        a.poner(r("plans", "p1", 100, idA), r("plans", "p2", 101, idA))

        // B aún no ha pasado: no está en el buzón y le falta todo lo de A.
        val primera = pasaA()
        assertFalse(primera.otroEnElBuzon)
        assertEquals(2, primera.alOtroLeFaltan)

        // B lo baja y deja su bloque; A lo ve en su siguiente pasada: ya no le falta nada.
        val deB = pasaB()
        assertTrue(deB.otroEnElBuzon)
        assertEquals(0, deB.alOtroLeFaltan)
        val segunda = pasaA()
        assertTrue(segunda.otroEnElBuzon)
        assertEquals(0, segunda.alOtroLeFaltan)

        // Un cambio nuevo en A le falta a B hasta que B vuelve a pasar.
        a.poner(r("plans", "p3", 200, idA))
        assertEquals(1, pasaA().alOtroLeFaltan)
        pasaB()
        assertEquals(0, pasaA().alOtroLeFaltan)
        // Lo que hizo B no cuenta como algo que le falte a B.
        b.poner(r("plans", "p4", 300, idB))
        pasaB()
        assertEquals(0, pasaA().alOtroLeFaltan)
    }

    @Test
    fun conOtroServicioLaPrimeraPasadaSubeElBloqueYNadaSePierdeNiSeDuplica() {
        a.poner(r("plans", "p1", 100, idA), r("movements", "m1", 110, idA))
        b.poner(r("plans", "p2", 200, idB))
        hastaQuedarQuietos()
        val antes = a.registros.toMap()

        // Los dos cambian a un servicio nuevo, vacío. Lo que recuerdan del buzón (marcas, etiquetas) sigue siendo suyo.
        val nuevo = BuzonEnMemoria()
        val enNuevoA = Buzon(a, idA, nuevo, estadoA, solapeMs = 0)
        val enNuevoB = Buzon(b, idB, nuevo, estadoB, solapeMs = 0)
        val subidasViejo = servicio.subidas

        // La primera pasada de cada uno sube su bloque aunque no haya cambiado nada desde la última vez.
        val ra = enNuevoA.pasada(idB, clave)
        assertTrue(ra.subido)
        assertFalse(ra.otroEnElBuzon)
        val rb = enNuevoB.pasada(idA, clave)
        assertTrue(rb.subido)
        assertTrue(rb.otroEnElBuzon)
        assertEquals(0, rb.cambiados)
        assertEquals(2, nuevo.huecos.size)

        // Nada cambia ni se duplica, y lo nuevo llega por el servicio nuevo, no por el viejo.
        assertEquals(antes, a.registros)
        assertEquals(a.registros, b.registros)
        b.poner(r("plans", "p3", 300, idB))
        enNuevoB.pasada(idA, clave)
        assertEquals(1, enNuevoA.pasada(idB, clave).cambiados)
        assertEquals(a.registros, b.registros)
        assertEquals(4, a.registros.size)
        assertEquals(subidasViejo, servicio.subidas)
    }

    @Test
    fun trasLaPrimeraVezSoloViajaLoNuevo() {
        (1..50).forEach { a.poner(r("movements", "m$it", 100L + it, idA)) }
        hastaQuedarQuietos()

        a.poner(r("movements", "nuevo", 500, idA, valor = "café"))
        val subida = pasaA()
        assertTrue(subida.subido)
        // El nuevo y, como mucho, el que cae justo en la marca.
        assertTrue(subida.enviados in 1..2)
        val bajada = pasaB()
        assertEquals(1, bajada.cambiados)
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun losBorradosViajanComoMarcasYEnEmpateGanaElMismoEnLosDos() {
        val plan = r("plans", "p1", 100, idA, valor = "50 EUR")
        a.poner(plan, r("rules", "r1", 500, idA, valor = "de A"))
        b.poner(plan, r("rules", "r1", 500, idB, valor = "de B"))
        a.poner(r("plans", "p1", 300, idA, borrado = true))
        b.poner(r("plans", "p1", 200, idB, valor = "editado antes del borrado"))
        hastaQuedarQuietos()
        assertEquals(a.registros, b.registros)
        assertTrue(b.leer("plans", "p1")!!.borrado)
        assertEquals(idA, b.leer("rules", "r1")!!.origen)
    }

    @Test
    fun losSecretosNoPasanPorElBuzon() {
        a.poner(r("plans", "p1", 100, idA))
        a.secretos["eodhd.token"] = Secreto("token-inventado-que-no-debe-salir", 10, idA)
        a.secretos["sesion.cuenta"] = Secreto("sesion-inventada-que-no-debe-salir", 11, idA)
        hastaQuedarQuietos()

        assertEquals(a.registros, b.registros)
        assertTrue(b.secretos.isEmpty())
        // Tampoco van dentro del bloque cifrado.
        val bloque = servicio.huecos.getValue(clavesA.idBuzon to clavesA.huecoPropio)
        val contenido = Compresion.descomprimir(SobreBuzon.abrir(clavesB, bloque.sobre), 1_000_000).toString(Charsets.UTF_8)
        assertTrue(contenido.contains("p1"))
        assertFalse(contenido.contains("que-no-debe-salir"))
        assertFalse(contenido.contains("eodhd"))
    }

    @Test
    fun unBloqueAlteradoEnElServicioNoSeAplicaNiMueveLaMarca() {
        a.poner(r("plans", "p1", 100, idA))
        pasaA()
        val hueco = clavesA.idBuzon to clavesA.huecoPropio
        val bueno = servicio.huecos.getValue(hueco)
        val alterado = bueno.sobre.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 4).toByte() }
        servicio.huecos[hueco] = BuzonEnMemoria.Bloque(alterado, bueno.etag)

        fallaCon<ErrorSincronizacion.MensajeManipulado> { pasaB() }
        assertTrue(b.registros.isEmpty())
        assertEquals(MarcaDeAgua(), b.marcaDeAgua(idA))
        assertNull(estadoB.guardado?.etagOtro)

        // Con el bloque bueno de vuelta, la siguiente pasada lo aplica.
        servicio.huecos[hueco] = bueno
        assertEquals(1, pasaB().cambiados)
    }

    @Test
    fun unBloqueDeOtraParejaEnElMismoHuecoSeRechaza() {
        a.poner(r("plans", "p1", 100, idA))
        pasaA()
        // Mismo buzón y mismo hueco, pero cifrado con otra clave de emparejamiento.
        val ajeno = SobreBuzon.cerrar(ClavesBuzon.derivar(otraClave, idA, idB), Compresion.comprimir(ByteArray(10)), SecureRandom())
        servicio.huecos[clavesA.idBuzon to clavesA.huecoPropio] = BuzonEnMemoria.Bloque(ajeno, "ajeno")
        fallaCon<ErrorSincronizacion.MensajeManipulado> { pasaB() }
        assertTrue(b.registros.isEmpty())
    }

    @Test
    fun siLaMarcaDeUnMovilSePierdeNoSeDaPorRecibidoLoQueFalta() {
        a.poner(r("plans", "viejo", 50, idA), r("plans", "p1", 100, idA))
        hastaQuedarQuietos()
        a.poner(r("plans", "p2", 150, idA))
        pasaA() // El bloque de A ya solo lleva lo posterior a la marca que conocía de B.

        // B pierde lo que tenía de A y su marca (por ejemplo, restaura una copia antigua), sin que A lo sepa.
        b.registros.clear()
        b.marcas.clear()
        estadoB.guardado = null

        pasaB()
        // Ha unido lo que traía el bloque, pero no lo da todo por recibido: le sigue faltando «viejo».
        assertNull(b.leer("plans", "viejo"))
        assertEquals(MarcaDeAgua(), b.marcaDeAgua(idA))

        // A ve la marca nueva de B y le prepara un bloque con todo; B ya puede avanzar su marca.
        hastaQuedarQuietos()
        assertEquals(a.registros, b.registros)
        assertEquals(150L, b.marcaDeAgua(idA).porOrigen[idA])
    }

    @Test
    fun unMovilQueRestauraUnaCopiaRecuperaTambienLoQueHizoEl() {
        a.poner(r("plans", "p1", 100, idA))
        b.poner(r("plans", "p2", 200, idB), r("rules", "r1", 210, idB, valor = "de B"))
        hastaQuedarQuietos()

        // B restaura una copia de antes de crear sus filas: las pierde y su marca vuelve a cero. Lo que recuerda del
        // buzón no se toca, como en la app.
        b.registros.clear()
        b.marcas.clear()
        hastaQuedarQuietos()

        assertEquals(a.registros, b.registros)
        assertEquals(idB, b.leer("plans", "p2")!!.origen)
        assertEquals("de B", b.leer("rules", "r1")!!.datos["valor"].toString().trim('"'))
    }

    @Test
    fun siElBloqueDelOtroNoSeAplicaElPropioSeSubeIgual() {
        a.poner(r("plans", "p1", 100, idA))
        b.poner(r("plans", "p2", 200, idB))
        pasaA()
        val hueco = clavesA.idBuzon to clavesA.huecoPropio
        val bueno = servicio.huecos.getValue(hueco)
        val alterado = bueno.sobre.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        servicio.huecos[hueco] = BuzonEnMemoria.Bloque(alterado, bueno.etag)

        // B no puede leer el bloque de A, pero deja el suyo: A sigue recibiendo.
        fallaCon<ErrorSincronizacion.MensajeManipulado> { pasaB() }
        assertTrue(servicio.huecos.containsKey(clavesB.idBuzon to clavesB.huecoPropio))
        servicio.huecos[hueco] = bueno
        assertEquals(1, pasaA().cambiados)
        assertEquals("p2", a.leer("plans", "p2")!!.clave)
    }

    @Test
    fun conVersionesDistintasDeLaBaseDeDatosNoSeAplicaNadaHastaActualizar() {
        val viejaA = Buzon(a, idA, servicio, estadoA, solapeMs = 0, esquema = 2)
        val nuevaB = Buzon(b, idB, servicio, estadoB, solapeMs = 0, esquema = 3)
        a.poner(r("purchases", "m1", 100, idA))
        b.poner(r("purchases", "[\"p2\",\"m1\"]", 200, idB))
        viejaA.pasada(idB, clave)

        // B ya actualizó y A no: ninguno aplica lo del otro, pero los dos siguen dejando su bloque.
        val enB = fallaCon<ErrorSincronizacion.VersionDistinta> { nuevaB.pasada(idA, clave) }
        assertEquals(3, enB.local)
        assertEquals(2, enB.remota)
        fallaCon<ErrorSincronizacion.VersionDistinta> { viejaA.pasada(idB, clave) }
        assertEquals(1, a.registros.size)
        assertEquals(1, b.registros.size)
        assertEquals(MarcaDeAgua(), a.marcaDeAgua(idB))
        assertEquals(MarcaDeAgua(), b.marcaDeAgua(idA))

        // Cuando A actualiza (y su base de datos migra), todo llega en los dos sentidos.
        val nuevaA = Buzon(a, idA, servicio, estadoA, solapeMs = 0, esquema = 3)
        repeat(3) {
            nuevaA.pasada(idB, clave)
            nuevaB.pasada(idA, clave)
        }
        assertEquals(a.registros, b.registros)
        assertEquals(2, a.registros.size)
    }

    @Test
    fun conSolapeLlegaLoQueSeSelloAntesDeLaMarcaYSeGuardoDespues() {
        val conSolapeA = Buzon(a, idA, servicio, estadoA)
        val conSolapeB = Buzon(b, idB, servicio, estadoB)
        fun ronda() {
            conSolapeA.pasada(idB, clave)
            conSolapeB.pasada(idA, clave)
        }
        val hora = 1_700_000_000_000L
        a.poner(r("movements", "m1", hora, idA))
        repeat(3) { ronda() }
        assertEquals(hora, b.marcaDeAgua(idA).porOrigen[idA])

        // Una fila sellada dos minutos antes que la última que ya viajó, pero guardada después.
        a.poner(r("movements", "tardio", hora - 120_000, idA, valor = "lectura larga"))
        repeat(2) { ronda() }
        assertEquals(a.registros, b.registros)

        // Sin solape esa fila no habría salido nunca: queda por debajo de la marca.
        a.poner(r("movements", "mas-tardio", hora - 180_000, idA))
        repeat(2) { hastaQuedarQuietos() }
        assertNull(b.leer("movements", "mas-tardio"))

        // El solape tiene un tope: lo sellado una hora antes de la marca ya no entra, y el bloque no crece con lo antiguo.
        a.poner(r("movements", "antiguo", hora - 3_600_000, idA))
        repeat(2) { ronda() }
        assertNull(b.leer("movements", "antiguo"))
        assertEquals(a.leer("movements", "mas-tardio"), b.leer("movements", "mas-tardio"))
    }

    @Test
    fun laMarcaRetrasadaNoBajaDeCero() {
        val marca = MarcaDeAgua(mapOf(idA to 1_000L, idB to 50L))
        assertEquals(MarcaDeAgua(mapOf(idA to 900L, idB to 0L)), marca.retrasada(100))
        assertEquals(marca, marca.retrasada(0))
        assertEquals(MarcaDeAgua(), MarcaDeAgua().retrasada(100))
    }

    @Test
    fun siElBuzonCaducaLosDosVuelvenASubirSuBloque() {
        a.poner(r("plans", "p1", 100, idA))
        b.poner(r("plans", "p2", 200, idB))
        hastaQuedarQuietos()

        servicio.vaciar()
        assertTrue(pasaA().subido)
        assertTrue(pasaB().subido)
        assertEquals(2, servicio.huecos.size)

        // Y lo que cambie después sigue llegando.
        b.poner(r("plans", "p3", 300, idB))
        hastaQuedarQuietos()
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun trasVolverAEmparejarSeUsaOtroBuzonDesdeCero() {
        a.poner(r("plans", "p1", 100, idA))
        hastaQuedarQuietos()
        val viejo = estadoA.guardado!!.idBuzon

        val r1 = buzonA.pasada(idB, otraClave)
        assertTrue(r1.subido)
        assertNotEquals(viejo, estadoA.guardado!!.idBuzon)
        assertEquals(2, servicio.tokens.size)
        // B, con la clave nueva, llega al mismo buzón nuevo y sigue al día.
        a.poner(r("plans", "p2", 200, idA))
        buzonA.pasada(idB, otraClave)
        assertEquals(1, buzonB.pasada(idA, otraClave).cambiados)
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun elServicioRechazaAQuienNoTieneElToken() {
        a.poner(r("plans", "p1", 100, idA))
        pasaA()
        servicio.tokens[clavesA.idBuzon] = "otro-token"
        fallaCon<ErrorBuzon.NoAutorizado> { pasaB() }
        assertTrue(b.registros.isEmpty())
    }

    @Test
    fun elEstadoSeGuardaComoTextoYUnoIlegibleSeDescarta() {
        val estado = EstadoBuzon("buzon", "e1", MarcaDeAgua(mapOf(idA to 5L)), "huella", "e2")
        assertEquals(estado, EstadoBuzon.deTexto(estado.aTexto()))
        assertEquals(EstadoBuzon("buzon"), EstadoBuzon.deTexto(EstadoBuzon("buzon").aTexto()))
        assertNull(EstadoBuzon.deTexto("{no es json"))
    }

    @Test
    fun laMarcaCubreSoloSiLlegaEnTodosLosOrigenes() {
        val marca = MarcaDeAgua(mapOf(idA to 100L, idB to 50L))
        assertTrue(marca.cubre(MarcaDeAgua()))
        assertTrue(marca.cubre(MarcaDeAgua(mapOf(idA to 100L))))
        assertTrue(marca.cubre(MarcaDeAgua(mapOf(idA to 90L, idB to 50L))))
        assertFalse(marca.cubre(MarcaDeAgua(mapOf(idA to 101L))))
        assertFalse(marca.cubre(MarcaDeAgua(mapOf("movil-c" to 1L))))
        assertFalse(MarcaDeAgua().cubre(marca))
    }

    // ---- Cuentas: el alias y el titular no vuelven atrás ----

    private val cuenta = cuentaInventada(t = 100, origen = idB, saldo = 1_000)

    private fun cuentaEn(datos: DatosEnMemoria) = datos.leer("accounts", cuenta.clave)

    /**
     * Los dos móviles tienen la misma cuenta. A le cambia el alias y el titular y B, antes de recibirlo, lee el banco:
     * su fila es más reciente y lleva el alias de antes. Devuelve la fila con la que tienen que acabar los dos.
     */
    private fun aliasEnAYLecturaPosteriorEnB(): Registro {
        b.poner(cuenta)
        hastaQuedarQuietos()
        assertEquals(cuenta, cuentaEn(a))
        a.poner(cuenta.conAjustes("Casa", "p1", en = 200, origen = idA))
        val leida = cuenta.leidaDelBanco(t = 300, origen = idB, saldo = 2_000)
        b.poner(leida)
        return leida.conAjustes("Casa", "p1", en = 200, origen = idA)
    }

    @Test
    fun elAliasNoVuelveAtrasSiPasaPrimeroPorElBuzonQuienLoCambio() {
        val esperada = aliasEnAYLecturaPosteriorEnB()
        pasaA()
        assertEquals(1, pasaB().cambiados)
        // B ya tiene el alias nuevo con su saldo; a A le falta el saldo.
        assertEquals(esperada, cuentaEn(b))
        hastaQuedarQuietos()
        assertEquals(esperada, cuentaEn(a))
        assertEquals(esperada, cuentaEn(b))
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun elAliasNoVuelveAtrasSiPasaPrimeroPorElBuzonQuienLeyoElBanco() {
        val esperada = aliasEnAYLecturaPosteriorEnB()
        pasaB()
        assertEquals(1, pasaA().cambiados)
        // A se queda con el saldo de B sin perder su alias. La fila es ahora «de B», pero el alias tiene que volver a B.
        assertEquals(esperada, cuentaEn(a))
        assertEquals(idB, cuentaEn(a)!!.origen)
        assertEquals("Casa", cuentaEn(a)!!.texto("alias"))
        assertEquals(1, pasaB().cambiados)
        assertEquals(esperada, cuentaEn(b))
        hastaQuedarQuietos()
        assertEquals(esperada, cuentaEn(a))
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun lasFilasRepetidasYUnBloqueAntiguoNoDevuelvenElAliasDeAntes() {
        // Con el solape de siempre, cada bloque repite las filas recientes.
        val conSolapeA = Buzon(a, idA, servicio, estadoA)
        val conSolapeB = Buzon(b, idB, servicio, estadoB)
        fun rondas(n: Int) = repeat(n) {
            conSolapeA.pasada(idB, clave)
            conSolapeB.pasada(idA, clave)
        }
        b.poner(cuenta)
        rondas(3)
        a.poner(cuenta.conAjustes("Casa", "p1", en = 200, origen = idA))
        val leida = cuenta.leidaDelBanco(t = 300, origen = idB, saldo = 2_000)
        b.poner(leida)
        conSolapeB.pasada(idA, clave)
        // El bloque de B de ahora mismo: la lectura del banco con el alias de antes.
        val huecoB = clavesB.idBuzon to clavesB.huecoPropio
        val antiguo = servicio.huecos.getValue(huecoB)
        rondas(3)
        val esperada = leida.conAjustes("Casa", "p1", en = 200, origen = idA)
        assertEquals(esperada, cuentaEn(a))
        assertEquals(esperada, cuentaEn(b))

        // B vuelve a leer el banco: la lectura conserva el alias y su sello, y el saldo nuevo llega a A.
        val otraLectura = cuentaEn(b)!!.leidaDelBanco(t = 500, origen = idB, saldo = 3_000)
        b.poner(otraLectura)
        rondas(3)
        assertEquals(otraLectura, cuentaEn(a))
        assertEquals("Casa", cuentaEn(a)!!.texto("alias"))

        // El servicio devuelve a A aquel bloque antiguo de B: no cambia nada, ni el alias ni el saldo.
        servicio.huecos[huecoB] = BuzonEnMemoria.Bloque(antiguo.sobre, "antiguo-otra-vez")
        val r = conSolapeA.pasada(idB, clave)
        assertTrue(r.bajado)
        assertEquals(0, r.cambiados)
        assertEquals(otraLectura, cuentaEn(a))
        rondas(4)
        assertEquals(otraLectura, cuentaEn(a))
        assertEquals(a.registros, b.registros)
    }

    @Test
    fun dosCambiosDeAliasCruzadosAcabanIgualEnLosDos() {
        b.poner(cuenta)
        hastaQuedarQuietos()
        a.poner(cuenta.conAjustes("Casa", "p1", en = 200, origen = idA))
        b.poner(cuenta.leidaDelBanco(t = 300, origen = idB, saldo = 2_000).conAjustes("Nómina", "p2", en = 250, origen = idB))
        hastaQuedarQuietos()
        assertEquals(a.registros, b.registros)
        // Gana el cambio más reciente (el de B), con el saldo más reciente.
        assertEquals("Nómina", cuentaEn(a)!!.texto("alias"))
        assertEquals("p2", cuentaEn(a)!!.texto("owner"))
        assertEquals(2_000L, cuentaEn(a)!!.entero("balance_cents"))
    }
}
