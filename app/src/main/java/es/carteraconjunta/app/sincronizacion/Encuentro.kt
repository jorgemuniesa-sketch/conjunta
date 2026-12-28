package es.carteraconjunta.app.sincronizacion

import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** La conexión con la que se queda un [Encuentro] y por dónde va. */
internal class Encontrado(val via: Via, val conexion: ConexionEstablecida)

/**
 * Buscar al otro móvil por Bluetooth y por la wifi de casa a la vez, y quedarse con un solo camino: el mismo en los dos.
 *
 * Por los dos sitios cada móvil se presenta con el mismo nombre al azar, y manda el de nombre menor: es el iniciador por
 * cualquiera de ellos y, en el protocolo, quien habla primero. Él se queda con la primera conexión que se haga y corta la
 * otra; el que responde no elige: espera a que le hablen por alguna, y esa es. Así nunca queda cada uno hablando por un
 * sitio distinto, sin tener que ponerse de acuerdo antes.
 *
 * Lo que se decide aquí es solo por dónde se habla. Quién está al otro lado lo dice después el protocolo: el código de 6
 * cifras al emparejar y la clave de emparejamiento al sincronizar.
 */
internal class Encuentro(private val ambito: CoroutineScope) {
    private val busquedas = ConcurrentHashMap<Via, BusquedaDeMovil>()
    private val caminos = ArrayList<Job>()

    /** La conexión elegida, o null si ya no queda ningún camino por el que esperar. */
    val elegida = CompletableDeferred<Encontrado?>()

    /** Si llegó a haber conexión y se cortó antes de que el otro móvil dijera nada: vale la pena volver a empezar. */
    @Volatile
    var seCorto = false
        private set

    /** Si se ha llegado a ver al otro móvil por algún sitio, aunque no se haya podido conectar. */
    val seVioAlOtro: Boolean get() = busquedas.values.any { it.seVioAlOtro }

    fun seVioPor(via: Via): Boolean = busquedas[via]?.seVioAlOtro == true

    /** El último código de Nearby de algo que falló, si lo hubo. */
    val ultimoCodigo: Int? get() = busquedas[Via.NEARBY]?.ultimoCodigo

    /** Añade un camino, que empieza ya. Si no se puede ir por ahí, [alNoPoder] dice por qué y se sigue con los demás. */
    fun buscarPor(via: Via, busqueda: BusquedaDeMovil, conectado: CompletableDeferred<ConexionEstablecida>, alNoPoder: (Exception) -> Unit) {
        busquedas[via] = busqueda
        caminos += ambito.launch {
            try {
                // Nearby puede tardar minutos en contestar: al dejar de buscar no se espera a que lo haga.
                runInterruptible(Dispatchers.IO) { busqueda.empezar() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Pase lo que pase por aquí (un permiso, los servicios de Google), el otro camino sigue.
                if (!elegida.isCompleted) alNoPoder(e)
                return@launch
            }
            val c = conectado.await()
            busqueda.dejarDeBuscar()
            if (c.rol == Rol.INICIADOR) {
                elegida.complete(Encontrado(via, c))
            } else {
                try {
                    // Quien manda puede tardar en hablar si justo está acabando otra sincronización.
                    c.canal.esperaMs = PRIMER_MENSAJE_MS
                    val primero = withContext(Dispatchers.IO) { c.canal.recibir() }
                    c.canal.esperaMs = ConexionNearby.ESPERA_MS
                    elegida.complete(Encontrado(via, ConexionEstablecida(CanalYaEmpezado(primero, c.canal), c.rol)))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // El otro se ha quedado con el otro camino, y entonces habla enseguida por él; o se ha cortado, y entonces
                    // él también vuelve a empezar y por aquí ya no hay a quién esperar.
                    delay(GRACIA_MS)
                    seCorto = true
                    elegida.complete(null)
                }
            }
        }
    }

    /** Ya están puestos todos los caminos: si se acaban todos sin conexión, no se espera más. */
    fun yaEstan(quedaOtro: Boolean = false) {
        if (quedaOtro) return
        val puestos = caminos.toList()
        ambito.launch {
            puestos.forEach { it.join() }
            elegida.complete(null)
        }
    }

    /** Deja de buscar por todos los sitios menos por [via], el elegido. */
    fun quedarseCon(via: Via) {
        for ((otra, busqueda) in busquedas) if (otra != via) busqueda.terminar()
    }

    /** Corta y cierra todo. */
    fun terminar() {
        busquedas.values.forEach { it.terminar() }
    }

    /** Un canal del que ya se ha leído el primer mensaje, para saber que era el bueno: se devuelve al recibir. */
    private class CanalYaEmpezado(primero: ByteArray, private val canal: CanalDeMovil) : CanalDeMovil by canal {
        private var pendiente: ByteArray? = primero

        override fun recibir(): ByteArray = pendiente?.also { pendiente = null } ?: canal.recibir()
    }

    private companion object {
        const val PRIMER_MENSAJE_MS = 90_000L

        /** Lo que se espera a que el otro hable por el camino con el que se haya quedado cuando se corta uno. */
        const val GRACIA_MS = 3_000L
    }
}
