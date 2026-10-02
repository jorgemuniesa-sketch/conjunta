package es.carteraconjunta.app.sincronizacion

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.sincronizacion.Bajada
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.ErrorBuzon
import es.carteraconjunta.core.sincronizacion.Rol
import es.carteraconjunta.core.sincronizacion.TransporteBuzon
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/** El servicio del buzón, en memoria: dos huecos por buzón y un token por buzón, como el de verdad. */
class ServicioDePrueba : TransporteBuzon {
    private class Bloque(val sobre: ByteArray, val etag: String)

    private val tokens = mutableMapOf<String, String>()
    private val huecos = mutableMapOf<Pair<String, String>, Bloque>()
    private var serie = 0
    var subidas = 0

    /** Si no es null, el servicio falla así en cada petición. */
    var fallo: Exception? = null

    val buzones: Int get() = tokens.size

    /** Todo lo que el servicio tiene guardado, para comprobar que nada se lee sin la clave. */
    fun guardado(): List<ByteArray> = huecos.values.map { it.sobre }

    override fun bajar(idBuzon: String, token: String, hueco: String, etag: String?): Bajada {
        fallo?.let { throw it }
        val esperado = tokens[idBuzon] ?: return Bajada.Vacio
        if (esperado != token) throw ErrorBuzon.NoAutorizado()
        val bloque = huecos[idBuzon to hueco] ?: return Bajada.Vacio
        return if (bloque.etag == etag) Bajada.SinCambios else Bajada.Nuevo(bloque.sobre.copyOf(), bloque.etag)
    }

    override fun subir(idBuzon: String, token: String, hueco: String, sobre: ByteArray): String {
        fallo?.let { throw it }
        val esperado = tokens.getOrPut(idBuzon) { token }
        if (esperado != token) throw ErrorBuzon.NoAutorizado()
        subidas++
        serie++
        huecos[idBuzon to hueco] = Bloque(sobre.copyOf(), "e$serie")
        return "e$serie"
    }
}

/**
 * Dos móviles enteros (Room y secretos en memoria) que se ponen al día por el buzón sin coincidir nunca: cada pasada
 * es de un solo móvil. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BuzonMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 3 + 1).toByte() }))

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun pasaA() = a.sincronizador.porBuzon(servicio)!!

    private fun pasaB() = b.sincronizador.porBuzon(servicio)!!

    /** Pasadas alternas hasta que ninguno de los dos tiene nada nuevo que bajar ni que subir. */
    private fun hastaQuedarQuietos(maximo: Int = 6) {
        repeat(maximo) {
            val ra = pasaA()
            val rb = pasaB()
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Tras $maximo rondas los móviles siguen subiendo o bajando bloques")
    }

    private fun mismosDatos() {
        for (tabla in TABLAS_SINCRONIZADAS) assertEquals(tabla, a.volcar(tabla), b.volcar(tabla))
    }

    @Test
    fun todasLasTablasLleganPorElBuzonYLuegoSoloLoQueCambia() {
        TABLAS_SINCRONIZADAS.forEachIndexed { i, tabla ->
            a.insertar(tabla, filaInventada(a, tabla, i + 1, 5_000L + i, a.id))
            b.insertar(tabla, filaInventada(b, tabla, i + 101, 6_000L + i, b.id, conNulos = true))
        }
        for (n in 1..300) b.insertar("movements", filaInventada(b, "movements", 1000 + n, 7_000L + n, b.id))

        hastaQuedarQuietos()
        mismosDatos()
        assertEquals(302, a.volcar("movements").size)

        // Una hora después B pone una categoría a mano: llega a A cuando A vuelve a pasar por el buzón.
        val hora = 3_600_000L
        val cambiado = filaInventada(b, "movements", 1007, hora, b.id) + mapOf("category" to "Restaurantes", "category_source" to "manual")
        b.insertar("movements", cambiado)
        assertTrue(pasaB().subido)
        assertEquals(1, pasaA().cambiados)
        hastaQuedarQuietos()
        mismosDatos()
        assertEquals("Restaurantes", a.volcar("movements").first { it["id"] == cambiado["id"] }["category"])

        // Y otro cambio un rato después: ya solo viaja lo reciente (el solape), no todo otra vez.
        val otro = filaInventada(b, "movements", 1008, hora + 60_000, b.id) + mapOf("category" to "Ocio", "category_source" to "manual")
        b.insertar("movements", otro)
        val subida = pasaB()
        assertTrue(subida.subido)
        assertTrue("Solo viaja lo reciente, no todo: ${subida.enviados}", subida.enviados <= 2)
        assertEquals(1, pasaA().cambiados)
        hastaQuedarQuietos()
        mismosDatos()
        assertEquals("Ocio", a.volcar("movements").first { it["id"] == otro["id"] }["category"])
    }

    @Test
    fun cambiosCruzadosYBorradosAcabanIgualEnLosDos() {
        a.insertar("category_rules", filaInventada(a, "category_rules", 1, 10_000, a.id))
        b.insertar("category_rules", filaInventada(b, "category_rules", 1, 11_000, b.id, borrado = true))
        a.insertar("funds", filaInventada(a, "funds", 2, 12_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 2, 11_500, b.id))
        hastaQuedarQuietos()
        mismosDatos()
        assertEquals(1L, a.volcar("category_rules").single()[COL_BORRADO])
        assertEquals(a.id, b.volcar("funds").single()[COL_ORIGEN])
    }

    @Test
    fun lasClavesYLasSesionesNoPasanPorElBuzon() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        a.secretos.guardar(mapOf("eb.p1.app_id" to "app-inventada", "eb.p1.pkcs8" to "clave-inventada"))
        a.secretos.guardar("sesion.ibercaja", "sesion-inventada")
        hastaQuedarQuietos()

        mismosDatos()
        assertEquals(1, b.volcar("plans").size)
        assertNull(b.secretos.leer("eb.p1.pkcs8"))
        assertNull(b.secretos.leer("sesion.ibercaja"))
        assertEquals("clave-inventada", a.secretos.leer("eb.p1.pkcs8"))
    }

    @Test
    fun elServicioSoloGuardaBloquesQueNoSePuedenLeer() {
        a.insertar("movements", filaInventada(a, "movements", 1, 5_000, a.id) + mapOf("description" to "CONCEPTO INVENTADO QUE NO DEBE VERSE"))
        pasaA()
        assertEquals(1, servicio.buzones)
        val guardado = servicio.guardado().single()
        assertFalse(String(guardado, Charsets.ISO_8859_1).contains("CONCEPTO INVENTADO"))
        assertFalse(String(guardado, Charsets.ISO_8859_1).contains("movements"))
        // Y B, con la clave, sí lo lee.
        pasaB()
        assertEquals("CONCEPTO INVENTADO QUE NO DEBE VERSE", b.volcar("movements").single()["description"])
    }

    @Test
    fun soloQuedaComoSincronizacionCuandoLlegaAlgoDelOtro() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))

        // A sube, pero no recibe nada: el buzón está al día y no cuenta como sincronización con el otro móvil.
        pasaA()
        assertNull(a.sincronizador.ultima.value)
        assertEquals(EstadoPasadaBuzon(false, a.reloj, null), a.sincronizador.buzon.value)

        // B recibe el bloque de A: eso sí es una sincronización, por el buzón.
        val r = pasaB()
        val ultima = b.sincronizador.ultima.value!!
        assertTrue(ultima.ok)
        assertEquals(Via.BUZON, ultima.via)
        assertEquals(r.recibidos, ultima.recibidos)
    }

    @Test
    fun cadaPasadaConBloqueNuevoQuedaRegistradaSinContenido() {
        val anotadas = mutableListOf<String?>()
        val conRegistro = Sincronizador(b.datos, b.emparejados, { b.id }, { 1L }, registrar = { anotadas += it.note })
        a.insertar("movements", filaInventada(a, "movements", 1, 5_000, a.id) + mapOf("description" to "CONCEPTO INVENTADO"))
        pasaA()
        conRegistro.porBuzon(servicio)
        val nota = anotadas.single()!!
        assertTrue(nota.startsWith("buzon: "))
        assertFalse(nota.contains("CONCEPTO"))
    }

    @Test
    fun sinConexionNoSeAnotaYElRestoDeFallosSi() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        pasaA()

        servicio.fallo = ErrorBuzon.Red("UnknownHostException")
        try {
            pasaB()
            fail("Tenía que fallar")
        } catch (e: ErrorBuzon.Red) {
            // Esperado.
        }
        assertEquals("Red", b.sincronizador.buzon.value.fallo)
        assertFalse(b.sincronizador.buzon.value.enCurso)
        assertNull(b.sincronizador.ultima.value)

        servicio.fallo = ErrorBuzon.NoAutorizado()
        try {
            pasaB()
            fail("Tenía que fallar")
        } catch (e: ErrorBuzon.NoAutorizado) {
            // Esperado.
        }
        assertEquals("NoAutorizado", b.sincronizador.buzon.value.fallo)
        assertFalse(b.sincronizador.ultima.value!!.ok)
        assertEquals(Via.BUZON, b.sincronizador.ultima.value!!.via)

        // Cuando el servicio vuelve, la pasada siguiente recupera todo y limpia el fallo.
        servicio.fallo = null
        assertEquals(1, pasaB().cambiados)
        assertNull(b.sincronizador.buzon.value.fallo)
        assertTrue(b.sincronizador.ultima.value!!.ok)
        mismosDatos()
    }

    @Test
    fun unMovilSinEmparejarNoTocaElBuzon() {
        val suelto = Movil("movil-c")
        try {
            suelto.insertar("people", filaInventada(suelto, "people", 1, 99_000, suelto.id))
            assertNull(suelto.sincronizador.porBuzon(servicio))
            assertEquals(0, servicio.subidas)
        } finally {
            suelto.cerrar()
        }
    }

    @Test
    fun elBuzonYLaSincronizacionDirectaSePuedenMezclar() {
        a.insertar("plans", filaInventada(a, "plans", 1, 5_000, a.id))
        b.insertar("funds", filaInventada(b, "funds", 2, 6_000, b.id))
        hastaQuedarQuietos()

        // Estando juntos sincronizan directamente algo nuevo; después el buzón no tiene nada que cambiar.
        a.insertar("plans", filaInventada(a, "plans", 3, 7_000, a.id))
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { a.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
            { b.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
        )
        ra.getOrThrow()
        rb.getOrThrow()
        mismosDatos()

        assertEquals(0, pasaA().cambiados)
        assertEquals(0, pasaB().cambiados)
        hastaQuedarQuietos()
        mismosDatos()
    }

    @Test
    fun sinDireccionDelServicioLaAppNoUsaElBuzon() {
        val app = ApplicationProvider.getApplicationContext<AppConjunta>()
        val sinBuzon = BuzonApp(app, null)
        assertFalse(sinBuzon.configurado)
        assertNull(sinBuzon.pasada())
        assertTrue(BuzonApp(app, servicio).configurado)
    }
}
