package es.carteraconjunta.app.bancos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.MovimientoE
import kotlinx.coroutines.flow.Flow

/*
 * Puntos de enganche del módulo de bancos (fases 5 y 6). Este paquete es del agente "app-bancos":
 * puede cambiar estos archivos y añadir los que necesite aquí.
 */

/** Consultas de cuentas, movimientos (lo que viene del banco) y sync_runs de bancos. */
@Dao
interface BancosDao {
    @Query("SELECT * FROM accounts WHERE borrado = 0 ORDER BY bank COLLATE NOCASE, id")
    fun cuentas(): Flow<List<CuentaE>>

    @Query("SELECT * FROM accounts WHERE borrado = 0 ORDER BY bank COLLATE NOCASE, id")
    suspend fun leerCuentas(): List<CuentaE>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun cuenta(id: String): CuentaE?

    @Query("SELECT * FROM accounts WHERE identification_hash = :hash")
    suspend fun cuentaPorHash(hash: String): CuentaE?

    @Upsert
    suspend fun guardarCuenta(cuenta: CuentaE)

    @Query("SELECT * FROM movements WHERE account_id = :cuentaId AND id IN (:ids)")
    suspend fun movimientos(cuentaId: String, ids: List<String>): List<MovimientoE>

    @Query("SELECT * FROM movements WHERE account_id = :cuentaId ORDER BY date, id")
    suspend fun movimientosDeCuenta(cuentaId: String): List<MovimientoE>

    /**
     * Movimientos vivos de la cuenta que vinieron del banco, con fecha entre [desde] y [hasta] (`YYYY-MM-DD`, las dos
     * incluidas): los que una lectura completa de esa ventana puede dar de baja si el banco ya no los devuelve.
     */
    @Query(
        "SELECT * FROM movements WHERE account_id = :cuentaId AND borrado = 0 AND source = 'banco' " +
            "AND date BETWEEN :desde AND :hasta",
    )
    suspend fun movimientosDelBancoEntre(cuentaId: String, desde: String, hasta: String): List<MovimientoE>

    @Upsert
    suspend fun guardarMovimientos(movimientos: List<MovimientoE>)

    @Insert
    suspend fun registrar(ejecucion: EjecucionE)

    /** Última lectura de bancos (`sync_runs.kind` = [TIPO_EJECUCION]). */
    @Query("SELECT * FROM sync_runs WHERE kind = 'bancos' ORDER BY started_at DESC, id DESC LIMIT 1")
    suspend fun ultimaEjecucion(): EjecucionE?

    @Query("SELECT * FROM sync_runs WHERE kind = 'bancos' ORDER BY started_at DESC, id DESC LIMIT 1")
    fun ultimaEjecucionFlow(): Flow<EjecucionE?>
}

/** `sync_runs.kind` de las lecturas de bancos (fijo también en las consultas de [BancosDao]). */
const val TIPO_EJECUCION = "bancos"

/** Programa las lecturas automáticas. Se llama al arrancar la app. */
object ProgramacionBancos {
    fun programar(app: AppConjunta) = TrabajoBancos.programar(app)

    /** Al abrir la app ya desbloqueada: lectura si la última tiene más de 3 horas, y la diaria por si faltaba. */
    fun alAbrir(app: AppConjunta) {
        TrabajoBancos.leerSiHaceFalta(app)
        TrabajoBancos.programarDiaria(app)
    }
}

/** Pantalla de cuentas: cuentas conectadas, conectar banco, estado de cada permiso. Se abre desde Inicio o Ajustes. */
@Composable
fun PantallaCuentas(app: AppConjunta, modifier: Modifier = Modifier) = ContenidoCuentas(app, modifier)
