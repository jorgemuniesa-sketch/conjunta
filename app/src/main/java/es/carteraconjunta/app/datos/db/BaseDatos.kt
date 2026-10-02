package es.carteraconjunta.app.datos.db

import android.content.Context
import es.carteraconjunta.app.bancos.BancosDao
import es.carteraconjunta.app.cartera.CarteraDao
import es.carteraconjunta.app.cartera.FondosDao
import es.carteraconjunta.app.cartera.ParticipacionesDao
import es.carteraconjunta.app.cartera.PlanesDao
import es.carteraconjunta.app.movimientos.MovimientosDao
import es.carteraconjunta.app.presupuestos.PresupuestosDao
import es.carteraconjunta.app.sincronizacion.SincronizacionDao
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.execSQL
import kotlinx.coroutines.flow.Flow

/** Tabla `budgets` tal como la crea Room en la versión 2 (ver `schemas/.../2.json`). */
private const val CREAR_BUDGETS =
    "CREATE TABLE IF NOT EXISTS `budgets` (`id` TEXT NOT NULL, `scope` TEXT NOT NULL, `category` TEXT NOT NULL, " +
        "`amount_cents` INTEGER NOT NULL, `desde` TEXT NOT NULL, `actualizado_en` INTEGER NOT NULL, " +
        "`origen` TEXT NOT NULL, `borrado` INTEGER NOT NULL, PRIMARY KEY(`id`))"

@Database(
    version = 2,
    exportSchema = true,
    entities = [
        PersonaE::class, FondoE::class, PrecioE::class, PlanE::class, CompraE::class, FilaTrE::class,
        ImportacionE::class, ParticipacionesE::class, CuentaE::class, MovimientoE::class, ReglaE::class,
        PlanDescartadoE::class,
        FotoE::class, EjecucionE::class,
        PresupuestoE::class,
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
    abstract fun presupuestos(): PresupuestosDao

    companion object {
        const val NOMBRE = "cartera.db"

        /** Versión 2: tabla `budgets` de presupuestos mensuales. Solo crea la tabla; no toca nada de la versión 1. */
        val MIGRACION_1_2 = object : Migration(1, 2) {
            // La app abre la base con SupportSQLite; las pruebas de migración, con un SQLiteDriver.
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(CREAR_BUDGETS)
            override fun migrate(connection: SQLiteConnection) = connection.execSQL(CREAR_BUDGETS)
        }

        /** Las migraciones de cada versión nueva se añaden aquí y se prueban en MigracionesTest. */
        val MIGRACIONES = arrayOf<Migration>(MIGRACION_1_2)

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
