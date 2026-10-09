package es.carteraconjunta.app.movimientos

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.MovimientoE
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

    @Upsert
    suspend fun guardarVarias(filas: List<NotaMovimientoE>)

    /**
     * Los movimientos vivos que tienen una nota viva (con texto o con etiquetas), y cada cambio de cualquiera de las dos
     * tablas: lo que hace falta para contar las etiquetas sin leer todos los movimientos.
     */
    @Query(
        "SELECT movements.* FROM movements INNER JOIN movement_notes ON movement_notes.account_id = movements.account_id " +
            "AND movement_notes.movement_id = movements.id WHERE movements.borrado = 0 AND movement_notes.borrado = 0",
    )
    fun movimientosAnotados(): Flow<List<MovimientoE>>
}
