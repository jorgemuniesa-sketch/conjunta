package es.carteraconjunta.app.pareja

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.CuentaClaraE
import kotlinx.coroutines.flow.Flow

/**
 * Tabla `couple_ledger`: los gastos de uno que son de los dos y los pagos entre ellos (ver *Cuentas claras* en
 * docs/PLAN.md). Solo la escribe este módulo (y la sincronización con lo que llega del otro móvil).
 */
@Dao
interface CuentasClarasDao {

    @Query("SELECT * FROM couple_ledger WHERE borrado = 0 ORDER BY created_at, id")
    fun vivas(): Flow<List<CuentaClaraE>>

    @Query("SELECT * FROM couple_ledger WHERE borrado = 0 ORDER BY created_at, id")
    suspend fun leer(): List<CuentaClaraE>

    @Query("SELECT * FROM couple_ledger WHERE id = :id")
    suspend fun buscar(id: String): CuentaClaraE?

    @Upsert
    suspend fun guardar(fila: CuentaClaraE)
}
