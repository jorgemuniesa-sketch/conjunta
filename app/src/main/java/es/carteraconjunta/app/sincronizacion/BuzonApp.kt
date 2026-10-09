package es.carteraconjunta.app.sincronizacion

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.AjustesCompartidos
import es.carteraconjunta.core.sincronizacion.ClienteBuzon
import es.carteraconjunta.core.sincronizacion.DireccionBuzon
import es.carteraconjunta.core.sincronizacion.DireccionLeida
import es.carteraconjunta.core.sincronizacion.ErrorBuzon
import es.carteraconjunta.core.sincronizacion.PruebaBuzon
import es.carteraconjunta.core.sincronizacion.ResultadoBuzon
import es.carteraconjunta.core.sincronizacion.TransporteBuzon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/*
 * Buzón cifrado en la app: a qué servicio se va, por dónde se llega a él y cuándo se hace una pasada. Lo que cifra y
 * decide está en core (`Buzon`); el servicio, en la carpeta `buzon/` del repositorio. Reglas en docs/PLAN.md, «Buzón
 * cifrado».
 */

/**
 * Dirección de fábrica del servicio del buzón: la que se usa mientras nadie haya puesto otra en la app. Vacía, la app
 * no trae ninguna y el buzón se activa poniendo la dirección en Ajustes > Sincronizar.
 */
internal const val URL_BUZON = ""

/**
 * Id del ajuste compartido (tabla `shared_settings`) con la dirección del buzón. Viaja solo al otro móvil con
 * cualquier sincronización, así que basta con ponerla en uno de los dos.
 */
const val AJUSTE_DIRECCION_BUZON = "buzon.url"

/** Clave del [BuzonApp] de la app entre los servicios de [AppConjunta]: las pruebas ponen el suyo antes de usarlo. */
internal const val SERVICIO_BUZON = "sincronizacion.buzon"

/**
 * El buzón cifrado de esta app. La dirección del servicio está en los ajustes compartidos ([AJUSTE_DIRECCION_BUZON]):
 * se pone en Ajustes en cualquiera de los dos móviles y llega sola al otro. [direccion] la sigue al momento, se cambie
 * aquí o llegue del otro móvil, y cada pasada va al servicio de la dirección de ese momento.
 *
 * [crearTransporte] da cómo se llega a un servicio por su dirección (en el móvil, HTTPS; en las pruebas, memoria) y
 * [sincronizador] hace las pasadas. Los ajustes se leen en [ambito].
 */
class BuzonApp(
    private val ajustes: AjustesCompartidos,
    private val sincronizador: () -> Sincronizador,
    private val crearTransporte: (String) -> TransporteBuzon,
    private val ambito: CoroutineScope,
    private val deFabrica: String = URL_BUZON,
) {
    /** El servicio en uso: su dirección y cómo se llega a él. */
    private class Conexion(val direccion: String, val transporte: TransporteBuzon)

    @Volatile
    private var conexion: Conexion? = null
    private val _direccion = MutableStateFlow<String?>(null)
    private val _leida = MutableStateFlow(false)
    private val cambiosSinSubir = AtomicBoolean(false)

    /** La dirección del servicio que usa este móvil (limpia, con `https://`), o null si no hay buzón. */
    val direccion: StateFlow<String?> = _direccion.asStateFlow()

    /** Si ya se ha leído la dirección guardada. Hasta entonces, que [direccion] sea null no dice nada. */
    val leida: StateFlow<Boolean> = _leida.asStateFlow()

    /**
     * Si este móvil tiene buzón al que ir. Si la dirección aún no se ha leído, espera un momento a leerla (bloquea):
     * desde un hilo de fondo. Para la pantalla, [direccion].
     */
    val configurado: Boolean
        get() {
            esperarLectura()
            return conexion != null
        }

    init {
        ambito.launch { ajustes.valor(AJUSTE_DIRECCION_BUZON).collect(::aplicar) }
    }

    /** Ha cambiado alguna tabla de las que viajan: la pasada que esté en marcha no lo lleva en su bloque. */
    fun anotarCambio() = cambiosSinSubir.set(true)

    /**
     * Una pasada por el buzón (ver [Sincronizador.porBuzon]), al servicio de la dirección de ahora. Bloquea: se llama
     * desde un hilo de fondo. Devuelve null si no hay buzón o si el móvil no está emparejado. Si hay otra sincronización
     * en marcha, la espera [esperaMs] y después lanza [SincronizacionOcupada].
     *
     * Si mientras dura cambia algo en este móvil, hace otra a continuación (una sola) para que ese cambio no espere a
     * la siguiente: casi siempre es una pregunta al servicio que contesta «sin cambios».
     */
    fun pasada(esperaMs: Long = 0): ResultadoBuzon? {
        esperarLectura()
        val actual = conexion ?: return null
        cambiosSinSubir.set(false)
        val resultado = sincronizador().porBuzon(actual.transporte, esperaMs) ?: return null
        if (cambiosSinSubir.getAndSet(false) && conexion === actual) {
            try {
                sincronizador().porBuzon(actual.transporte)
            } catch (e: Exception) {
                // La primera fue bien; lo de esta queda en el estado del buzón y lo recoge la pasada siguiente.
            }
        }
        return resultado
    }

    /**
     * Pregunta al servicio de [direccion] (ya limpia, ver [DireccionBuzon]) si es un buzón de esta app, sin guardarla
     * ni enseñarle nada del buzón propio. Bloquea (sale a internet): desde un hilo de fondo. Nunca lanza.
     */
    fun probar(direccion: String): PruebaBuzon = try {
        crearTransporte(direccion).probar()
    } catch (e: IllegalArgumentException) {
        PruebaBuzon.NoEsElBuzon(0)
    }

    /**
     * Pone [nueva] (ya limpia) como dirección del buzón de los dos móviles; con null, quita el buzón. Se guarda en los
     * ajustes compartidos y llega al otro móvil con la siguiente sincronización.
     *
     * Si había otra dirección, antes de dejarla se hace una última pasada por ese servicio: así el otro móvil, que aún
     * mira ahí, recibe la dirección nueva (o que ya no hay buzón) y se cambia solo. Después, con la nueva, una pasada:
     * el servicio nuevo empieza vacío y el bloque de este móvil ya queda en él. Ninguna de las dos lanza: lo que pase
     * queda en el estado del buzón.
     */
    suspend fun cambiar(nueva: String?) {
        require(nueva == null || direccionEnUso(nueva, "") == nueva) { "La dirección del buzón tiene que ir limpia" }
        withTimeoutOrNull(ESPERA_LECTURA_MS) { _leida.first { it } }
        val anterior = conexion
        val guardada = when {
            nueva != null -> nueva
            direccionEnUso(null, deFabrica) != null -> SIN_BUZON
            else -> null
        }
        if (guardada == null) ajustes.quitar(AJUSTE_DIRECCION_BUZON) else ajustes.guardar(AJUSTE_DIRECCION_BUZON, guardada)
        ajustes.asentar()
        // La lectura de los ajustes cambia de servicio en otro hilo: se espera a que ya esté en el nuevo.
        withTimeoutOrNull(ESPERA_LECTURA_MS) { _direccion.first { it == nueva } }
        withContext(Dispatchers.IO) {
            if (anterior != null && anterior.direccion != nueva) {
                try {
                    sincronizador().porBuzon(anterior.transporte, ESPERA_OCUPADO_MS, despedida = true)
                } catch (e: Exception) {
                    // El servicio anterior puede no estar ya: la dirección llegará al otro móvil estando juntos o en casa.
                }
            }
            if (nueva != null) {
                try {
                    pasada(ESPERA_OCUPADO_MS)
                } catch (e: Exception) {
                    // Queda en el estado del buzón, que es lo que enseña Ajustes.
                }
            }
        }
    }

    @Synchronized
    private fun aplicar(guardada: String?) {
        val nueva = direccionEnUso(guardada, deFabrica)
        if (nueva != conexion?.direccion) {
            conexion = nueva?.let { Conexion(it, crearTransporte(it)) }
            // Lo que se sabía de las pasadas era del servicio anterior. Al leer la dirección al arrancar no hay anterior.
            if (_leida.value) sincronizador().olvidarBuzon()
            _direccion.value = nueva
        }
        _leida.value = true
    }

    /** Espera, como mucho [ESPERA_LECTURA_MS], a haber leído la dirección guardada. Bloquea. */
    private fun esperarLectura() {
        if (_leida.value) return
        runBlocking { withTimeoutOrNull(ESPERA_LECTURA_MS) { _leida.first { it } } }
    }

    companion object {
        /** Lo guardado cuando se quita el buzón y la app trae una dirección de fábrica: «sin buzón», aun así. */
        const val SIN_BUZON = ""

        /** Lo más que se espera a leer la dirección guardada (Room, al arrancar): unos milisegundos de verdad. */
        const val ESPERA_LECTURA_MS = 5_000L

        /** Si hay otra sincronización en marcha, cuánto se espera a que termine antes de pasar por el buzón. */
        const val ESPERA_OCUPADO_MS = 30_000L

        /**
         * La dirección que se usa según lo [guardada] en los ajustes compartidos: sin nada guardado, la de fábrica;
         * con [SIN_BUZON], ninguna; con una dirección, esa, limpia. Lo que no es una dirección válida no se usa: el
         * token no se manda a cualquier sitio.
         */
        fun direccionEnUso(guardada: String?, deFabrica: String): String? = when (guardada) {
            null -> limpia(deFabrica)
            SIN_BUZON -> null
            else -> limpia(guardada)
        }

        private fun limpia(texto: String): String? = (DireccionBuzon.leer(texto) as? DireccionLeida.Valida)?.url
    }
}

val AppConjunta.buzon: BuzonApp
    get() = servicio(SERVICIO_BUZON) {
        // Un cliente HTTP para todos los servicios: cambiar de dirección no abre otro.
        val http = ClienteBuzon.httpPorDefecto()
        BuzonApp(ajustesCompartidos, { sincronizador }, { ClienteBuzon(http, it) }, ambito)
    }

/**
 * Una pasada por el buzón en segundo plano, cuando hay conexión: la que se pide tras un cambio (o al abrir la app sin
 * conexión) y la periódica, cada [PERIODO_MIN] minutos.
 */
class TrabajoBuzon(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AppConjunta
        if (!app.preferencias.configurada) return Result.success()
        if (!withContext(Dispatchers.IO) { app.emparejado() && app.buzon.configurado }) {
            // Sin emparejar o sin dirección del buzón no hay nada que mirar: la pasada periódica (de antes de
            // desemparejar o de quitar la dirección, o de una versión anterior de la app) se retira sola.
            retirarPeriodica(app)
            return Result.success()
        }
        return try {
            withContext(Dispatchers.IO) { app.buzon.pasada(BuzonApp.ESPERA_OCUPADO_MS) }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErrorBuzon.Red) {
            // Se cortó la conexión a medias: se reintenta con espera creciente, unas pocas veces.
            if (runAttemptCount < MAX_INTENTOS) Result.retry() else Result.success()
        } catch (e: SincronizacionOcupada) {
            // Hay una sincronización directa larga en marcha: después de ella puede haber algo que subir.
            if (runAttemptCount < MAX_INTENTOS) Result.retry() else Result.success()
        } catch (e: Exception) {
            // Queda anotado en `sync_runs` y en Ajustes. No se reintenta en bucle: toca en la siguiente pasada.
            Result.success()
        }
    }

    companion object {
        const val UNA = "sincronizacion.buzon"

        /**
         * La pasada periódica. Su nombre lleva el periodo: la de las versiones anteriores (cada 6 horas) se llamaba
         * de otra forma ([ANTIGUAS]) y se retira, porque una tarea periódica ya programada no cambia de periodo.
         */
        const val PERIODICA = "sincronizacion.buzon.cada-15-min"
        internal val ANTIGUAS = listOf("sincronizacion.buzon.periodica")

        /**
         * Cada cuánto se mira el buzón sin abrir la app: lo mínimo que admite Android. Son unas 200 peticiones al día
         * entre los dos móviles, de las 100.000 del plan gratuito de Cloudflare; cada una es una pregunta de unos
         * cientos de bytes que casi siempre contesta «sin cambios». Con el móvil en reposo Android las junta y las
         * espacia, y con la batería baja no se hacen: el gasto real es menor.
         */
        const val PERIODO_MIN = 15L
        const val MAX_INTENTOS = 4

        /** Espera tras el último cambio antes de subirlo: los cambios llegan a rachas (una lectura de bancos entera). */
        const val ESPERA_TRAS_CAMBIOS_S = 20L

        private val conRed = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /**
         * Pide una pasada dentro de [retrasoSegundos]. Si ya hay una pedida o en marcha no se pide otra: la que
         * espera leerá los datos cuando le toque, y la que está en marcha repite si algo cambia mientras dura
         * ([BuzonApp.pasada]). Nunca se cancela una pasada a medias.
         */
        fun pedir(context: Context, retrasoSegundos: Long = 0) {
            val pedido = OneTimeWorkRequestBuilder<TrabajoBuzon>()
                .setConstraints(conRed)
                .setInitialDelay(retrasoSegundos, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNA, ExistingWorkPolicy.KEEP, pedido)
        }

        /**
         * Una pasada cada [PERIODO_MIN] minutos aunque no se abra la app ni cambie nada en este móvil, con conexión y
         * sin la batería baja. Si ya está programada no se toca: no se aplaza la que esté a punto de ejecutarse.
         */
        fun programarPeriodica(context: Context) {
            val restricciones = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()
            val pedido = PeriodicWorkRequestBuilder<TrabajoBuzon>(PERIODO_MIN, TimeUnit.MINUTES).setConstraints(restricciones).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODICA, ExistingPeriodicWorkPolicy.KEEP, pedido)
        }

        /** Retira las pasadas periódicas, la de ahora y las de versiones anteriores. */
        fun retirarPeriodica(context: Context) {
            if (!WorkManager.isInitialized()) return
            val trabajos = WorkManager.getInstance(context)
            (ANTIGUAS + PERIODICA).forEach(trabajos::cancelUniqueWork)
        }

        /** Retira todas las pasadas programadas: al quitar la dirección del buzón. */
        fun retirar(context: Context) {
            retirarPeriodica(context)
            if (WorkManager.isInitialized()) WorkManager.getInstance(context).cancelUniqueWork(UNA)
        }

        /**
         * Pide una pasada poco después de cada cambio en las tablas que viajan. Vive con el proceso. Cada cambio
         * nuevo reinicia la espera, para no pedir una pasada por cada fila que se escribe.
         *
         * Solo cuentan los cambios, no el arranque: si arrancar el proceso pidiera una pasada, la propia pasada, que
         * arranca el proceso cuando Android lo ha cerrado, se pediría a sí misma sin parar. Y solo con el móvil
         * emparejado y con buzón: si no, sigue vigilando (por si vuelven) pero no pide nada.
         */
        fun vigilarCambios(app: AppConjunta) {
            app.ambito.launch {
                app.db.invalidationTracker
                    .createFlow(*TABLAS_SINCRONIZADAS.toTypedArray(), emitInitialState = false)
                    .collectLatest {
                        app.buzon.anotarCambio()
                        delay(ESPERA_AGRUPAR_MS)
                        if (app.emparejado() && app.buzon.configurado) pedir(app, ESPERA_TRAS_CAMBIOS_S)
                    }
            }
        }

        private const val ESPERA_AGRUPAR_MS = 3_000L
    }
}
