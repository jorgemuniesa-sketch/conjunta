package es.carteraconjunta.app.sincronizacion

import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.concurrent.thread

/**
 * Emparejar por Bluetooth con lo que pasa en los móviles de verdad ([AireNearby]): uno que empieza antes que el otro,
 * uno que no ve al otro, peticiones que fallan, los dos pidiendo a la vez y conexiones que se quedan a medias. Los
 * dos móviles tienen que acabar conectados, cada uno con un papel distinto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConexionNearbyTest {

    private val aire = AireNearby()
    private val clienteA = aire.movil("AAAA")
    private val clienteB = aire.movil("BBBB")
    private val conectadoA = CompletableDeferred<ConexionEstablecida>()
    private val conectadoB = CompletableDeferred<ConexionEstablecida>()

    // Nombres fijos para saber quién tiene el turno: el de A es el menor.
    private val a = ConexionNearby(clienteA, ConexionNearby.SERVICIO_EMPAREJAR, conectadoA, nombre = "0000aaaa0000")
    private val b = ConexionNearby(clienteB, ConexionNearby.SERVICIO_EMPAREJAR, conectadoB, nombre = "ffffbbbbffff")

    @After
    fun terminar() {
        a.terminar()
        b.terminar()
    }

    /** `empezar` espera a Nearby y no se puede llamar desde el hilo principal. */
    private fun empezar(c: ConexionNearby) {
        var error: Throwable? = null
        thread { error = runCatching { c.empezar() }.exceptionOrNull() }.join()
        error?.let { throw it }
    }

    private fun conectadosConPapelesDistintos() {
        assertTrue("A no se ha conectado", conectadoA.isCompleted)
        assertTrue("B no se ha conectado", conectadoB.isCompleted)
        val ra = conectadoA.getCompleted().rol
        val rb = conectadoB.getCompleted().rol
        assertNotEquals(ra, rb)
        // El de nombre menor inicia el protocolo, pidiera quien pidiera la conexión.
        assertEquals(Rol.INICIADOR, ra)
        // Y la conexión sirve: los mensajes llegan en los dos sentidos, también pasado un rato.
        aire.avanzar(20_000)
        val ca = conectadoA.getCompleted().canal
        val cb = conectadoB.getCompleted().canal
        thread { ca.enviar(byteArrayOf(1, 2, 3)) }.join()
        assertArrayEquals(byteArrayOf(1, 2, 3), cb.recibir())
        thread { cb.enviar(byteArrayOf(4)) }.join()
        assertArrayEquals(byteArrayOf(4), ca.recibir())
    }

    @Test
    fun losDosALaVezSeConectan() {
        empezar(a)
        empezar(b)
        aire.avanzar(10_000)
        conectadosConPapelesDistintos()
        // Lo pide solo el que tiene el turno.
        assertEquals(1, aire.peticiones)
    }

    @Test
    fun daIgualQuienEmpieceAntes() {
        empezar(b)
        aire.avanzar(40_000)
        assertFalse(conectadoB.isCompleted)
        empezar(a)
        aire.avanzar(10_000)
        conectadosConPapelesDistintos()
    }

    @Test
    fun siSoloElDeNombreMayorVeAlOtroLaPideEl() {
        aire.ve = { quien, _ -> quien == clienteB }
        empezar(a)
        empezar(b)
        aire.avanzar(3_000)
        assertFalse("Aún le toca esperar al de nombre menor", conectadoB.isCompleted)
        aire.avanzar(10_000)
        conectadosConPapelesDistintos()
    }

    @Test
    fun lasPeticionesQueFallanSeReintentan() {
        aire.fallosAlPedir += listOf(
            ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR,
            ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR,
            ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR,
            ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR,
        )
        empezar(a)
        empezar(b)
        aire.avanzar(60_000)
        conectadosConPapelesDistintos()
        assertTrue(aire.peticiones >= 5)
    }

    @Test
    fun siLosDosPidenALaVezNoSeRechazaLaConexion() {
        // La conexión tarda más que la espera del segundo: los dos la piden y Nearby la anuncia dos veces.
        aire.retrasoMs = ConexionNearby.ESPERA_SEGUNDO_MS + 2_000
        aire.duplicarSimultaneas = true
        empezar(a)
        empezar(b)
        aire.avanzar(30_000)
        conectadosConPapelesDistintos()
        assertEquals(2, aire.peticiones)
    }

    @Test
    fun siLosDosPidenALaVezYNearbyDiceYaConectadosSeSigue() {
        aire.retrasoMs = ConexionNearby.ESPERA_SEGUNDO_MS + 2_000
        empezar(a)
        empezar(b)
        aire.avanzar(30_000)
        conectadosConPapelesDistintos()
        assertNull("«Ya conectados» no es un fallo", b.ultimoCodigo)
    }

    @Test
    fun unaConexionQueSeQuedaAMediasSeCortaYSeVuelveAPedir() {
        aire.resultadosPerdidos = 1
        empezar(a)
        empezar(b)
        aire.avanzar(ConexionNearby.ESPERA_RESULTADO_MS - 1_000)
        assertFalse(conectadoA.isCompleted)
        aire.avanzar(30_000)
        conectadosConPapelesDistintos()
    }

    /**
     * Nearby le da otro identificador al otro móvil si vuelve a anunciarse. Si pasa mientras una conexión con el de antes se
     * queda a medias, al soltarla se pide al nuevo: antes se perdía el turno y solo quedaba esperar a que pidiera él.
     */
    @Test
    fun siElOtroCambiaDeIdentificadorConUnaConexionAMediasSePideAlNuevo() {
        aire.ve = { quien, _ -> quien == clienteA }
        aire.resultadosPerdidos = 1
        empezar(a)
        empezar(b)
        aire.avanzar(3_000)
        b.dejarDeBuscar()
        val conNuevoId = CompletableDeferred<ConexionEstablecida>()
        val b2 = ConexionNearby(aire.movil("CCCC"), ConexionNearby.SERVICIO_EMPAREJAR, conNuevoId, nombre = "ffffbbbbffff")
        empezar(b2)
        aire.avanzar(ConexionNearby.ESPERA_RESULTADO_MS + 10_000)
        assertTrue("no se ha pedido al nuevo", conectadoA.isCompleted && conNuevoId.isCompleted)
        b2.terminar()
    }

    @Test
    fun sinElOtroNoSeVeANadie() {
        empezar(a)
        aire.avanzar(ControladorNearby.BUSQUEDA_MS)
        assertFalse(conectadoA.isCompleted)
        assertFalse(a.seVioAlOtro)
        assertEquals(0, aire.peticiones)
    }

    @Test
    fun siSeVePeroNoConectaSeSabeYSeGuardaElCodigo() {
        aire.siempreFallaCon = ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR
        empezar(a)
        empezar(b)
        aire.avanzar(ControladorNearby.BUSQUEDA_MS)
        assertFalse(conectadoA.isCompleted)
        assertTrue(a.seVioAlOtro)
        assertEquals(ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR, a.ultimoCodigo)
        // Se ha seguido intentando todo el rato, sin pasarse: con esperas que crecen, no en bucle.
        assertTrue(aire.peticiones in 8..60)
    }

    @Test
    fun conOtroServicioNoSeConectan() {
        // Uno toca Emparejar y el otro Sincronizar ahora: no se mezclan.
        val otroConectado = CompletableDeferred<ConexionEstablecida>()
        val sincronizar = ConexionNearby(clienteB, ConexionNearby.SERVICIO_SINCRONIZAR, otroConectado, nombre = "ffffbbbbffff")
        empezar(a)
        empezar(sincronizar)
        aire.avanzar(30_000)
        assertFalse(conectadoA.isCompleted)
        assertFalse(a.seVioAlOtro)
        sincronizar.terminar()
    }

    @Test
    fun siNoPuedeAnunciarseDiceElCodigo() {
        clienteA.fallarAlAnunciar = ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION
        val e = runCatching { empezar(a) }.exceptionOrNull()
        assertTrue(e is ConexionNearby.NoEmpieza)
        assertEquals(ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION, (e as ConexionNearby.NoEmpieza).codigo)
    }

    @Test
    fun avisaUnaVezAlVerAlOtro() {
        var avisos = 0
        val conAviso = ConexionNearby(clienteB, ConexionNearby.SERVICIO_EMPAREJAR, conectadoB, nombre = "ffffbbbbffff") { avisos++ }
        empezar(a)
        empezar(conAviso)
        aire.avanzar(10_000)
        assertEquals(1, avisos)
        conAviso.terminar()
    }
}
