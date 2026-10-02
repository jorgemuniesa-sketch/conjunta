package es.carteraconjunta.app.datos.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Database(
    version = 1,
    exportSchema = true,
    entities = [
        PersonaE::class, FondoE::class, PrecioE::class, PlanE::class, CompraE::class, FilaTrE::class,
        ImportacionE::class, ParticipacionesE::class, CuentaE::class, MovimientoE::class, ReglaE::class,
        PlanDescartadoE::class,
        FotoE::class, EjecucionE::class,
    ],
)
abstract class BaseDatos : RoomDatabase() {
    abstract fun personas(): PersonasDao
    abstract fun fondos(): FondosDao
    abstract fun planes(): PlanesDao
    abstract fun participaciones(): ParticipacionesDao

    companion object {
        const val NOMBRE = "cartera.db"

        /** Las migraciones de cada versión nueva se añaden aquí y se prueban en MigracionesTest. */
        val MIGRACIONES = arrayOf<androidx.room.migration.Migration>()

        fun crear(context: Context): BaseDatos =
            Room.databaseBuilder(context, BaseDatos::class.java, NOMBRE)
                .addMigrations(*MIGRACIONES)
                .build()
    }
}

@Dao
interface PersonasDao {
    @Query("SELECT * FROM people WHERE borrado = 0 ORDER BY id")
    fun todas(): Flow<List<PersonaE>>

    @Query("SELECT * FROM people WHERE borrado = 0 ORDER BY id")
    suspend fun leer(): List<PersonaE>

    @Upsert
    suspend fun guardar(persona: PersonaE)
}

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
