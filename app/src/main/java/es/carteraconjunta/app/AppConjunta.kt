package es.carteraconjunta.app

import es.carteraconjunta.app.avisos.revisarAvisosInteligentes
import android.app.Application
import es.carteraconjunta.app.avisos.ProgramacionAvisos
import es.carteraconjunta.app.bancos.ProgramacionBancos
import es.carteraconjunta.app.cierres.RegistroCierres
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException

/**
 * Lo que comparte toda la app. Cada módulo (bancos, movimientos, cartera, sincronizacion) crea sus propios
 * repositorios con [servicio] desde su paquete, para no tener que tocar este archivo.
 */
open class AppConjunta : Application() {

    val preferencias by lazy { Preferencias(this) }
    val secretos by lazy { Secretos(AlmacenAndroid.crear(this, { preferencias.origen }, ::ahora)) { hoyMadrid() } }
    val db by lazy { BaseDatos.crear(this) }
    val personas by lazy { RepositorioPersonas(db, { preferencias.origen }, ::ahora) }

    /** Ajustes que viajan entre los dos móviles y no tienen tabla propia (tabla `shared_settings`). */
    val ajustesCompartidos by lazy { AjustesCompartidos(db, ambito, { preferencias.origen }, ::ahora) }

    /**
     * Trabajo que debe terminar aunque se cierre la pantalla que lo lanzó. Un fallo inesperado ahí (por ejemplo, una
     * clave dañada que llega del otro móvil) no cierra la app, pero queda el informe del último en este móvil, sin datos
     * de los movimientos ([RegistroCierres.guardarFallo]): Ajustes lo enseña junto al último cierre inesperado.
     */
    val ambito = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error -> RegistroCierres.guardarFallo(this@AppConjunta, error) },
    )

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

    /**
     * Tras leer bancos, importar un CSV o sincronizar: recategoriza y vuelve a deducir las compras de ETF, en ese
     * orden y de uno en uno. Lo llaman los módulos de bancos, cartera y sincronizacion.
     *
     * Son cálculos sobre todos los movimientos: van fuera del hilo de la pantalla aunque se llame desde ella. Y se apunta
     * antes de empezar ([Reparaciones.pedirRecalculo]): si Android cierra la app a medias (lo recibido del otro móvil
     * se aplica y el recálculo va detrás), el siguiente arranque lo termina y nada se queda sin categoría.
     *
     * Las peticiones seguidas se juntan ([Juntador]): una lectura de bancos que cambia tres cuentas, o varias
     * notificaciones de Trade Republic, hacen una sola pasada. Vuelve cuando ha terminado una pasada que empezó después
     * de pedirla, así que lo de antes de llamar ya está recalculado; la pasada sigue aunque quien llama se cancele.
     */
    suspend fun alCambiarMovimientos() {
        withContext(Dispatchers.IO) {
            Reparaciones.pedirRecalculo(this@AppConjunta)
            recalculo.pedir()
        }.await()
    }

    private val recalculo = Juntador(ambito, ESPERA_RECALCULO_MS) {
        withContext(Dispatchers.Default) {
            // Lo pedido hasta aquí queda hecho con esta pasada, que lee los datos de ahora.
            val pedidos = Reparaciones.pedidos(this@AppConjunta)
            Categorizacion.recalcular(this@AppConjunta)
            Inversiones.recalcular(this@AppConjunta)
            Reparaciones.recalculado(this@AppConjunta, pedidos)
            recalculos.incrementAndGet()
        }
        // Los avisos inteligentes, aparte: quien pidió el recálculo (la sincronización, la lectura de los bancos, una copia
        // restaurada) no espera a que se lean 24 meses de movimientos. Su propio juntador hace que ninguna se pierda (la
        // que llega durante una revisión tiene la suya después, que ve lo recalculado) y que no haya dos a la vez.
        revisionAvisos.pedir()
    }

    /** La revisión de los avisos inteligentes que pide cada recálculo ([alCambiarMovimientos]), sin esperarla. */
    private val revisionAvisos = Juntador(ambito, 0L) { revisarAvisosInteligentes() }

    /** Espera a la revisión de avisos inteligentes que empiece después de llamar. Solo para las pruebas. */
    internal suspend fun esperarRevisionDeAvisos() = revisionAvisos.pedir().await()

    /**
     * Si no hay ninguna pasada de [alCambiarMovimientos] ni revisión de avisos en marcha ni esperando: las pruebas esperan
     * a esto al acabar.
     */
    internal fun recalculosQuietos(): Boolean = recalculo.quieto() && revisionAvisos.quieto()

    /** Cuántas pasadas de [alCambiarMovimientos] se han hecho en este proceso; las pruebas lo miran. */
    internal val recalculos = AtomicInteger()

    /** Las reparaciones del arranque y el recálculo que pidan ([Reparaciones]); las pruebas pueden esperarlas. */
    internal var reparaciones: Job? = null
        private set

    override fun onCreate() {
        super.onCreate()
        // Lo primero: si algo cierra la app, queda el informe del último cierre (solo en este móvil).
        RegistroCierres.instalar(this)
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
        /** Lo que espera [alCambiarMovimientos] a juntar peticiones antes de recalcular. */
        const val ESPERA_RECALCULO_MS = 300L

        val MADRID: ZoneId = ZoneId.of("Europe/Madrid")
        fun hoyMadrid(): String = LocalDate.now(MADRID).toString()
        fun hoyMadridFecha(): LocalDate = LocalDate.now(MADRID)
    }
}

/**
 * Junta en una sola pasada de [trabajo] las peticiones que llegan seguidas: las de los [esperaMs] siguientes a la
 * primera y las que llegan mientras otra pasada está en curso (esas van en la siguiente, que empieza al acabar). Nunca
 * hay dos pasadas a la vez y ninguna petición se pierde: la que llega tarde para una pasada tiene la suya después.
 */
internal class Juntador(
    private val ambito: CoroutineScope,
    private val esperaMs: Long,
    private val trabajo: suspend () -> Unit,
) {
    private val candado = Any()

    /** La pasada que aún no ha empezado: la esperan todas las peticiones que llegan hasta que empiece. */
    private var siguiente: CompletableDeferred<Unit>? = null

    /** Si hay un bucle de pasadas en marcha (esperando o trabajando). */
    private var enMarcha = false

    /**
     * Pide una pasada. Lo devuelto se completa cuando termina la primera pasada que empieza después de pedirla, o con su
     * error si falla.
     */
    fun pedir(): Deferred<Unit> = synchronized(candado) {
        siguiente ?: CompletableDeferred<Unit>().also { nueva ->
            siguiente = nueva
            if (!enMarcha) {
                enMarcha = true
                ambito.launch { bucle() }
            }
        }
    }

    /** Si una pasada está trabajando ahora mismo. */
    private var trabajando = false

    /** Si no hay ninguna pasada trabajando ni pedida (el bucle puede estar aún en su última espera). */
    fun quieto(): Boolean = synchronized(candado) { siguiente == null && !trabajando }

    private suspend fun bucle() {
        try {
            while (true) {
                delay(esperaMs)
                val estas = synchronized(candado) {
                    val pedida = siguiente
                    siguiente = null
                    if (pedida == null) enMarcha = false
                    trabajando = pedida != null
                    pedida
                } ?: return
                try {
                    trabajo()
                    estas.complete(Unit)
                } catch (e: Throwable) {
                    // Lo recibe quien la pidió; la siguiente pasada se hace igual.
                    estas.completeExceptionally(e)
                    if (e is CancellationException) throw e
                } finally {
                    synchronized(candado) { trabajando = false }
                }
            }
        } catch (e: CancellationException) {
            // Solo si se cancela el ámbito entero: nadie se queda esperando una pasada que ya no llegará.
            synchronized(candado) {
                siguiente?.completeExceptionally(e)
                siguiente = null
                enMarcha = false
            }
            throw e
        }
    }
}
