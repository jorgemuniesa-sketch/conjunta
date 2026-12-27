package es.carteraconjunta.app.sincronizacion

import android.bluetooth.BluetoothManager
import android.content.Context
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.seguridad.SecretosIlegibles
import es.carteraconjunta.core.sincronizacion.ErrorSincronizacion
import es.carteraconjunta.core.sincronizacion.Limites
import es.carteraconjunta.core.sincronizacion.Rol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** Lo que se hace con los dos móviles delante. */
enum class Modo { EMPAREJAR, SINCRONIZAR }

/** Por qué no salió. La pantalla lo convierte en un texto y, si hay un ajuste que lo arregla, en un botón. */
enum class MotivoFallo {
    /** No se vio al otro móvil en todo el rato. */
    NO_ENCONTRADO,

    /** Se vio al otro móvil, pero la conexión por Bluetooth no llegó a hacerse. */
    NO_CONECTA,

    /** Nearby no pudo empezar por algo que esta app no conoce. */
    NEARBY,

    /** Los servicios de Google han fallado por dentro (8, 13…) o no contestan, también al repetirlo: no es un permiso ni un ajuste. */
    FALLO_GOOGLE,

    /** Este móvil no está en ninguna wifi (o tiene una VPN puesta): por ahí no se busca. */
    SIN_WIFI,

    /** Ni por Bluetooth ni por la wifi se puede buscar: cada camino dice qué le falta. */
    SIN_CAMINO,
    BLUETOOTH_APAGADO,

    /** El Bluetooth está encendido pero Nearby dice que no responde (8007). */
    BLUETOOTH_ERROR,
    UBICACION_APAGADA,
    SIN_PERMISO,

    /** Los servicios de Google Play faltan, están desactivados o piden actualizarse. */
    GOOGLE_PLAY,

    /** Otra app está usando la conexión con móviles cercanos (8050). */
    OTRA_APP,
    NO_COINCIDE, CANCELADO_OTRO, NO_EMPAREJADO, VERSION, OCUPADO, CONEXION,

    /** Nadie ha dicho en este móvil si el código coincidía. */
    SIN_RESPUESTA,

    /** Las claves guardadas en este móvil no se pueden abrir, así que tampoco guardar un emparejamiento. */
    CLAVES_ILEGIBLES,

    /** Lo que llega del otro móvil viene con horas de más de un día en el futuro: la hora de uno de los dos está mal. */
    RELOJ,
}

/**
 * Cómo está uno de los dos caminos por los que se busca al otro móvil. Sin [motivo], se está buscando por él; con uno, por
 * qué no se puede. [codigo]: el de Nearby (`ConnectionsStatusCodes`) cuando lo hay, para poder decir exactamente qué pasó.
 * [ubicacionApagada]: en algunos móviles sin ella no se encuentra al otro por Bluetooth, así que se avisa.
 */
data class Camino(val motivo: MotivoFallo? = null, val codigo: Int? = null, val ubicacionApagada: Boolean = false)

/** Lo que se ve en Ajustes > Sincronizar mientras se empareja o se sincroniza. */
sealed interface EstadoNearby {
    data object Inactivo : EstadoNearby

    /** Buscando por Bluetooth y por la wifi a la vez; [caminos] dice cómo va cada uno. */
    data class Buscando(val modo: Modo, val caminos: Map<Via, Camino> = emptyMap()) : EstadoNearby

    /** Ya se ve al otro móvil o ya hay conexión, y se está abriendo la sesión cifrada. */
    data object Conectando : EstadoNearby
    data class Codigo(val codigo: String) : EstadoNearby
    data object EsperandoAlOtro : EstadoNearby
    data object Sincronizando : EstadoNearby
    data class Hecho(val modo: Modo, val enviados: Int, val recibidos: Int) : EstadoNearby

    /** No ha salido. Si no se llegó a conectar, [caminos] dice qué pasó por cada uno. */
    data class Fallo(val motivo: MotivoFallo, val caminos: Map<Via, Camino> = emptyMap()) : EstadoNearby

    /** Si hay algo en marcha: ni en reposo ni con algo que leer. */
    val enCurso: Boolean get() = this !is Inactivo && this !is Hecho && this !is Fallo
}

/**
 * Emparejar y «Sincronizar ahora», con los dos móviles delante. Vive con el proceso (no con la pantalla) para que girar el
 * móvil no corte nada. Nunca deja nada encendido fuera de una búsqueda: al terminar, fallar o cancelar se para.
 *
 * Busca al otro móvil por Bluetooth y por la wifi de casa a la vez durante [busquedaMs], así que da igual cuál de los dos
 * toque antes el botón y da igual que uno de los caminos no vaya: basta con el otro. Al emparejar, los dos se buscan por la
 * wifi con [ConexionPorWifi] y [Encuentro] hace que acaben hablando por el mismo sitio. Al sincronizar, la wifi es la de
 * siempre, la automática ([porLaWifi]): ya se conocen, y si el otro acaba de abrir la app ni siquiera tiene que tocar nada.
 *
 * Si la conexión se corta antes de haber empezado a hablar, los dos vuelven a buscarse solos ([unaVez]).
 *
 * Si no sale, dice por qué con un [MotivoFallo] y cómo estaba cada [Camino].
 */
class ControladorNearby internal constructor(
    private val app: AppConjunta,
    private val crearCliente: () -> ConnectionsClient = { Nearby.getConnectionsClient(app) },
    private val busquedaMs: Long = BUSQUEDA_MS,
    private val reintentoEmpezarMs: Long = ConexionNearby.REINTENTO_EMPEZAR_MS,
    private val crearRed: () -> RedDeCasa? = { RedDeCasaNsd.actual(app) },
    private val porLaWifi: () -> Unit = { app.wifiAlAbrir.intentar(BUSQUEDA_MS) },
    private val hastaElCodigoMs: Long = HASTA_EL_CODIGO_MS,
    private val decisionMs: Long = DECISION_MS,
) {

    private val _estado = MutableStateFlow<EstadoNearby>(EstadoNearby.Inactivo)
    val estado: StateFlow<EstadoNearby> = _estado

    private val cliente by lazy { crearCliente() }

    private var trabajo: Job? = null

    @Volatile
    private var decision: CompletableDeferred<Boolean>? = null

    @Volatile
    private var encuentro: Encuentro? = null

    @Volatile
    private var cancelado = false

    /** Lo que guarda [estado], [intento] y [cancelado] de cambiar a la vez desde la pantalla y desde la búsqueda. */
    private val cerrojo = Any()

    /** Cómo está cada camino en la búsqueda en curso. */
    private var caminos: Map<Via, Camino> = emptyMap()

    /** Cuántas búsquedas se han empezado: una que ya no es la última no puede cambiar lo que se ve. */
    private var intento = 0

    val ocupado: Boolean get() = trabajo?.isActive == true && !cancelado

    /** Lo último que se empezó: emparejar o sincronizar. La pantalla enseña el progreso junto a su botón. */
    @Volatile
    var modo: Modo? = null
        private set

    /**
     * Empieza a buscar el otro móvil para [modo]. Si hay una búsqueda en marcha no hace nada; si se acaba de cancelar
     * una, esta espera a que la anterior termine de cerrarse y empieza después, sin que la persona note nada.
     *
     * [sinPermiso]: los caminos para los que Android no ha dado permiso; por ellos no se busca y se dice.
     */
    fun empezar(modo: Modo, sinPermiso: Set<Via> = emptySet()) {
        synchronized(cerrojo) {
            if (ocupado) return
            cancelado = false
            val este = ++intento
            this.modo = modo
            caminos = Via.entries.associateWith { Camino() }
            // Ya buscando desde el primer momento: la pantalla no parpadea entre el botón y el progreso.
            _estado.value = EstadoNearby.Buscando(modo, caminos)
            val anterior = trabajo
            trabajo = app.ambito.launch {
                anterior?.join()
                ejecutar(modo, sinPermiso, este)
            }
        }
    }

    /** La persona dice si el código de su pantalla coincide con el del otro móvil. */
    fun responder(coincide: Boolean) {
        decision?.complete(coincide)
    }

    fun cancelar() {
        synchronized(cerrojo) {
            cancelado = true
            _estado.value = EstadoNearby.Inactivo
        }
        // Si se estaba preguntando por el código, corta quien está hablando, después de decirle al otro móvil que no: si se
        // cortara aquí, allí parecería que se ha perdido la conexión.
        if (decision?.complete(false) != true) encuentro?.terminar()
        trabajo?.cancel()
    }

    /** Quita el aviso de "hecho" o del fallo. */
    fun aceptarAviso() {
        synchronized(cerrojo) {
            if (_estado.value is EstadoNearby.Hecho || _estado.value is EstadoNearby.Fallo) _estado.value = EstadoNearby.Inactivo
        }
    }

    /**
     * Lo que ve la pantalla, si [este] sigue siendo la búsqueda en curso y no se ha cancelado: una búsqueda cancelada
     * que aún está cerrando no puede volver a poner «Buscando» encima de lo que la persona ya ha decidido.
     */
    private fun poner(este: Int, estado: EstadoNearby, soloSi: (EstadoNearby) -> Boolean = { true }) {
        synchronized(cerrojo) {
            if (este == intento && !cancelado && soloSi(_estado.value)) _estado.value = estado
        }
    }

    /** Cambia cómo está el camino [via] y, si aún se está buscando, lo que se ve. */
    private fun cambiar(este: Int, via: Via, camino: Camino) {
        synchronized(cerrojo) {
            if (este != intento || cancelado) return
            caminos = caminos + (via to camino)
            (_estado.value as? EstadoNearby.Buscando)?.let { _estado.value = it.copy(caminos = caminos) }
        }
    }

    private suspend fun ejecutar(modo: Modo, sinPermiso: Set<Via>, este: Int) {
        try {
            if (!withContext(Dispatchers.IO) { clavesLegibles() }) {
                poner(este, EstadoNearby.Fallo(MotivoFallo.CLAVES_ILEGIBLES))
                return
            }
            val antes = app.sincronizador.ultima.value
            var espera = busquedaMs
            for (vez in 1..VECES) {
                if (!unaVez(modo, sinPermiso, este, antes, espera, ultima = vez == VECES)) return
                // El otro móvil también ha visto que se cortaba y vuelve a buscar: están juntos, así que se encuentran antes.
                volverABuscar(modo, este)
                delay(ENTRE_VECES_MS)
                espera = minOf(busquedaMs, OTRA_VEZ_MS)
            }
        } finally {
            // Pase lo que pase, la pantalla no se queda buscando ni pasando cambios sin nadie detrás.
            poner(este, EstadoNearby.Fallo(MotivoFallo.CONEXION)) { it.enCurso }
        }
    }

    /** Otra vez desde el principio, con los dos caminos por mirar. */
    private fun volverABuscar(modo: Modo, este: Int) = synchronized(cerrojo) {
        if (este == intento) caminos = Via.entries.associateWith { Camino() }
        poner(este, EstadoNearby.Buscando(modo, caminos))
    }

    /** Lo que se sabe de una conversación con el otro móvil, para decir por qué no ha acabado bien. */
    private class Charla {
        /** Ya se ha enseñado el código o el otro ha demostrado ser el emparejado: un corte desde aquí no se repite solo. */
        @Volatile
        var empezada = false

        /** Lo que ha dicho la persona del código; null si aún no se le ha preguntado o no ha contestado. */
        @Volatile
        var coincide: Boolean? = null

        /** Se le ha preguntado y no ha contestado a tiempo. */
        @Volatile
        var sinRespuesta = false

        /** Se ha llegado a sincronizar y el otro aún no ha demostrado ser el emparejado: si falla, hay que apuntarlo. */
        @Volatile
        var sinAutenticar = false
    }

    /**
     * Busca al otro móvil, como mucho [esperaMs], y habla con él. Devuelve si hay que volver a empezar: con un Bluetooth de
     * verdad es normal que la primera conexión se corte nada más hacerse, y si aún no se había pasado nada, se repite solo
     * (menos en la [ultima]). [antes]: la última sincronización al tocar el botón.
     */
    private suspend fun unaVez(
        modo: Modo,
        sinPermiso: Set<Via>,
        este: Int,
        antes: UltimaSincronizacion?,
        esperaMs: Long,
        ultima: Boolean,
    ): Boolean = coroutineScope {
        val sincronizador = app.sincronizador
        val encuentro = Encuentro(this)
        this@ControladorNearby.encuentro = encuentro
        val charla = Charla()
        var via = Via.NEARBY
        try {
            val conWifi = buscar(encuentro, modo, sinPermiso, este)
            // Al sincronizar en casa, la automática puede acabar antes que nadie: con eso basta.
            val sola = async { sincronizador.ultima.filterNotNull().first { conWifi && it !== antes && acaba(it) } }
            encuentro.yaEstan(quedaOtro = modo == Modo.SINCRONIZAR && conWifi)
            val hallado = withTimeoutOrNull(esperaMs) {
                select {
                    encuentro.elegida.onAwait { it }
                    sola.onAwait { it }
                }
            }
            when (hallado) {
                is UltimaSincronizacion -> poner(este, comoAcaba(modo, hallado))
                is Encontrado -> {
                    via = hallado.via
                    encuentro.quedarseCon(via)
                    poner(este, EstadoNearby.Conectando)
                    if (modo == Modo.EMPAREJAR) {
                        launch {
                            delay(hastaElCodigoMs)
                            if (!charla.empezada) hallado.conexion.canal.cerrar()
                        }
                    }
                    try {
                        withContext(Dispatchers.IO) { hablar(modo, hallado, este, charla) }
                    } catch (e: IOException) {
                        ensureActive()
                        // El otro puede haber cortado porque ya os habéis pasado todo por la wifi.
                        val yaEsta = if (conWifi && modo == Modo.SINCRONIZAR) withTimeoutOrNull(OTRA_VIA_MS) { sola.await() } else null
                        when {
                            yaEsta != null -> poner(este, comoAcaba(modo, yaEsta))
                            charla.empezada || ultima -> throw e
                            else -> return@coroutineScope true
                        }
                    }
                }
                else -> {
                    if (encuentro.seCorto && !ultima) return@coroutineScope true
                    val falloEnCasa = sincronizador.ultima.value?.takeIf { it !== antes && it.via == Via.WIFI && !it.ok }
                    poner(este, sinConexion(encuentro, falloEnCasa))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            poner(este, EstadoNearby.Fallo(if (charla.sinRespuesta) MotivoFallo.SIN_RESPUESTA else motivo(e, charla.coincide == false)))
            // Se apunta ahora, y no al fallar, porque mientras tanto podía haber ido bien por la wifi.
            if (charla.sinAutenticar && e !is SincronizacionOcupada) withContext(Dispatchers.IO) { sincronizador.anotarFallo(via, e) }
        } finally {
            decision = null
            if (this@ControladorNearby.encuentro === encuentro) this@ControladorNearby.encuentro = null
            encuentro.terminar()
            coroutineContext.cancelChildren()
        }
        false
    }

    /** Sin poder abrir el almacén no se podría guardar el emparejamiento, y el otro móvil ya lo habría dado por hecho. */
    private fun clavesLegibles(): Boolean = try {
        app.secretos.claves()
        true
    } catch (e: SecretosIlegibles) {
        false
    }

    /** Pone en marcha los dos caminos. Devuelve si se busca también por la wifi. */
    private fun buscar(encuentro: Encuentro, modo: Modo, sinPermiso: Set<Via>, este: Int): Boolean {
        // El mismo nombre por los dos sitios: de él sale quién manda (ver Encuentro).
        val id = ConexionPorWifi.idAleatorio()
        // Visto el otro móvil: lo que queda es conectar, y la pantalla lo dice.
        val alVerAlOtro = { poner(este, EstadoNearby.Conectando) { it is EstadoNearby.Buscando } }

        if (Via.NEARBY in sinPermiso) {
            cambiar(este, Via.NEARBY, Camino(MotivoFallo.SIN_PERMISO))
        } else if (!bluetoothEncendido()) {
            cambiar(este, Via.NEARBY, Camino(MotivoFallo.BLUETOOTH_APAGADO))
        } else {
            cambiar(este, Via.NEARBY, Camino(ubicacionApagada = !ubicacionEncendida()))
            // El servicio de este paquete: la versión de pruebas no ve a la de verdad (ver ConexionNearby.servicio).
            val servicio = ConexionNearby.servicio(app.packageName, emparejar = modo == Modo.EMPAREJAR)
            val conectado = CompletableDeferred<ConexionEstablecida>()
            encuentro.buscarPor(Via.NEARBY, ConexionNearby(cliente, servicio, conectado, id, reintentoEmpezarMs, alVerAlOtro), conectado) { e ->
                val codigo = (e as? ConexionNearby.NoEmpieza)?.codigo ?: (e as? FalloNearby)?.codigo
                cambiar(este, Via.NEARBY, Camino(motivoAlEmpezar(codigo), codigo))
            }
        }

        if (Via.WIFI in sinPermiso) {
            cambiar(este, Via.WIFI, Camino(MotivoFallo.SIN_PERMISO))
            return false
        }
        val red = crearRed()
        if (red == null) {
            cambiar(este, Via.WIFI, Camino(MotivoFallo.SIN_WIFI))
            return false
        }
        if (modo == Modo.SINCRONIZAR) {
            porLaWifi()
        } else {
            val conectado = CompletableDeferred<ConexionEstablecida>()
            encuentro.buscarPor(Via.WIFI, ConexionPorWifi(red, app.packageName, conectado, id, alVerAlOtro = alVerAlOtro), conectado) {
                // Solo puede fallar abrir el puerto: el móvil acaba de salir de la red.
                cambiar(este, Via.WIFI, Camino(MotivoFallo.SIN_WIFI))
            }
        }
        return true
    }

    /** Ya hay con quién hablar: el protocolo entero, por el camino elegido. Bloquea: desde un hilo de fondo. */
    private fun hablar(modo: Modo, hallado: Encontrado, este: Int, charla: Charla) {
        try {
            decirse(modo, hallado, este, charla)
        } catch (e: ErrorSincronizacion) {
            // Lo último que se le ha dicho al otro es por qué se corta: hay que dejar que le llegue.
            hallado.conexion.canal.esperarCierre(CIERRE_AL_FALLAR_MS)
            throw e
        }
    }

    private fun decirse(modo: Modo, hallado: Encontrado, este: Int, charla: Charla) {
        val sincronizador = app.sincronizador
        val c = hallado.conexion
        if (modo == Modo.EMPAREJAR) {
            sincronizador.emparejar(c.canal, c.rol) { codigo ->
                charla.empezada = true
                val d = CompletableDeferred<Boolean>()
                decision = d
                poner(este, EstadoNearby.Codigo(codigo.legible()))
                // Mientras una persona mira el código, el otro móvil puede tardar en confirmar.
                c.canal.esperaMs = decisionMs
                val dicho = runBlocking { withTimeoutOrNull(decisionMs) { d.await() } }
                charla.coincide = dicho
                charla.sinRespuesta = dicho == null
                if (dicho == true) poner(este, EstadoNearby.EsperandoAlOtro)
                dicho == true
            }
            // Si este móvil está recién estrenado, lo que manda es lo del otro.
            MovilNuevo.ceder(app)
            // Ya hay con quién hablar: queda programada la tarea automática de la wifi.
            ProgramacionSincronizacion.reprogramar(app)
        }
        // Justo después de emparejar, por el mismo canal: así llegan las claves de los bancos y de EODHD.
        poner(este, EstadoNearby.Sincronizando)
        // La primera vez viaja todo y el otro móvil puede tardar en guardarlo antes de contestar; si la conexión se corta,
        // se sabe al momento y no hace falta esperar tanto.
        c.canal.esperaMs = ESPERA_SINCRONIZAR_MS
        val maximo = if (hallado.via == Via.WIFI) Limites.MAXIMO_MENSAJE else ConexionNearby.MAXIMO_MENSAJE
        charla.sinAutenticar = true
        val r = sincronizador.sincronizar(
            c.canal, c.rol, hallado.via, maximo, esperaMs = OCUPADO_MS,
            alAutenticar = {
                charla.empezada = true
                charla.sinAutenticar = false
            },
            anotarSinAutenticar = false,
        )
        poner(este, EstadoNearby.Hecho(modo, r.enviados, r.recibidos))
        // El último mensaje lo envía el respondedor: no se corta hasta que el otro lo tenga y cierre.
        if (c.rol == Rol.RESPONDEDOR) c.canal.esperarCierre(CIERRE_MS)
    }

    /**
     * No ha habido conexión: porque no se podía buscar por ningún sitio, o porque el otro móvil no aparece o no conecta.
     * [falloEnCasa]: lo que ha apuntado la automática de la wifi al ver al otro móvil y no poder hablar con él.
     */
    private fun sinConexion(encuentro: Encuentro, falloEnCasa: UltimaSincronizacion?): EstadoNearby.Fallo {
        val como = synchronized(cerrojo) { caminos }
        fun seVioPor(via: Via) = encuentro.seVioPor(via) || (via == Via.WIFI && falloEnCasa != null)
        val motivo = when {
            Via.entries.any(::seVioPor) -> MotivoFallo.NO_CONECTA
            como.values.all { it.motivo != null } -> MotivoFallo.SIN_CAMINO
            else -> MotivoFallo.NO_ENCONTRADO
        }
        return EstadoNearby.Fallo(
            motivo,
            como.mapValues { (via, camino) ->
                when {
                    camino.motivo != null -> camino
                    seVioPor(via) -> Camino(MotivoFallo.NO_CONECTA, encuentro.ultimoCodigo.takeIf { via == Via.NEARBY }, camino.ubicacionApagada)
                    else -> Camino(MotivoFallo.NO_ENCONTRADO, ubicacionApagada = via == Via.NEARBY && !ubicacionEncendida())
                }
            },
        )
    }

    /** Si la automática de la wifi ha dado ya la respuesta: ha ido bien, o ha fallado por algo que no se arregla solo. */
    private fun acaba(u: UltimaSincronizacion) = u.via == Via.WIFI && (u.ok || u.motivo == MotivoFallo.VERSION || u.motivo == MotivoFallo.RELOJ)

    private fun comoAcaba(modo: Modo, u: UltimaSincronizacion): EstadoNearby =
        if (u.ok) EstadoNearby.Hecho(modo, u.enviados, u.recibidos) else EstadoNearby.Fallo(u.motivo ?: MotivoFallo.CONEXION)

    /** Si el Bluetooth del móvil está encendido. Sin poder saberlo (sin Bluetooth en el móvil), se intenta igual. */
    private fun bluetoothEncendido(): Boolean = try {
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled ?: true
    } catch (e: SecurityException) {
        true
    }

    /** Si la ubicación del móvil está encendida. Sin poder saberlo, se da por encendida (no se sugiere nada). */
    private fun ubicacionEncendida(): Boolean = try {
        (app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.let(LocationManagerCompat::isLocationEnabled) ?: true
    } catch (e: RuntimeException) {
        true
    }

    companion object {
        /**
         * Por qué Nearby no pudo empezar, según su código de estado (`ConnectionsStatusCodes` y, para los servicios de
         * Google Play, `CommonStatusCodes`): un permiso que falta, la ubicación apagada (algunos móviles la piden para
         * buscar por Bluetooth), el Bluetooth que no responde, otra app usándolo o algo distinto.
         */
        fun motivoAlEmpezar(codigo: Int?): MotivoFallo = when (codigo) {
            ConnectionsStatusCodes.MISSING_SETTING_LOCATION_MUST_BE_ON -> MotivoFallo.UBICACION_APAGADA
            ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR -> MotivoFallo.BLUETOOTH_ERROR
            ConnectionsStatusCodes.MISSING_PERMISSION_NEARBY_WIFI_DEVICES,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_ADMIN,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_WIFI_STATE,
            ConnectionsStatusCodes.MISSING_PERMISSION_CHANGE_WIFI_STATE,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION,
            ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_FINE_LOCATION,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_SCAN,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_ADVERTISE,
            ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH_CONNECT,
            -> MotivoFallo.SIN_PERMISO
            ConnectionsStatusCodes.API_CONNECTION_FAILED_ALREADY_IN_USE -> MotivoFallo.OTRA_APP
            SERVICIOS_FALTAN,
            CommonStatusCodes.SERVICE_VERSION_UPDATE_REQUIRED,
            CommonStatusCodes.SERVICE_DISABLED,
            SERVICIOS_NO_VALIDOS,
            CommonStatusCodes.API_NOT_CONNECTED,
            SERVICIOS_ACTUALIZANDOSE,
            -> MotivoFallo.GOOGLE_PLAY
            // Sin código es que no han contestado.
            null, in ConexionNearby.DE_GOOGLE -> MotivoFallo.FALLO_GOOGLE
            else -> MotivoFallo.NEARBY
        }

        // Los de `ConnectionResult` que también llegan como estado de una tarea cuando faltan los servicios de Google.
        private const val SERVICIOS_FALTAN = 1
        private const val SERVICIOS_NO_VALIDOS = 9
        private const val SERVICIOS_ACTUALIZANDOSE = 18

        /** Cuánto se busca al otro móvil antes de rendirse: da tiempo a que el otro toque el botón un rato después. */
        const val BUSQUEDA_MS = 90_000L

        /** Cuántas veces se busca si la conexión se corta nada más hacerse, lo que duran las siguientes y la pausa entre ellas. */
        const val VECES = 3
        const val OTRA_VEZ_MS = 45_000L
        const val ENTRE_VECES_MS = 1_000L

        /** Lo más que se tarda en tener el código una vez conectados. Si no llega, al otro lado no hay nadie que siga. */
        const val HASTA_EL_CODIGO_MS = 20_000L

        /** Cuánto se espera a que las personas comparen el código. */
        const val DECISION_MS = 120_000L

        /** Lo más que se espera cada mensaje de la sincronización (si la conexión se corta, se sabe antes). */
        const val ESPERA_SINCRONIZAR_MS = 120_000L

        /** Si la sincronización automática está en marcha, cuánto se espera a que termine. */
        const val OCUPADO_MS = 60_000L

        /** Si se corta el Bluetooth al sincronizar, cuánto se espera a ver si es porque ya se ha hecho por la wifi. */
        const val OTRA_VIA_MS = 4_000L

        /** Cuánto espera el respondedor a que el otro cierre tras el último mensaje. */
        const val CIERRE_MS = 5_000L

        /** Y cuánto se espera a que le llegue por qué se corta. */
        const val CIERRE_AL_FALLAR_MS = 2_000L

        fun motivo(e: Throwable, dijoQueNo: Boolean): MotivoFallo = when (e) {
            is ErrorSincronizacion.Cancelado -> if (dijoQueNo) MotivoFallo.NO_COINCIDE else MotivoFallo.CANCELADO_OTRO
            is ErrorSincronizacion.OtroMovilDesconocido, is ErrorSincronizacion.AutenticacionFallida -> MotivoFallo.NO_EMPAREJADO
            is ErrorSincronizacion.VersionDistinta, is EsquemaDistinto -> MotivoFallo.VERSION
            is ErrorSincronizacion.RelojMalPuesto -> MotivoFallo.RELOJ
            is SincronizacionOcupada -> MotivoFallo.OCUPADO
            is IOException -> if (dijoQueNo) MotivoFallo.NO_COINCIDE else MotivoFallo.CONEXION
            else -> MotivoFallo.CONEXION
        }
    }
}

val AppConjunta.nearby: ControladorNearby
    get() = servicio("sincronizacion.nearby") { ControladorNearby(this) }
