package es.carteraconjunta.app.datos.db

import android.content.Context
import es.carteraconjunta.app.bancos.BancosDao
import es.carteraconjunta.app.cartera.CarteraDao
import es.carteraconjunta.app.cartera.FondosDao
import es.carteraconjunta.app.cartera.ParticipacionesDao
import es.carteraconjunta.app.cartera.PlanesDao
import es.carteraconjunta.app.movimientos.MovimientosDao
import es.carteraconjunta.app.sincronizacion.SincronizacionDao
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

    // Un DAO por módulo; cada uno es del agente de ese paquete (ver CLAUDE.md).
    abstract fun fondos(): FondosDao
    abstract fun planes(): PlanesDao
    abstract fun participaciones(): ParticipacionesDao
    abstract fun cartera(): CarteraDao
    abstract fun bancos(): BancosDao
    abstract fun movimientos(): MovimientosDao
    abstract fun sincronizacion(): SincronizacionDao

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
