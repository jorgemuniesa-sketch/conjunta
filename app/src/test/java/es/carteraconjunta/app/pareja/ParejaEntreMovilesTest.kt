package es.carteraconjunta.app.pareja

import es.carteraconjunta.app.datos.db.AjusteParejaE
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * Los acuerdos de la pareja viajan entre los dos móviles como las demás tablas, para que los dos enseñen las mismas
 * cuentas de la conjunta: dos móviles enteros (cada uno con su base de datos en memoria) que se ponen al día por el
 * buzón cifrado. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ParejaEntreMovilesTest {

    private val a = Movil("movil-a")
    private val b = Movil("movil-b")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 7 + 3).toByte() }))
    // Al cerrar la base de datos, lo que aún estuviera leyendo puede fallar: no es un fallo de la prueba.
    private val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
    private val nombres = mapOf(Persona.P1 to "Ana", Persona.P2 to "Luis")

    private val enA = acuerdos(a)
    private val enB = acuerdos(b)

    private fun acuerdos(m: Movil) = AcuerdosPareja(m.db, ambito, { m.id }, { m.reloj++ }) { nombres.getValue(it) }

    @Before
    fun emparejar() {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
    }

    @After
    fun cerrar() {
        runBlocking { ambito.coroutineContext.job.cancelAndJoin() }
        a.cerrar()
        b.cerrar()
    }

    /** Pasadas alternas por el buzón, con lo de cada móvil ya guardado, hasta que ninguno tiene nada que bajar ni que subir. */
    private fun porElBuzon() {
        runBlocking { withTimeout(5_000) { enA.asentar(); enB.asentar() } }
        repeat(6) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    /** Lo que enseña [acuerdos] cuando ya coincide con lo que tiene guardado su móvil [m]. */
    private fun vistos(acuerdos: AcuerdosPareja, m: Movil): AjustesPareja = runBlocking {
        val guardado = AcuerdosPareja.deFilas(m.db.pareja().leer())
        withTimeout(5_000) { acuerdos.ajustes.first { it == guardado } }
    }

    private fun mismaTabla() = assertEquals(a.volcar("pair_settings"), b.volcar("pair_settings"))

    @Test
    fun loQueSeAcuerdaEnUnMovilSeVeEnElOtro() {
        val bizum = ClaveMovimiento("casa", "bizum-1")
        enA.anadirPalabra(Persona.P1, "Talleres del Ebro")
        enA.asignar(bizum, AsignacionManual.P2)
        assertEquals(AjustesPareja.DE_FABRICA, vistos(enB, b))

        porElBuzon()

        val enElOtro = vistos(enB, b)
        assertEquals(listOf("talleres del ebro"), enElOtro.palabrasDe(Persona.P1))
        assertEquals(mapOf(bizum to AsignacionManual.P2), enElOtro.asignaciones)
        mismaTabla()
        // Lo que guarda el servicio no se lee sin la clave: ni las palabras de la pareja.
        assertTrue(servicio.guardado().none { String(it, Charsets.ISO_8859_1).contains("talleres") })

        // B quita la palabra, cambia de quién es la entrada y devuelve otra a que se decida sola: A lo ve igual.
        b.reloj = 5_000
        enB.quitarPalabra(Persona.P1, "talleres del ebro")
        enB.asignar(bizum, AsignacionManual.NO_ES)
        porElBuzon()
        val deVuelta = vistos(enA, a)
        assertEquals(emptyList<String>(), deVuelta.palabrasDe(Persona.P1))
        assertEquals(mapOf(bizum to AsignacionManual.NO_ES), deVuelta.asignaciones)
        mismaTabla()

        a.reloj = 9_000
        enA.asignar(bizum, null)
        porElBuzon()
        assertTrue(vistos(enB, b).asignaciones.isEmpty())
        mismaTabla()
    }

    @Test
    fun siLosDosCambianLoMismoGanaElUltimoCambioEnLosDos() {
        val bizum = ClaveMovimiento("casa", "bizum-1")
        a.reloj = 20_000
        b.reloj = 30_000
        enA.asignar(bizum, AsignacionManual.P1)
        enB.asignar(bizum, AsignacionManual.P2)
        // La misma palabra, cada uno para una persona distinta, sin haberse visto: no puede acabar siendo de las dos.
        enA.anadirPalabra(Persona.P1, "taller")
        enB.anadirPalabra(Persona.P2, "Taller")

        porElBuzon()

        for (ajustes in listOf(vistos(enA, a), vistos(enB, b))) {
            assertEquals(mapOf(bizum to AsignacionManual.P2), ajustes.asignaciones)
            assertEquals(emptyList<String>(), ajustes.palabrasDe(Persona.P1))
            assertEquals(listOf("taller"), ajustes.palabrasDe(Persona.P2))
        }
        mismaTabla()
        assertEquals(2, a.volcar("pair_settings").size)
    }

    @Test
    fun laFilaDelRepartoDeLaVersionDosSigueViajandoSinCambiarNada() {
        // Un móvil que tenía la versión 2 guardó el reparto acordado, que ya no existe: la fila viaja como cualquier otra.
        runBlocking { a.db.pareja().guardar(AjusteParejaE(AcuerdosPareja.REPARTO, "70", 10_000, a.id)) }
        enA.anadirPalabra(Persona.P2, "gastos de casa")

        porElBuzon()

        mismaTabla()
        assertEquals(listOf("70"), runBlocking { b.db.pareja().leer() }.filter { it.id == AcuerdosPareja.REPARTO }.map { it.value })
        val enElOtro = vistos(enB, b)
        assertEquals(listOf("gastos de casa"), enElOtro.palabrasDe(Persona.P2))
        assertTrue(enElOtro.asignaciones.isEmpty())
    }
}
