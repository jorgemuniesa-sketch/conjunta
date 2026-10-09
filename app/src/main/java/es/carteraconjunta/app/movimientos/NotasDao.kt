package es.carteraconjunta.app.movimientos

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import kotlinx.coroutines.flow.Flow

/**
 * Tabla `movement_notes`: la nota y las etiquetas de cada movimiento (ver *Notas y etiquetas* en docs/PLAN.md). Solo
 * la escribe este módulo (y la sincronización con lo que llega del otro móvil).
 */
@Dao
interface NotasDao {

    @Query("SELECT * FROM movement_notes WHERE borrado = 0")
    fun vivas(): Flow<List<NotaMovimientoE>>

    @Query("SELECT * FROM movement_notes WHERE borrado = 0")
    suspend fun leer(): List<NotaMovimientoE>

    @Query("SELECT * FROM movement_notes WHERE account_id = :cuentaId AND movement_id = :movimientoId")
    suspend fun buscar(cuentaId: String, movimientoId: String): NotaMovimientoE?

    @Upsert
    suspend fun guardar(fila: NotaMovimientoE)
}
