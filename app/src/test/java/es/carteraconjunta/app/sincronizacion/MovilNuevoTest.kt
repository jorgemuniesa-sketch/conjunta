package es.carteraconjunta.app.sincronizacion

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/** Estrenar móvil: este es el nuevo (la app de verdad) y [otro], el de la pareja, con todo. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MovilNuevoTest {
    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val otro = Movil("movil-de-ana")

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        // En el otro móvil, Ana es la persona 1 y Luis la 2, desde hace mucho.
        otro.insertar("people", mapOf("id" to "p1", "name" to "Ana", "actualizado_en" to 5_000L, "origen" to otro.id, "borrado" to false))
        otro.insertar("people", mapOf("id" to "p2", "name" to "Luis", "actualizado_en" to 5_000L, "origen" to "movil-roto", "borrado" to false))
        otro.insertar("accounts", filaInventada(otro, "accounts", 1, 6_000, otro.id) + mapOf("status" to "activa"))
        otro.secretos.guardar("eb.p2.pkcs8", "clave-buena")
    }

    @After
    fun terminar() {
        otro.cerrar()
        KeystoreDePrueba.quitar()
    }

    private fun empezarAqui(yo: Persona, p1: String, p2: String) {
        app.preferencias.guardarPrimerArranque(yo, p1, p2)
        runBlocking { app.personas.sembrarNombres(mapOf(Persona.P1 to p1, Persona.P2 to p2)) }
    }

    /** Emparejados ya, lo que hace la app a partir de ahí: ceder y pasárselo todo. */
    private fun emparejarYSincronizar() {
        val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 9 }))
        app.sincronizador.emparejados.guardar(Emparejado(otro.id, clave))
        otro.emparejados.guardar(Emparejado(app.preferencias.origen, clave))
        MovilNuevo.ceder(app)
        sincronizar()
    }

    private fun sincronizar() {
        val (ca, cb) = CanalEnCola.par(Int.MAX_VALUE)
        val (ra, rb) = enParalelo(
            { ca.cerrar(); cb.cerrar() },
            { app.sincronizador.sincronizar(ca, Rol.RESPONDEDOR, Via.WIFI) },
            { otro.sincronizador.sincronizar(cb, Rol.INICIADOR, Via.WIFI) },
        )
        ra.getOrThrow()
        rb.getOrThrow()
    }

    private fun nombresDelOtro() = otro.volcar("people").map { it["name"] }

    @Test
    fun conLosNombresEnOtroOrdenElMovilNuevoAcabaSiendoDeQuienDijo() {
        empezarAqui(Persona.P1, "luis ", "Ana")
        app.secretos.guardar("eb.p2.pkcs8", null)
        emparejarYSincronizar()

        assertEquals("Ana", app.preferencias.nombre(Persona.P1))
        assertEquals("Luis", app.preferencias.nombre(Persona.P2))
        assertEquals("Luis es la persona 2, no la 1", Persona.P2, app.preferencias.yo)
        assertFalse(app.preferencias.faltaQuien.value)
        // Ni los nombres ni las claves del otro móvil han cambiado por lo que se escribió o se borró en este.
        assertEquals(listOf("Ana", "Luis"), nombresDelOtro())
        assertEquals("clave-buena", app.secretos.leer("eb.p2.pkcs8"))
        assertEquals("clave-buena", otro.secretos.leer("eb.p2.pkcs8"))
    }

    @Test
    fun sinHaberEscritoNadaLlegaTodoYSePreguntaDeQuienEs() {
        emparejarYSincronizar()
        assertNull(app.preferencias.yo)
        assertTrue(app.preferencias.faltaQuien.value)
        assertEquals("Ana", app.preferencias.nombre(Persona.P1))

        app.preferencias.elegirQuien(Persona.P2)
        assertEquals(Persona.P2, app.preferencias.yo)
        assertFalse(app.preferencias.faltaQuien.value)
        assertTrue(app.preferencias.configurada)
        // Y ya no se vuelve a preguntar.
        sincronizar()
        assertFalse(app.preferencias.faltaQuien.value)
    }

    /**
     * Se emparejan, pero se corta antes de que llegue nada, y en el móvil nuevo se empieza de cero con los nombres en otro
     * orden. Cuando por fin se sincronizan (solos, por la wifi), lo del otro móvil sigue mandando.
     */
    @Test
    fun siSeCortoAntesDeRecibirNadaLoQueSeEscribaDespuesTambienCede() {
        val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 9 }))
        app.sincronizador.emparejados.guardar(Emparejado(otro.id, clave))
        otro.emparejados.guardar(Emparejado(app.preferencias.origen, clave))
        MovilNuevo.ceder(app)

        empezarAqui(Persona.P1, "Luis", "Ana")
        app.secretos.guardar("eb.p2.pkcs8", "clave-probada")
        sincronizar()

        assertEquals(listOf("Ana", "Luis"), nombresDelOtro())
        assertEquals("Ana", app.preferencias.nombre(Persona.P1))
        assertEquals(Persona.P2, app.preferencias.yo)
        assertEquals("clave-buena", otro.secretos.leer("eb.p2.pkcs8"))
        assertEquals("clave-buena", app.secretos.leer("eb.p2.pkcs8"))

        // Y una vez recibido, lo que se cambie aquí cuenta como siempre.
        runBlocking { app.personas.guardarNombre(Persona.P2, "Luisito") }
        sincronizar()
        assertEquals(listOf("Ana", "Luisito"), nombresDelOtro())
    }

    /** La clave de EODHD se borró hace tiempo en el otro móvil y aquí se acaba de poner: se queda y le llega. */
    @Test
    fun unaClaveRecienPuestaNoSePierdePorqueElOtroLaBorrara() {
        otro.secretos.guardar("eodhd.token", null)
        empezarAqui(Persona.P1, "Ana", "Luis")
        app.secretos.guardar("eodhd.token", "recien-puesta")
        emparejarYSincronizar()
        assertEquals("recien-puesta", app.secretos.leer("eodhd.token"))
        sincronizar()
        assertEquals("recien-puesta", otro.secretos.leer("eodhd.token"))
        assertEquals("recien-puesta", app.secretos.leer("eodhd.token"))
    }

    @Test
    fun siNoSeReconoceElNombreSePregunta() {
        empezarAqui(Persona.P1, "Lucho", "Anita")
        emparejarYSincronizar()
        assertTrue(app.preferencias.faltaQuien.value)
        assertEquals("Luis", app.preferencias.nombre(Persona.P2))
    }

    /** Un móvil con sus cuentas no cede nada: gana lo más reciente, como siempre, y sigue siendo de quien era. */
    @Test
    fun unMovilConDatosNoCede() {
        empezarAqui(Persona.P2, "Ana", "Luisito")
        val c = otro.volcar("accounts").single()
        app.db.openHelper.writableDatabase.insert(
            "accounts",
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            android.content.ContentValues().apply { for ((k, v) in c) if (v is Long) put(k, v) else if (v is String) put(k, v) else putNull(k) },
        )
        emparejarYSincronizar()
        assertEquals(Persona.P2, app.preferencias.yo)
        assertFalse(app.preferencias.faltaQuien.value)
        assertEquals("Luisito", app.preferencias.nombre(Persona.P2))
        assertEquals(listOf("Ana", "Luisito"), nombresDelOtro())
    }

    @Test
    fun elNombreSeReconoceSinMirarAcentosNiMayusculas() {
        val nombres = mapOf(Persona.P1 to "Ángela", Persona.P2 to "Iñaki")
        assertEquals(Persona.P1, MovilNuevo.quien(" angela", nombres))
        assertEquals(Persona.P2, MovilNuevo.quien("INAKI", nombres))
        assertNull(MovilNuevo.quien("Eva", nombres))
        assertNull(MovilNuevo.quien("Eva", mapOf(Persona.P1 to "Eva", Persona.P2 to "eva")))
    }
}
