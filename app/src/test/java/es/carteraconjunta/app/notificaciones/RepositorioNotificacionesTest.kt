package es.carteraconjunta.app.notificaciones

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.CONJUNTA
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.TR_ANA
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.TR_LUIS
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.hora
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.leida
import es.carteraconjunta.app.notificaciones.DatosNotificaciones.sinTexto
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.VentanaBajas
import es.carteraconjunta.core.notificaciones.Capturas
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Emparejar lo leído con los movimientos sin concepto de la cuenta de Trade Republic, en la base de datos de verdad: qué
 * se escribe, que una lectura posterior del banco no lo borra ni lo duplica, que pasa al movimiento que sustituye a otro
 * y que se vuelve a poner si se pierde. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioNotificacionesTest {

    private val db: BaseDatos = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private var reloj = 1_000L
    private val ahora = { reloj++ }
    private val soporte = SoporteEnMemoria()
    private var yo: Persona? = Persona.P1
    private val repo = RepositorioNotificaciones(db, AlmacenNotificaciones(soporte), { yo }, { "movil-ana" }, ahora)
    private val bancos = RepositorioBancos(db, { "movil-ana" }, ahora)

    @Before
    fun datos() = runBlocking { DatosNotificaciones.cuentas(db) }

    @After
    fun cerrar() = db.close()

    private fun movimiento(cuenta: String, id: String) = runBlocking { db.bancos().movimientos(cuenta, listOf(id)).singleOrNull() }

    private fun puesto(cuenta: String, id: String) =
        runBlocking { db.ajustesCompartidos().buscar(ConceptoPuesto.id(cuenta, id))?.takeIf { !it.borrado } }?.let { ConceptoPuesto.deTexto(it.value) }

    @Test
    fun dosPagosIgualesConLaMismaClaveSonDosSiSuTextoCambia() {
        // Dos viajes de metro en cinco minutos que la app avisa con la misma clave: con otro texto, dos; el mismo texto
        // otra vez (la app actualiza la notificación), uno.
        fun metro(cuando: String, texto: String) = repo.anotar(
            FuenteNotificacion.TRADE_REPUBLIC, "k-metro", hora(cuando), leida("Trade Republic", "Has pagado 1,50 € en METRO"),
            Capturas.huella(texto),
        )
        metro("2026-10-10T08:01", "Has pagado 1,50 € en METRO · 8:01")
        metro("2026-10-10T08:03", "Has pagado 1,50 € en METRO · 8:01")
        assertEquals(1, repo.capturas.value.entendidas.size)
        metro("2026-10-10T08:06", "Has pagado 1,50 € en METRO · 8:06")
        assertEquals(2, repo.capturas.value.entendidas.size)
    }

    private fun pagoEnMercadona(cuando: String = "2026-10-10T13:42", clave: String = "k1") =
        repo.anotar(FuenteNotificacion.TRADE_REPUBLIC, clave, hora(cuando), leida("Trade Republic", "Has pagado 12,50 € en MERCADONA"))

    @Test
    fun ponElConceptoEnElMovimientoSinTextoYDejaDeDondeSalio() = runBlocking {
        pagoEnMercadona()
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:pago", "2026-10-11", -1_250)))
        // Lo mismo en otra cuenta (la conjunta) o en la Trade Republic de Luis no cuenta: solo la de quien usa el móvil.
        bancos.guardarMovimientos(CONJUNTA, listOf(sinTexto(CONJUNTA, "h:otro", "2026-10-11", -1_250)))
        bancos.guardarMovimientos(TR_LUIS, listOf(sinTexto(TR_LUIS, "h:luis", "2026-10-10", -1_250)))

        assertEquals(1, repo.ponerConceptos())
        val m = movimiento(TR_ANA, "h:pago")!!
        assertEquals("Pago con tarjeta · MERCADONA", m.description)
        assertEquals("movil-ana", m.origen)
        assertEquals("", movimiento(CONJUNTA, "h:otro")!!.description)
        assertEquals("", movimiento(TR_LUIS, "h:luis")!!.description)
        val de = puesto(TR_ANA, "h:pago")!!
        assertEquals(hora("2026-10-10T13:42"), de.hora)
        assertEquals("tr", de.fuente)
        assertEquals("pago", de.tipo)
        // Ya usada: se borra del móvil, y otra pasada no hace nada.
        assertTrue(repo.capturas.value.entendidas.isEmpty())
        assertEquals(0, repo.ponerConceptos())
        // No se ha guardado ningún texto de la notificación.
        assertTrue(!soporte.texto!!.contains("Has pagado"))
    }

    @Test
    fun siElMovimientoAunNoHaLlegadoEsperaYSePoneAlLlegar() = runBlocking {
        pagoEnMercadona()
        assertEquals(0, repo.ponerConceptos())
        assertEquals(1, repo.capturas.value.entendidas.size)
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:pago", "2026-10-12", -1_250)))
        assertEquals(1, repo.ponerConceptos())
        assertEquals("Pago con tarjeta · MERCADONA", movimiento(TR_ANA, "h:pago")!!.description)
    }

    @Test
    fun unaLecturaPosteriorDelBancoNoBorraElConceptoNiDuplicaElMovimiento() = runBlocking {
        pagoEnMercadona()
        val leido = sinTexto(TR_ANA, "h:pago", "2026-10-11", -1_250)
        bancos.guardarMovimientos(TR_ANA, listOf(leido))
        repo.ponerConceptos()
        val antes = movimiento(TR_ANA, "h:pago")!!

        // El banco vuelve a dar lo mismo, sin texto, en una lectura completa con su ventana: no cambia nada.
        val ventana = VentanaBajas(LocalDate.parse("2026-10-05"), LocalDate.parse("2026-10-15"))
        assertEquals(0, bancos.guardarMovimientos(TR_ANA, listOf(leido), ventana))
        assertEquals(antes, movimiento(TR_ANA, "h:pago"))
        assertEquals(1, db.bancos().movimientosDeCuenta(TR_ANA).size)
    }

    @Test
    fun siElBancoCambiaElIdentificadorElNuevoSeQuedaConElConceptoYSuOrigen() = runBlocking {
        pagoEnMercadona()
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:antes", "2026-10-11", -1_250)))
        repo.ponerConceptos()

        // El banco corrige la fecha: el movimiento vuelve con otro identificador de hash y el anterior se da de baja.
        val ventana = VentanaBajas(LocalDate.parse("2026-10-05"), LocalDate.parse("2026-10-15"))
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:despues", "2026-10-12", -1_250)), ventana)
        assertTrue(movimiento(TR_ANA, "h:antes")!!.borrado)
        assertEquals("Pago con tarjeta · MERCADONA", movimiento(TR_ANA, "h:despues")!!.description)
        assertNotNull(puesto(TR_ANA, "h:despues"))
        assertNull(puesto(TR_ANA, "h:antes"))
    }

    @Test
    fun siElConceptoSePierdeSeVuelveAPonerYLoDelBancoSeRespeta() = runBlocking {
        pagoEnMercadona()
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:pago", "2026-10-11", -1_250)))
        repo.ponerConceptos()
        // Llega del otro móvil la fila sin texto (leyó el banco antes de recibir el concepto) y gana por ser más reciente.
        val pisada = movimiento(TR_ANA, "h:pago")!!.copy(description = "", actualizadoEn = reloj++, origen = "movil-luis")
        db.bancos().guardarMovimientos(listOf(pisada))
        // Este móvil ya no tiene la notificación, pero sí de dónde salió: lo vuelve a poner.
        yo = null
        assertEquals(1, repo.ponerConceptos())
        assertEquals("Pago con tarjeta · MERCADONA", movimiento(TR_ANA, "h:pago")!!.description)

        // Si el banco (o el CSV) da otro texto, se queda el suyo.
        db.bancos().guardarMovimientos(listOf(movimiento(TR_ANA, "h:pago")!!.copy(description = "MERCADONA VALENCIA")))
        assertEquals(0, repo.ponerConceptos())
        assertEquals("MERCADONA VALENCIA", movimiento(TR_ANA, "h:pago")!!.description)
    }

    @Test
    fun unaPorMovimientoYConVariasElMasCercano() = runBlocking {
        pagoEnMercadona("2026-10-10T09:00", "k1")
        pagoEnMercadona("2026-10-10T18:00", "k2")
        bancos.guardarMovimientos(
            TR_ANA,
            listOf(
                sinTexto(TR_ANA, "h:lejos", "2026-10-14", -1_250),
                sinTexto(TR_ANA, "h:cerca", "2026-10-11", -1_250),
            ),
        )
        assertEquals(2, repo.ponerConceptos())
        assertEquals(hora("2026-10-10T09:00"), puesto(TR_ANA, "h:cerca")!!.hora)
        assertEquals(hora("2026-10-10T18:00"), puesto(TR_ANA, "h:lejos")!!.hora)
    }

    @Test
    fun unaNotificacionQueNoSeEmparejaSolaSePoneAManoComoSiSeHubieraEmparejado() = runBlocking {
        // El movimiento lleva fecha de ocho días antes del aviso: solo no se empareja, pero en su detalle se ofrece.
        pagoEnMercadona()
        bancos.guardarMovimientos(TR_ANA, listOf(sinTexto(TR_ANA, "h:antes", "2026-10-02", -1_250)))
        bancos.guardarMovimientos(TR_LUIS, listOf(sinTexto(TR_LUIS, "h:luis", "2026-10-02", -1_250)))
        assertEquals(0, repo.ponerConceptos())
        val espera = repo.capturas.value
        val candidata = repo.candidatas(espera, TR_ANA, "h:antes").single()
        // En la cuenta de Luis no: sus notificaciones llegan a su móvil.
        assertTrue(repo.candidatas(espera, TR_LUIS, "h:luis").isEmpty())
        assertEquals(false, repo.asignar(candidata.id, TR_LUIS, "h:luis"))

        assertTrue(repo.asignar(candidata.id, TR_ANA, "h:antes"))
        val m = movimiento(TR_ANA, "h:antes")!!
        assertEquals("Pago con tarjeta · MERCADONA", m.description)
        assertEquals("movil-ana", m.origen)
        assertEquals(hora("2026-10-10T13:42"), puesto(TR_ANA, "h:antes")!!.hora)
        // Ya no espera, y con texto el movimiento ya no tiene candidatas; ponerla otra vez no hace nada.
        assertTrue(repo.capturas.value.entendidas.isEmpty())
        assertTrue(repo.candidatas(espera, TR_ANA, "h:antes").isEmpty())
        assertEquals(false, repo.asignar(candidata.id, TR_ANA, "h:antes"))
    }

    @Test
    fun loNoEntendidoSeGuardaConSuTextoYSeBorraLoViejo() = runBlocking {
        repo.anotar(FuenteNotificacion.TRADE_REPUBLIC, "k", hora("2026-10-10T10:00"), leida(null, "Movimiento en tu cuenta: 3,00 €"))
        assertEquals(listOf("Movimiento en tu cuenta: 3,00 €"), repo.capturas.value.sinEntender.map { it.texto })
        repo.borrarSinEntender()
        assertTrue(repo.capturas.value.sinEntender.isEmpty())
        // A los 60 días se va lo que no se usó.
        pagoEnMercadona("2026-07-01T10:00")
        reloj = hora("2026-10-10T10:00")
        repo.ponerConceptos()
        assertTrue(repo.capturas.value.entendidas.isEmpty())
    }
}
