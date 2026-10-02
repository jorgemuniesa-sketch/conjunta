package es.carteraconjunta.app.presupuestos

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.PresupuestoE
import kotlinx.coroutines.flow.Flow

/** Tabla `budgets`. Solo la escribe este módulo (y la sincronización con lo que llega del otro móvil). */
@Dao
interface PresupuestosDao {

    @Query("SELECT * FROM budgets WHERE borrado = 0 ORDER BY scope, category, desde")
    fun vivos(): Flow<List<PresupuestoE>>

    @Query("SELECT * FROM budgets WHERE borrado = 0 ORDER BY scope, category, desde")
    suspend fun leer(): List<PresupuestoE>

    @Query("SELECT * FROM budgets WHERE id = :id")
    suspend fun buscar(id: String): PresupuestoE?

    @Upsert
    suspend fun guardar(presupuesto: PresupuestoE)

    /** Borrar es marcar: así el borrado viaja al otro móvil. Marca todos los tramos de esa vista y categoría. */
    @Query(
        "UPDATE budgets SET borrado = 1, actualizado_en = :ahora, origen = :origen " +
            "WHERE scope = :scope AND category = :categoria AND borrado = 0",
    )
    suspend fun borrar(scope: String, categoria: String, ahora: Long, origen: String): Int

    /** Marca los tramos que empiezan después de [desde]: al guardar uno nuevo, vale desde ese mes en adelante. */
    @Query(
        "UPDATE budgets SET borrado = 1, actualizado_en = :ahora, origen = :origen " +
            "WHERE scope = :scope AND category = :categoria AND desde > :desde AND borrado = 0",
    )
    suspend fun borrarPosteriores(scope: String, categoria: String, desde: String, ahora: Long, origen: String): Int

    @Transaction
    suspend fun guardarDesde(presupuesto: PresupuestoE) {
        borrarPosteriores(
            presupuesto.scope, presupuesto.category, presupuesto.desde, presupuesto.actualizadoEn, presupuesto.origen,
        )
        guardar(presupuesto)
    }
}
