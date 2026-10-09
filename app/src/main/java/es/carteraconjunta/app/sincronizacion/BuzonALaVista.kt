package es.carteraconjunta.app.sincronizacion

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Con la app a la vista, el buzón va casi en tiempo real: al volver a ella se hace una pasada si la última es de hace
 * más de [UMBRAL_MS], y mientras sigue a la vista, otra cada [UMBRAL_MS]. Así, con la app abierta en los dos móviles,
 * lo que cambia uno sale en el otro en un par de minutos. Solo con internet, emparejado y con buzón; fuera de la app
 * quedan las pasadas de [TrabajoBuzon] (tras cada cambio y cada 15 minutos).
 *
 * Cada pasada es una pregunta al servicio que casi siempre contesta «sin cambios»: con la pantalla encendida no se
 * nota en la batería, y unas decenas de peticiones al día no se acercan al límite gratuito de Cloudflare.
 */
internal class BuzonALaVista(private val app: AppConjunta) : Application.ActivityLifecycleCallbacks {

    private var visibles = 0
    private var vigia: Job? = null

    override fun onActivityStarted(activity: Activity) {
        visibles++
        if (visibles == 1) empezar()
    }

    override fun onActivityStopped(activity: Activity) {
        visibles = (visibles - 1).coerceAtLeast(0)
        if (visibles == 0) parar()
    }

    @Synchronized
    private fun empezar() {
        if (vigia?.isActive == true) return
        vigia = app.ambito.launch {
            while (true) {
                pasarSiToca()
                delay(UMBRAL_MS)
            }
        }
    }

    /** Al salir de la app deja de mirar. Una pasada a medias termina igual: no se corta. */
    @Synchronized
    private fun parar() {
        vigia?.cancel()
        vigia = null
    }

    private suspend fun pasarSiToca() = withContext(Dispatchers.IO) {
        if (!tocaPasada(app) || !hayInternet(app)) return@withContext
        try {
            app.buzon.pasada()
        } catch (e: Exception) {
            // Queda en el estado del buzón, que es lo que enseña Ajustes; la siguiente vuelta lo intenta de nuevo.
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    companion object {
        /** Con la app a la vista, cada cuánto se mira el buzón, y lo antigua que tiene que ser la última pasada para hacer otra. */
        const val UMBRAL_MS = 2 * 60_000L

        /**
         * Si toca pasar por el buzón: el móvil está configurado, emparejado y con buzón, no hay una pasada en marcha y
         * la última (fuera bien o mal) es de hace más de [UMBRAL_MS]. Una hora que aún no ha llegado (el reloj de los
         * cambios puede ir algo por delante del móvil) cuenta como antigua. Bloquea un momento: desde un hilo de fondo.
         */
        fun tocaPasada(app: AppConjunta, ahora: Long = System.currentTimeMillis()): Boolean {
            if (!app.preferencias.configurada || !app.emparejado() || !app.buzon.configurado) return false
            val estado = app.sincronizador.buzon.value
            return !estado.enCurso && (ahora - maxOf(estado.ultimaBien, estado.ultimoIntento)) !in 0 until UMBRAL_MS
        }
    }
}

internal val AppConjunta.buzonALaVista: BuzonALaVista
    get() = servicio("sincronizacion.buzon.alavista") { BuzonALaVista(this) }

/** Si el móvil tiene ahora una red con salida a internet comprobada (datos móviles o cualquier wifi). */
internal fun hayInternet(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val capacidades = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
    return capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
