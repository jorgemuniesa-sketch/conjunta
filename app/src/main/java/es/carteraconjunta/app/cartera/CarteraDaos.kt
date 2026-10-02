package es.carteraconjunta.app.cartera

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanE
import kotlinx.coroutines.flow.Flow

@Dao
interface FondosDao {
    @Query("SELECT * FROM funds WHERE borrado = 0 ORDER BY name COLLATE NOCASE")
    fun todos(): Flow<List<FondoE>>

    @Query("SELECT * FROM funds WHERE isin = :isin")
    suspend fun buscar(isin: String): FondoE?

    @Upsert
    suspend fun guardar(fondo: FondoE)

    @Query("SELECT COUNT(*) FROM plans WHERE isin = :isin AND borrado = 0")
    suspend fun planesQueLoUsan(isin: String): Int

    @Query("SELECT COUNT(*) FROM holdings WHERE isin = :isin AND borrado = 0")
    suspend fun participacionesQueLoUsan(isin: String): Int
}

@Dao
interface PlanesDao {
    @Query("SELECT * FROM plans WHERE borrado = 0 ORDER BY person, weekday, amount_cents DESC")
    fun todos(): Flow<List<PlanE>>

    @Query("SELECT * FROM plans WHERE id = :id")
    suspend fun buscar(id: String): PlanE?

    @Upsert
    suspend fun guardar(plan: PlanE)
}

@Dao
interface ParticipacionesDao {
    @Query("SELECT * FROM holdings WHERE borrado = 0 ORDER BY person, isin")
    fun todas(): Flow<List<ParticipacionesE>>

    @Query("SELECT * FROM holdings WHERE person = :persona AND isin = :isin")
    suspend fun buscar(persona: String, isin: String): ParticipacionesE?

    @Upsert
    suspend fun guardar(p: ParticipacionesE)
}

/** Precios, compras, CSV y fotos: lo añade el módulo de cartera. */
@Dao
interface CarteraDao
