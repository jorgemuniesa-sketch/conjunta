package es.carteraconjunta.app.datos.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Tabla `shared_settings`: ajustes que viajan entre los dos móviles (ver `AjustesCompartidos`). Cada módulo escribe
 * solo los suyos, por el prefijo del id, y siempre a través de `AjustesCompartidos`.
 */
@Dao
interface AjustesCompartidosDao {

    @Query("SELECT * FROM shared_settings WHERE borrado = 0 ORDER BY id")
    fun vivos(): Flow<List<AjusteCompartidoE>>

    @Query("SELECT * FROM shared_settings WHERE borrado = 0 ORDER BY id")
    suspend fun leer(): List<AjusteCompartidoE>

    @Query("SELECT * FROM shared_settings WHERE id = :id")
    suspend fun buscar(id: String): AjusteCompartidoE?

    @Upsert
    suspend fun guardar(fila: AjusteCompartidoE)
}
