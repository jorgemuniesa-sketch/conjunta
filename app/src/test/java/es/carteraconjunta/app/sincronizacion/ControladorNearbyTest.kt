package es.carteraconjunta.app.sincronizacion

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ResultadoSincronizacion
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.concurrent.thread

/**
 * Emparejar «estando juntos» de punta a punta, como lo hace la pantalla: este móvil (la app de verdad, con su
 * [ControladorNearby]) y el de la pareja ([Movil]) se encuentran por un Nearby de mentira ([AireNearby]) en el que la
 * primera petición falla como en un móvil de verdad, comparan el código y se pasan los datos y las claves. Y lo que se
 * ve cuando no sale: el Bluetooth apagado, no encontrar al otro o verlo y no poder conectar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ControladorNearbyTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private val aire = AireNearby()
    private val esteMovil = aire.movil("AAAA")
    private val suMovil = aire.movil("BBBB")
    private val pareja = Movil("movil-pareja")
    private var otro: ConexionNearby? = null

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        bluetooth(encendido = true)
    }

    @After
    fun terminar() {
        otro?.terminar()
        aire.avanzar(1_000)
        pareja.cerrar()
        KeystoreDePrueba.quitar()
    }

    private fun bluetooth(encendido: Boolean) {
        val adaptador = (app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        shadowOf(adaptador).setEnabled(encendido)
    }

    private fun controlador(busquedaMs: Long = ControladorNearby.BUSQUEDA_MS) = ControladorNearby(app, { esteMovil }, busquedaMs)

    /** Avanza el reloj del hilo principal hasta que se cumpla [condicion] (o se rinde a los 30 s de verdad). */
    private fun hasta(condicion: () -> Boolean) {
        val limite = System.currentTimeMillis() + 30_000
        while (!condicion()) {
            check(System.currentTimeMillis() < limite) { "No llega a pasar" }
            aire.avanzar(200)
            Thread.sleep(5)
        }
    }

    /** El otro móvil toca también el botón: se anuncia, busca y, cuando conecta, hace su parte del protocolo. */
    private fun otroMovilToca(servicio: String, emparejar: Boolean): () -> ResultadoSincronizacion {
        val conectado = CompletableDeferred<ConexionEstablecida>()
        val c = ConexionNearby(suMovil, servicio, conectado).also { otro = it }
        thread { c.empezar() }.join()
        var resultado: Result<ResultadoSincronizacion>? = null
        val hilo = thread {
            resultado = runCatching {
                while (!conectado.isCompleted) Thread.sleep(5)
                val e = conectado.getCompleted()
                if (emparejar) pareja.sincronizador.emparejar(e.canal, e.rol) { true }
                pareja.sincronizador.sincronizar(e.canal, e.rol, Via.NEARBY, ConexionNearby.MAXIMO_MENSAJE).also {
                    if (e.rol == Rol.RESPONDEDOR) e.canal.esperarCierre(ControladorNearby.CIERRE_MS)
                }
            }
        }
        return {
            hasta { !hilo.isAlive }
            resultado!!.getOrThrow()
        }
    }

    @Test
    fun emparejaPorBluetoothAunqueLaPrimeraPeticionFalleYSePasanDatosYClaves() {
        aire.fallosAlPedir += ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR
        pareja.insertar("plans", filaInventada(pareja, "plans", 1, 5_000, pareja.id))
        pareja.secretos.guardar("sesion.ibercaja", "sesion-inventada")
        val nearby = controlador()

        nearby.empezar(Modo.EMPAREJAR)
        hasta { nearby.estado.value is EstadoNearby.Buscando }
        val resultadoPareja = otroMovilToca(ConexionNearby.servicio(app.packageName, emparejar = true), emparejar = true)

        hasta { nearby.estado.value is EstadoNearby.Codigo }
        nearby.responder(true)
        hasta { nearby.estado.value is EstadoNearby.Hecho }
        val hecho = nearby.estado.value as EstadoNearby.Hecho
        assertEquals(1, hecho.recibidos)
        assertEquals(1, resultadoPareja().enviados)

        assertTrue(app.emparejado())
        assertEquals(pareja.id, app.sincronizador.emparejados.idOtro())
        assertEquals("sesion-inventada", app.secretos.leer("sesion.ibercaja"))
        hasta { !nearby.ocupado }
    }

    @Test
    fun conElBluetoothApagadoNoSeEmpiezaYSeDice() {
        bluetooth(encendido = false)
        val nearby = controlador()
        nearby.empezar(Modo.EMPAREJAR)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        assertEquals(EstadoNearby.Fallo(MotivoFallo.BLUETOOTH_APAGADO), nearby.estado.value)
        assertEquals(Arreglo.ACTIVAR_BLUETOOTH, arreglo(nearby.estado.value as EstadoNearby.Fallo))
        assertEquals(0, aire.peticiones)
    }

    @Test
    fun sinElOtroMovilSeDiceQueNoSeHaEncontradoYSeSugiereLaUbicacionSiEstaApagada() {
        shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager).setLocationEnabled(false)
        val nearby = controlador(busquedaMs = 1_500)
        nearby.empezar(Modo.SINCRONIZAR)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        assertEquals(MotivoFallo.NO_ENCONTRADO, fallo.motivo)
        assertTrue(fallo.ubicacionApagada)
        assertEquals(Arreglo.UBICACION, arreglo(fallo))
    }

    @Test
    fun siSeVePeroNoConectaSeDiceConElCodigo() {
        aire.siempreFallaCon = ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR
        val nearby = controlador(busquedaMs = 4_000)
        nearby.empezar(Modo.SINCRONIZAR)
        hasta { nearby.estado.value is EstadoNearby.Buscando }
        otroMovilToca(ConexionNearby.servicio(app.packageName, emparejar = false), emparejar = false)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        assertEquals(MotivoFallo.NO_CONECTA, fallo.motivo)
        assertEquals(ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR, fallo.codigo)
    }

    /**
     * La versión de pruebas (otro paquete) y la de verdad no se encuentran: aunque las dos busquen a la vez, una no
     * empareja con la otra ni le pasa sus datos inventados. Y la que se publica sigue con los servicios de siempre.
     */
    @Test
    fun laVersionDePruebasNoEncuentraALaDeVerdad() {
        val otroPaquete = if (app.packageName == ConexionNearby.PAQUETE_PUBLICADO) "${ConexionNearby.PAQUETE_PUBLICADO}.prueba" else ConexionNearby.PAQUETE_PUBLICADO
        val nearby = controlador(busquedaMs = 1_500)
        nearby.empezar(Modo.EMPAREJAR)
        hasta { nearby.estado.value is EstadoNearby.Buscando }
        otroMovilToca(ConexionNearby.servicio(otroPaquete, emparejar = true), emparejar = true)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        assertEquals(MotivoFallo.NO_ENCONTRADO, (nearby.estado.value as EstadoNearby.Fallo).motivo)
        assertTrue(!app.emparejado())

        assertEquals("es.carteraconjunta.app.emparejar", ConexionNearby.servicio(ConexionNearby.PAQUETE_PUBLICADO, emparejar = true))
        assertEquals("es.carteraconjunta.app.sincronizar", ConexionNearby.servicio(ConexionNearby.PAQUETE_PUBLICADO, emparejar = false))
    }

    @Test
    fun siNearbyNoPuedeEmpezarSeDicePorQueConSuCodigo() {
        esteMovil.fallarAlAnunciar = ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION
        val nearby = controlador()
        nearby.empezar(Modo.EMPAREJAR)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        assertEquals(
            EstadoNearby.Fallo(MotivoFallo.SIN_PERMISO, ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION),
            nearby.estado.value,
        )
    }

    @Test
    fun cancelarNoDejaLaPantallaBuscandoYSePuedeEmpezarOtraVezEnSeguida() {
        val nearby = controlador()
        repeat(20) {
            nearby.empezar(Modo.SINCRONIZAR)
            nearby.cancelar()
            assertEquals(EstadoNearby.Inactivo, nearby.estado.value)
        }
        // Lo que quedara cerrándose de las anteriores no vuelve a poner nada encima.
        hasta { true }
        Thread.sleep(300)
        aire.avanzar(1_000)
        assertEquals(EstadoNearby.Inactivo, nearby.estado.value)
        nearby.empezar(Modo.SINCRONIZAR)
        hasta { nearby.estado.value is EstadoNearby.Buscando && nearby.ocupado }
        nearby.cancelar()
    }
}
