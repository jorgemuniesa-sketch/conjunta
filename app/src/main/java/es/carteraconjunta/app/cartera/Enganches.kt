package es.carteraconjunta.app.cartera

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de cartera (fases 4, 9 y 10: precios, compras automáticas, CSV, panel y fotos).
 * Este paquete es del agente "app-cartera".
 */

val AppConjunta.cartera: RepositorioCartera
    get() = servicio("cartera.repo") { RepositorioCartera(db, { preferencias.origen }, ::ahora) }

/** Programa precios y foto diaria. Se llama al arrancar la app. */
object ProgramacionCartera {
    fun programar(app: AppConjunta) = Unit
}

/** Vuelve a deducir las compras de ETF y propone planes. Lo llama AppConjunta.alCambiarMovimientos. */
object Inversiones {
    suspend fun recalcular(app: AppConjunta) = Unit
}

/** Pestaña Inicio: patrimonio, valoración y evolución en las cuatro vistas. */
@Composable
fun PantallaPanel(app: AppConjunta, modifier: Modifier = Modifier) {
    Text("Panel: próximamente", modifier.padding(24.dp))
}
