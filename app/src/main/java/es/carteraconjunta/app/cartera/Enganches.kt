package es.carteraconjunta.app.cartera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.movimientos.Categorizacion
import es.carteraconjunta.app.ui.SeccionAjustes
import es.carteraconjunta.core.precios.ClienteEodhd
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/*
 * Puntos de enganche del módulo de cartera (fases 4, 9 y 10: precios, compras automáticas, CSV, panel y fotos).
 * Este paquete es del agente "app-cartera".
 */

val AppConjunta.cartera: RepositorioCartera
    get() = servicio("cartera.repo") { RepositorioCartera(db, { preferencias.origen }, ::ahora) }

internal val AppConjunta.precios: RepositorioPrecios
    get() = servicio("cartera.precios") { RepositorioPrecios(db, { preferencias.origen }, ::ahora) }

internal val AppConjunta.inversiones: RepositorioInversiones
    get() = servicio("cartera.inversiones") { RepositorioInversiones(db, { preferencias.origen }, ::ahora) }

internal val AppConjunta.importadorCsv: ImportadorCsv
    get() = servicio("cartera.csv") { ImportadorCsv(db, { preferencias.origen }, ::ahora) }

internal val AppConjunta.panel: RepositorioPanel
    get() = servicio("cartera.panel") { RepositorioPanel(db, { preferencias.origen }, ::ahora) }

/** Cliente HTTP solo para EODHD, sin interceptores de log: la clave va en la URL. */
private val AppConjunta.httpPrecios: OkHttpClient
    get() = servicio("cartera.http") {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build()
    }

internal val AppConjunta.pasadaPrecios: PasadaPrecios
    get() = servicio("cartera.pasada") {
        PasadaPrecios(db, precios, ContadorPreferencias(this), { secretos.tokenEodhd() }, MemoriaSinCierrePreferencias(this)) { token, fondo, desde, hasta ->
            ClienteEodhd(httpPrecios, token).cierres(fondo, desde, hasta)
        }
    }

/** Programa precios y foto diaria. Se llama al arrancar la app. */
object ProgramacionCartera {
    fun programar(app: AppConjunta) = Tareas.programarDiarias(app)

    /** Al abrir la app (pestaña Inicio): precios si falta el último cierre y foto de hoy si falta. */
    suspend fun alAbrir(app: AppConjunta) = Tareas.alAbrir(app)
}

/** Vuelve a deducir las compras de ETF y propone planes. Lo llama AppConjunta.alCambiarMovimientos. */
object Inversiones {
    suspend fun recalcular(app: AppConjunta) {
        val cambios = app.inversiones.recalcular()
        // Con un plan detectado nuevo, sus salidas pasan a ser inversión (ver *Categorías* en docs/PLAN.md):
        // se recategoriza y se vuelven a deducir las compras una sola vez más.
        // Igual con un plan que se ha dado por terminado: sus salidas posteriores dejan de ser suyas.
        if (cambios.planesPropuestos > 0 || cambios.planesTerminados > 0) {
            Categorizacion.recalcular(app)
            app.inversiones.recalcular()
        }
    }

    /**
     * Pone el concepto que dice el CSV de Trade Republic ya importado a los movimientos que el banco ha apuntado después.
     * Lo llama `Categorizacion.recalcular`, antes de recategorizar.
     */
    suspend fun completarConCsv(app: AppConjunta) {
        runCatching { app.importadorCsv.completarConLoImportado() }
    }
}

/**
 * Pestaña Inicio: patrimonio, mes en curso, valoración y evolución en las cuatro vistas. [alAbrirMovimientos] y
 * [alAbrirCartera] llevan a esas pestañas y [alAbrirAjustes] a una pantalla de Ajustes (desde los primeros pasos).
 * [alTenerImportes] avisa de si Inicio está enseñando sus tarjetas, que es cuando hay importes que ocultar.
 */
@Composable
fun PantallaPanel(
    app: AppConjunta,
    modifier: Modifier = Modifier,
    alAbrirMovimientos: (() -> Unit)? = null,
    alAbrirCartera: (() -> Unit)? = null,
    alAbrirAjustes: ((SeccionAjustes) -> Unit)? = null,
    alTenerImportes: ((Boolean) -> Unit)? = null,
    cuentaPedida: String? = null,
    alAbrirCuentaPedida: () -> Unit = {},
) = PanelInicio(app, modifier, alAbrirMovimientos, alAbrirCartera, alAbrirAjustes, alTenerImportes, cuentaPedida, alAbrirCuentaPedida)
