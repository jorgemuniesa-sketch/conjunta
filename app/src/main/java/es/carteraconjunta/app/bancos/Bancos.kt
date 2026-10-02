package es.carteraconjunta.app.bancos

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.room.Dao
import es.carteraconjunta.app.AppConjunta

/*
 * Puntos de enganche del módulo de bancos (fases 5 y 6). Este paquete es del agente "app-bancos":
 * puede cambiar estos archivos y añadir los que necesite aquí.
 */

/** Consultas de cuentas, movimientos (lo que viene del banco) y sync_runs de bancos. */
@Dao
interface BancosDao

/** Programa las lecturas automáticas. Se llama al arrancar la app. */
object ProgramacionBancos {
    fun programar(app: AppConjunta) = Unit
}

/** Pestaña Cuentas: cuentas conectadas, conectar banco, estado de cada permiso. */
@Composable
fun PantallaCuentas(app: AppConjunta, modifier: Modifier = Modifier) {
    Text("Cuentas: próximamente", modifier.padding(24.dp))
}
