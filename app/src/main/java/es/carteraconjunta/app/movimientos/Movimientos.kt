package es.carteraconjunta.app.movimientos

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.room.Dao
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de movimientos (fases 8 y 10: categorías, traspasos y resumen mensual).
 * Este paquete es del agente "app-movimientos".
 */

/** Consultas y cambios de categoría de movimientos y de category_rules. */
@Dao
interface MovimientosDao

/** Recategoriza todos los movimientos con core.categorias. Lo llama AppConjunta.alCambiarMovimientos. */
object Categorizacion {
    suspend fun recalcular(app: AppConjunta) = Unit
}

/** Pestaña Movimientos: lista por mes y vista, cambio de categoría, palabras clave y resumen mensual. */
@Composable
fun PantallaMovimientos(app: AppConjunta, modifier: Modifier = Modifier) {
    Text("Movimientos: próximamente", modifier.padding(24.dp))
}
