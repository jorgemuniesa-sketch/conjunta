package es.carteraconjunta.app.notificaciones

import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.TR_ANA
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.hora
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.leida
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.sinTexto
import es.carteraconjunta.app.sincronizacion.Movil
import es.carteraconjunta.app.sincronizacion.ServicioDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/**
 * El concepto que pone una notificación entre los dos móviles, por el buzón cifrado: el de Ana recibe la notificación de
 * su Trade Republic y lo escribe en el movimiento; el de Luis no la recibe, pero le llega el concepto y de dónde salió, y
 * los dos acaban con las mismas tablas. También si el de Luis lee el banco antes de recibirlo y su fila sin texto gana.
 * Dos móviles enteros, cada uno con su base de datos en memoria. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConceptosEntreMovilesTest {

    private val a = Movil("movil-ana")
    private val b = Movil("movil-luis")
    private val servicio = ServicioDePrueba()
    private val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { (it * 7 + 3).toByte() }))

    // Un reloj para los dos, que siempre avanza: así «el último cambio» es el que se hizo después.
    private var reloj = 1_000L
    private val ahora = { reloj++ }

    private val notificacionesA = RepositorioNotificaciones(a.db, AlmacenNotificaciones(SoporteEnMemoria()), { Persona.P1 }, { a.id }, ahora)
    private val notificacionesB = RepositorioNotificaciones(b.db, AlmacenNotificaciones(SoporteEnMemoria()), { Persona.P2 }, { b.id }, ahora)
    private val bancosA = RepositorioBancos(a.db, { a.id }, ahora)
    private val bancosB = RepositorioBancos(b.db, { b.id }, ahora)

    @Before
    fun preparar() = runBlocking {
        a.emparejados.guardar(Emparejado(b.id, clave))
        b.emparejados.guardar(Emparejado(a.id, clave))
        DatosNotificaciones.cuentas(a.db)
        DatosNotificaciones.cuentas(b.db)
    }

    @After
    fun cerrar() {
        a.cerrar()
        b.cerrar()
    }

    private fun porElBuzon() {
        repeat(8) {
            val ra = a.sincronizador.porBuzon(servicio)!!
            val rb = b.sincronizador.porBuzon(servicio)!!
            if (!ra.bajado && !ra.subido && !rb.bajado && !rb.subido) return
        }
        fail("Los móviles siguen subiendo o bajando bloques")
    }

    private fun descripcion(movil: Movil, id: String) = runBlocking { movil.db.bancos().movimientos(TR_ANA, listOf(id)).single().description }

    private fun mismasTablas() {
        listOf("movements", "shared_settings").forEach { assertEquals(it, a.volcar(it), b.volcar(it)) }
    }

    private fun pagoDeAna() =
        notificacionesA.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k1", hora("2026-10-10T13:42"), leida("Trade Republic", "Has pagado 12,50 € en MERCADONA"))

    @Test
    fun elConceptoYSuOrigenLleganAlOtroMovilYUnaLecturaSuyaNoLosBorra() = runBlocking {
        pagoDeAna()
        val pago = sinTexto(TR_ANA, "h:pago", "2026-10-11", -1_250)
        bancosA.guardarMovimientos(TR_ANA, listOf(pago))
        assertEquals(1, notificacionesA.ponerConceptos())
        porElBuzon()

        assertEquals("Pago con tarjeta · MERCADONA", descripcion(b, "h:pago"))
        val puesto = ConceptoPuesto.deTexto(b.db.ajustesCompartidos().buscar(ConceptoPuesto.id(TR_ANA, "h:pago"))!!.value)!!
        assertEquals(hora("2026-10-10T13:42"), puesto.hora)
        mismasTablas()

        // El de Luis lee después el banco (las sesiones viajan entre los móviles) y le llega el mismo movimiento sin texto.
        assertEquals(0, bancosB.guardarMovimientos(TR_ANA, listOf(pago)))
        assertEquals(0, notificacionesB.ponerConceptos())
        porElBuzon()
        assertEquals("Pago con tarjeta · MERCADONA", descripcion(a, "h:pago"))
        mismasTablas()
    }

    @Test
    fun siElOtroMovilLeeElBancoAntesDeRecibirloLosDosAcabanConElConcepto() = runBlocking {
        pagoDeAna()
        val pago = sinTexto(TR_ANA, "h:pago", "2026-10-11", -1_250)
        bancosA.guardarMovimientos(TR_ANA, listOf(pago))
        notificacionesA.ponerConceptos()
        // Sin pasarse nada, el de Luis lee el banco: su fila sin texto es más reciente y gana al juntarse.
        bancosB.guardarMovimientos(TR_ANA, listOf(pago))
        porElBuzon()
        assertEquals("", descripcion(a, "h:pago"))
        assertEquals("", descripcion(b, "h:pago"))

        // Pero el origen sí ha llegado: el siguiente recálculo de cualquiera de los dos lo vuelve a poner.
        assertEquals(1, notificacionesB.ponerConceptos())
        porElBuzon()
        assertEquals(0, notificacionesA.ponerConceptos())
        assertEquals("Pago con tarjeta · MERCADONA", descripcion(a, "h:pago"))
        assertEquals("Pago con tarjeta · MERCADONA", descripcion(b, "h:pago"))
        mismasTablas()
    }
}
