package es.carteraconjunta.app.ui.inicio

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.WorkInfo
import androidx.work.WorkManager
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.bancos.TrabajoBancos
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.app.cartera.PasadaPrecios
import es.carteraconjunta.app.cartera.ProgramacionCartera
import es.carteraconjunta.app.cartera.Tareas
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/*
 * Lo que hace en la app cada parte de «tirar para actualizar». No inventa lecturas nuevas: usa las mismas que el botón
 * «Actualizar» de las cuentas y la app al abrirse, que ya saben no duplicarse.
 */

/** El actualizador de Inicio de este proceso. Una prueba puede poner el suyo antes con la misma clave. */
val AppConjunta.actualizadorInicio: ActualizadorInicio
    get() = servicio(CLAVE_ACTUALIZADOR) {
        val partes = PartesDeActualizar(this)
        ActualizadorInicio(partes::hayRed, partes::leerBancos, partes::leerPrecios)
    }

const val CLAVE_ACTUALIZADOR = "inicio.actualizador"

/**
 * true mientras la lectura de bancos «con la persona delante» está corriendo: la que lanza la app al abrirse, el botón
 * «Actualizar» o tirar de Inicio.
 */
fun lecturaDeBancosEnMarcha(app: AppConjunta): Flow<Boolean> {
    val trabajos = gestor(app) ?: return flowOf(false)
    return trabajos.getWorkInfosForUniqueWorkFlow(TrabajoBancos.AHORA).map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
}

/** null en las pruebas con Robolectric que no inicializan WorkManager. */
private fun gestor(app: AppConjunta): WorkManager? = try {
    WorkManager.getInstance(app)
} catch (e: IllegalStateException) {
    null
}

/**
 * Las dos partes de una actualización, con lo que hay en la app. Las esperas son lo que se aguanta con la pantalla
 * delante; una prueba las acorta.
 */
internal class PartesDeActualizar(
    private val app: AppConjunta,
    /** Lo que se espera a los bancos; una lectura normal son unos segundos. */
    private val esperaBancosMs: Long = 45_000L,
    private val esperaPreciosMs: Long = 20_000L,
    /** Lo que tarda WorkManager, como mucho, en dar por pedido un trabajo. */
    private val esperaAQueEmpieceMs: Long = 1_500L,
) {

    fun hayRed(): Boolean {
        val conexiones = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val red = conexiones.activeNetwork ?: return false
        return conexiones.getNetworkCapabilities(red)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
    }

    /**
     * La misma lectura que el botón «Actualizar» de las cuentas (con la persona delante). Si ya hay una en marcha no se
     * pide otra: se espera a esa. Cómo fue lo dice la pasada que deja en `sync_runs`.
     */
    suspend fun leerBancos(): FinPaso {
        val repo = app.bancos.repo
        if (repo.leerCuentas().isEmpty()) return FinPaso.NADA
        val trabajos = gestor(app) ?: return FinPaso.NADA
        val anterior = repo.ultimaEjecucionAhora()?.id
        return when (trabajoUnico(trabajos, TrabajoBancos.AHORA, esperaBancosMs) { TrabajoBancos.leerAhora(app) }) {
            FinTrabajo.NO_EMPEZO -> FinPaso.NADA
            FinTrabajo.ESPERANDO -> FinPaso.SIN_RED
            FinTrabajo.EN_MARCHA -> FinPaso.SIGUE
            FinTrabajo.TERMINADO -> {
                val ultima = repo.ultimaEjecucionAhora()
                when {
                    // Sin pasada nueva, a este móvil no le tocaba leer ninguna cuenta (las lee el otro).
                    ultima == null || ultima.id == anterior -> FinPaso.NADA
                    ultima.ok -> FinPaso.HECHO
                    else -> FinPaso.FALLO
                }
            }
        }
    }

    /** Lo mismo que hace Inicio al abrirse: los cierres que falten, si queda cupo, y la foto de hoy. */
    suspend fun leerPrecios(): FinPaso {
        val trabajos = gestor(app)
        if (trabajos == null) {
            ProgramacionCartera.alAbrir(app)
            return FinPaso.NADA
        }
        return when (trabajoUnico(trabajos, Tareas.PRECIOS_AL_ABRIR, esperaPreciosMs) { ProgramacionCartera.alAbrir(app) }) {
            FinTrabajo.NO_EMPEZO -> FinPaso.NADA
            FinTrabajo.ESPERANDO -> FinPaso.SIN_RED
            FinTrabajo.EN_MARCHA -> FinPaso.SIGUE
            FinTrabajo.TERMINADO -> if (app.db.cartera().ultimaEjecucion(PasadaPrecios.TIPO)?.ok == false) FinPaso.FALLO else FinPaso.HECHO
        }
    }

    /**
     * Pide con [lanzar] el trabajo único [nombre] y espera a que termine, como mucho [esperaMs]. [lanzar] no duplica: si
     * ya hay uno en marcha se queda con ese, y aquí se espera a ese.
     *
     * - [FinTrabajo.NO_EMPEZO]: [lanzar] no llegó a pedir nada (no hacía falta).
     * - [FinTrabajo.ESPERANDO]: sigue en cola al agotarse el tiempo, casi siempre porque espera a tener red.
     * - [FinTrabajo.EN_MARCHA]: sigue corriendo al agotarse el tiempo.
     */
    private suspend fun trabajoUnico(trabajos: WorkManager, nombre: String, esperaMs: Long, lanzar: suspend () -> Unit): FinTrabajo {
        val estados = trabajos.getWorkInfosForUniqueWorkFlow(nombre)
        // Los que ya habían terminado antes de pedir nada no cuentan: son de otra vez.
        val viejos: Set<UUID> = estados.first().filter { it.state.isFinished }.map { it.id }.toSet()
        lanzar()
        fun deAhora(infos: List<WorkInfo>) = infos.filter { it.id !in viejos }
        withTimeoutOrNull(esperaAQueEmpieceMs) { estados.first { deAhora(it).isNotEmpty() } } ?: return FinTrabajo.NO_EMPEZO
        val terminado = withTimeoutOrNull(esperaMs) { estados.first { infos -> deAhora(infos).all { it.state.isFinished } } }
        if (terminado != null) return FinTrabajo.TERMINADO
        val corriendo = deAhora(estados.first()).any { it.state == WorkInfo.State.RUNNING }
        return if (corriendo) FinTrabajo.EN_MARCHA else FinTrabajo.ESPERANDO
    }

    private enum class FinTrabajo { NO_EMPEZO, TERMINADO, ESPERANDO, EN_MARCHA }
}
