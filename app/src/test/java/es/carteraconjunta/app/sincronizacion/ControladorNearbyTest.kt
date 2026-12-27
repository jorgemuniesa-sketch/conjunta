package es.carteraconjunta.app.sincronizacion

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.sincronizacion.ClaveEmparejamiento
import es.carteraconjunta.core.sincronizacion.Emparejado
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
import java.util.Base64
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

    private fun controlador(busquedaMs: Long = ControladorNearby.BUSQUEDA_MS, red: RedDeCasa? = null, porLaWifi: () -> Unit = {}) =
        ControladorNearby(app, { esteMovil }, busquedaMs, reintentoEmpezarMs = 100, crearRed = { red }, porLaWifi = porLaWifi)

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
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        // Tampoco hay wifi: no queda por dónde buscar, y cada camino dice qué le falta.
        assertEquals(EstadoNearby.Fallo(MotivoFallo.SIN_CAMINO, mapOf(Via.NEARBY to Camino(MotivoFallo.BLUETOOTH_APAGADO), Via.WIFI to Camino(MotivoFallo.SIN_WIFI))), fallo)
        assertEquals(Arreglo.ACTIVAR_BLUETOOTH, arreglo(fallo.caminos.getValue(Via.NEARBY)))
        assertEquals(Arreglo.WIFI, arreglo(fallo.caminos.getValue(Via.WIFI)))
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
        val bluetooth = fallo.caminos.getValue(Via.NEARBY)
        assertTrue(bluetooth.ubicacionApagada)
        assertEquals(Arreglo.UBICACION, arreglo(bluetooth))
        assertTrue(puedeSerUnMovilNuevo(fallo.motivo, Modo.SINCRONIZAR))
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
        assertEquals(Camino(MotivoFallo.NO_CONECTA, ConnectionsStatusCodes.STATUS_ENDPOINT_IO_ERROR), fallo.caminos[Via.NEARBY])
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
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        assertEquals(MotivoFallo.SIN_CAMINO, fallo.motivo)
        assertEquals(Camino(MotivoFallo.SIN_PERMISO, ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION), fallo.caminos[Via.NEARBY])
    }

    /** El 8 es un error interno de los servicios de Google: se repite solo y, si se pasa, no se nota nada. */
    @Test
    fun siGoogleFallaPorDentroSeReintentaSoloYSeEmpareja() {
        esteMovil.fallarAlAnunciar = CommonStatusCodes.INTERNAL_ERROR
        esteMovil.fallarAlBuscar = CommonStatusCodes.INTERNAL_ERROR
        esteMovil.vecesQueFalla = 2
        val nearby = controlador()
        nearby.empezar(Modo.EMPAREJAR)
        val resultadoPareja = otroMovilToca(ConexionNearby.servicio(app.packageName, emparejar = true), emparejar = true)
        hasta { nearby.estado.value is EstadoNearby.Codigo }
        nearby.responder(true)
        hasta { nearby.estado.value is EstadoNearby.Hecho }
        resultadoPareja()
        assertEquals(3, esteMovil.anuncios)
    }

    /** Basta con que un móvil busque y el otro se anuncie: si solo falla anunciarse, se empareja igual. */
    @Test
    fun siGoogleNoDejaAnunciarsePeroSiBuscarSeEmparejaIgual() {
        esteMovil.fallarAlAnunciar = CommonStatusCodes.INTERNAL_ERROR
        val nearby = controlador()
        nearby.empezar(Modo.EMPAREJAR)
        val resultadoPareja = otroMovilToca(ConexionNearby.servicio(app.packageName, emparejar = true), emparejar = true)
        hasta { nearby.estado.value is EstadoNearby.Codigo }
        nearby.responder(true)
        hasta { nearby.estado.value is EstadoNearby.Hecho }
        resultadoPareja()
    }

    @Test
    fun siGoogleSigueFallandoYNoHayWifiSeDiceConSuCodigo() {
        esteMovil.fallarAlAnunciar = CommonStatusCodes.INTERNAL_ERROR
        esteMovil.fallarAlBuscar = CommonStatusCodes.INTERNAL_ERROR
        val nearby = controlador()
        nearby.empezar(Modo.EMPAREJAR)
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        assertEquals(MotivoFallo.SIN_CAMINO, fallo.motivo)
        assertEquals(Camino(MotivoFallo.FALLO_GOOGLE, 8), fallo.caminos[Via.NEARBY])
        assertEquals(ConexionNearby.INTENTOS_EMPEZAR, esteMovil.anuncios)
        assertEquals(null, arreglo(fallo.caminos.getValue(Via.NEARBY)))
    }

    /** Con Google fallando pero en una wifi, se sigue buscando por ella y se dice qué le pasa al Bluetooth. */
    @Test
    fun siUnCaminoNoVaSeSigueBuscandoPorElOtro() {
        esteMovil.fallarAlAnunciar = CommonStatusCodes.INTERNAL_ERROR
        esteMovil.fallarAlBuscar = CommonStatusCodes.INTERNAL_ERROR
        val nearby = controlador(red = RedDeMentira().movil())
        nearby.empezar(Modo.EMPAREJAR)
        hasta { (nearby.estado.value as? EstadoNearby.Buscando)?.caminos?.get(Via.NEARBY)?.motivo == MotivoFallo.FALLO_GOOGLE }
        assertEquals(Camino(), (nearby.estado.value as EstadoNearby.Buscando).caminos[Via.WIFI])
        nearby.cancelar()
    }

    /** Sin el permiso del Bluetooth no se toca Nearby: se busca por la wifi. */
    @Test
    fun sinPermisoParaElBluetoothSeBuscaSoloPorLaWifi() {
        val nearby = controlador(busquedaMs = 1_000, red = RedDeMentira().movil())
        nearby.empezar(Modo.EMPAREJAR, setOf(Via.NEARBY))
        hasta { nearby.estado.value is EstadoNearby.Fallo }
        val fallo = nearby.estado.value as EstadoNearby.Fallo
        assertEquals(MotivoFallo.NO_ENCONTRADO, fallo.motivo)
        assertEquals(mapOf(Via.NEARBY to Camino(MotivoFallo.SIN_PERMISO), Via.WIFI to Camino(MotivoFallo.NO_ENCONTRADO)), fallo.caminos)
        assertEquals(0, esteMovil.anuncios)
    }

    /** Al sincronizar en casa, la automática de la wifi puede acabar antes: con eso basta, sin que el otro toque nada. */
    @Test
    fun alSincronizarBastaConLaAutomaticaDeLaWifi() {
        val nearby = controlador(red = RedDeMentira().movil(), porLaWifi = {
            thread {
                val (a, b) = CanalEnCola.par(1 shl 20)
                val hilo = thread { runCatching { pareja.sincronizador.sincronizar(b, Rol.RESPONDEDOR, Via.WIFI) } }
                app.sincronizador.sincronizar(a, Rol.INICIADOR, Via.WIFI)
                hilo.join()
            }
        })
        val clave = ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 7 }))
        app.sincronizador.emparejados.guardar(Emparejado(pareja.id, clave))
        pareja.emparejados.guardar(Emparejado(app.preferencias.origen, clave))
        pareja.insertar("plans", filaInventada(pareja, "plans", 1, 5_000, pareja.id))
        nearby.empezar(Modo.SINCRONIZAR)
        hasta { nearby.estado.value is EstadoNearby.Hecho }
        assertEquals(1, (nearby.estado.value as EstadoNearby.Hecho).recibidos)
        hasta { !nearby.ocupado }
    }

    /**
     * El caso del móvil roto: este móvil es nuevo, no tiene nada, y el de la pareja seguía emparejado con el viejo y es el
     * único con las claves. Google no funciona; por la wifi de casa se emparejan y llega todo.
     */
    @Test
    fun elMovilNuevoRecibeTodoDelOtroPorLaWifiAunqueFalleGoogle() {
        esteMovil.fallarAlAnunciar = CommonStatusCodes.INTERNAL_ERROR
        esteMovil.fallarAlBuscar = CommonStatusCodes.INTERNAL_ERROR
        bluetooth(encendido = false)
        val viejo = Movil("movil-roto")
        try {
            pareja.emparejados.guardar(Emparejado(viejo.id, ClaveEmparejamiento.deBase64(Base64.getEncoder().encodeToString(ByteArray(32) { 7 }))))
            // Un plan que puso el móvil viejo y una clave que importó él: solo quedan en el de la pareja.
            pareja.insertar("plans", filaInventada(pareja, "plans", 1, 5_000, viejo.id))
            pareja.insertar("plans", filaInventada(pareja, "plans", 2, 6_000, pareja.id))
            pareja.secretos.guardar("sesion.ibercaja", "sesion-inventada")

            val casa = RedDeMentira()
            val nearby = controlador(red = casa.movil())
            val conectado = CompletableDeferred<ConexionEstablecida>()
            val suya = ConexionPorWifi(casa.movil(), app.packageName, conectado, esperaSegundoMs = 300, propios = mutableSetOf())
            nearby.empezar(Modo.EMPAREJAR)
            suya.empezar()
            var resultado: Result<ResultadoSincronizacion>? = null
            val hilo = thread {
                resultado = runCatching {
                    while (!conectado.isCompleted) Thread.sleep(5)
                    val e = conectado.getCompleted()
                    pareja.sincronizador.emparejar(e.canal, e.rol) { true }
                    pareja.sincronizador.sincronizar(e.canal, e.rol, Via.WIFI)
                }
            }
            hasta { nearby.estado.value is EstadoNearby.Codigo }
            nearby.responder(true)
            hasta { nearby.estado.value is EstadoNearby.Hecho || nearby.estado.value is EstadoNearby.Fallo }
            assertEquals(2, (nearby.estado.value as EstadoNearby.Hecho).recibidos)
            hilo.join(10_000)
            resultado!!.getOrThrow()
            suya.terminar()

            assertEquals(pareja.id, app.sincronizador.emparejados.idOtro())
            assertEquals("sesion-inventada", app.secretos.leer("sesion.ibercaja"))
            assertEquals(app.preferencias.origen, pareja.emparejados.idOtro())
            // Y el móvil roto ya no vale: si alguien lo arreglara, el de la pareja no hablaría con él.
            assertEquals(null, pareja.emparejados.claveDe(viejo.id))
        } finally {
            viejo.cerrar()
        }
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
