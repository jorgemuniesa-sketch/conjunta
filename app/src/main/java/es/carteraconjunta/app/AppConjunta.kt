package es.carteraconjunta.app

import es.carteraconjunta.app.avisos.revisarAvisosInteligentes
import android.app.Application
import es.carteraconjunta.app.avisos.ProgramacionAvisos
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cartera.Inversiones
import es.carteraconjunta.app.cartera.ProgramacionCartera
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.app.datos.Preferencias
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.app.datos.RepositorioPersonas
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.movimientos.Categorizacion
import es.carteraconjunta.app.seguridad.AlmacenAndroid
import es.carteraconjunta.app.sincronizacion.ProgramacionSincronizacion
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.seguridad.PoliticaBloqueo
import es.carteraconjunta.core.seguridad.Secretos
import es.carteraconjunta.core.sincronizacion.RelojDeCambios
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Lo que comparte toda la app. Cada módulo (bancos, movimientos, cartera, sincronizacion) crea sus propios
 * repositorios con [servicio] desde su paquete, para no tener que tocar este archivo.
 */
class AppConjunta : Application() {

    val preferencias by lazy { Preferencias(this) }
    val secretos by lazy { Secretos(AlmacenAndroid.crear(this, { preferencias.origen }, ::ahora)) { hoyMadrid() } }
    val db by lazy { BaseDatos.crear(this) }
    val personas by lazy { RepositorioPersonas(db, { preferencias.origen }, ::ahora) }

    /** Ajustes que viajan entre los dos móviles y no tienen tabla propia (tabla `shared_settings`). */
    val ajustesCompartidos by lazy { AjustesCompartidos(db, ambito, { preferencias.origen }, ::ahora) }

    /**
     * Trabajo que debe terminar aunque se cierre la pantalla que lo lanzó. Un fallo inesperado ahí (por ejemplo, una
     * clave dañada que llega del otro móvil) no cierra la app: se descarta sin registrar nada de su contenido.
     */
    val ambito = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })

    /** Vive con el proceso: si Android lo cierra, la app vuelve a pedir huella o PIN. */
    val bloqueo = PoliticaBloqueo()

    private val servicios = ConcurrentHashMap<String, Any>()

    /** Un objeto por clave durante la vida del proceso. Ejemplo: `app.servicio("bancos.repo") { RepositorioBancos(app) }`. */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> servicio(clave: String, crear: () -> T): T = servicios.getOrPut(clave, crear) as T

    private val relojDeCambios by lazy {
        RelojDeCambios({ System.currentTimeMillis() }, preferencias.relojDeCambios) { preferencias.relojDeCambios = it }
    }

    /**
     * La hora con la que se sella cada cambio: la del móvil, pero sin repetirse ni retroceder aunque el reloj se
     * atrase, y nunca por debajo de lo último recibido del otro móvil (ver [RelojDeCambios]).
     */
    fun ahora(): Long = relojDeCambios.ahora()

    /** Ha llegado del otro móvil un cambio sellado en [actualizadoEn]. Lo llama el módulo de sincronización. */
    fun alRecibirCambios(actualizadoEn: Long) = relojDeCambios.visto(actualizadoEn)

    /** Los nombres se escriben en las preferencias (lectura inmediata) y en Room (viajan al otro móvil). */
    fun guardarNombre(persona: Persona, nombre: String) {
        preferencias.guardarNombre(persona, nombre)
        ambito.launch { personas.guardarNombre(persona, nombre) }
    }

    fun sembrarNombres() {
        if (!preferencias.configurada) return
        ambito.launch { personas.sembrarNombres(Persona.entries.associateWith(preferencias::nombre)) }
    }

    private val recalculando = Mutex()

    /**
     * Tras leer bancos, importar un CSV o sincronizar: recategoriza y vuelve a deducir las compras de ETF, en ese
     * orden y de uno en uno. Lo llaman los módulos de bancos, cartera y sincronizacion.
     *
     * Son cálculos sobre todos los movimientos: van fuera del hilo de la pantalla aunque se llame desde ella. Y se apunta
     * antes de empezar ([Reparaciones.pedirRecalculo]): si Android cierra la app a medias (lo recibido del otro móvil
     * se aplica y el recálculo va detrás), el siguiente arranque lo termina y nada se queda sin categoría.
     */
    suspend fun alCambiarMovimientos(): Unit = withContext(Dispatchers.Default) {
        Reparaciones.pedirRecalculo(this@AppConjunta)
        recalculando.withLock {
            // Lo pedido hasta aquí queda hecho con esta pasada, que lee los datos de ahora.
            val pedidos = Reparaciones.pedidos(this@AppConjunta)
            Categorizacion.recalcular(this@AppConjunta)
            Inversiones.recalcular(this@AppConjunta)
            Reparaciones.recalculado(this@AppConjunta, pedidos)
        }
        // Fuera del candado: solo lee y, si no ha llegado nada nuevo, vuelve enseguida.
        revisarAvisosInteligentes()
    }

    /** Las reparaciones del arranque y el recálculo que pidan ([Reparaciones]); las pruebas pueden esperarlas. */
    internal var reparaciones: Job? = null
        private set

    override fun onCreate() {
        super.onCreate()
        // Lo primero: si algo cierra la app, queda el informe del último cierre (solo en este móvil).
        es.carteraconjunta.app.cierres.RegistroCierres.instalar(this)
        sembrarNombres()
        reparaciones = ambito.launch {
            // También si quedó a medias un recálculo de antes (Android cerró la app): se termina ahora.
            if (Reparaciones.aplicar(this@AppConjunta, db, preferencias.origen, ahora())) alCambiarMovimientos()
        }
        ProgramacionBancos.programar(this)
        ProgramacionCartera.programar(this)
        ProgramacionSincronizacion.programar(this)
        ProgramacionAvisos.programar(this)
        es.carteraconjunta.app.escritorio.ProgramacionEscritorio.programar(this)
    }

    companion object {
        val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        fun hoyMadrid(): String = LocalDate.now(MADRID).toString()
        fun hoyMadridFecha(): LocalDate = LocalDate.now(MADRID)
    }
}
