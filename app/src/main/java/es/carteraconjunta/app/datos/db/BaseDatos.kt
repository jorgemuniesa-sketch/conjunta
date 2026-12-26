package es.carteraconjunta.app.datos.db

import android.content.Context
import es.carteraconjunta.app.bancos.BancosDao
import es.carteraconjunta.app.cartera.CarteraDao
import es.carteraconjunta.app.cartera.FondosDao
import es.carteraconjunta.app.cartera.ParticipacionesDao
import es.carteraconjunta.app.cartera.PlanesDao
import es.carteraconjunta.app.movimientos.MovimientosDao
import es.carteraconjunta.app.movimientos.NotasDao
import es.carteraconjunta.app.objetivos.ObjetivosDao
import es.carteraconjunta.app.pareja.ParejaDao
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

/**
 * Versión 3: la clave de `purchases` pasa de (`movement_id`) a (`person`, `movement_id`). SQLite no cambia la clave de
 * una tabla: se crea con la clave nueva, se copian las filas y sustituye a la antigua. Solo se copian las de una
 * persona conocida: una fila con otra cosa en `person` no es de esta app.
 */
private val CAMBIAR_CLAVE_COMPRAS = listOf(
    "CREATE TABLE IF NOT EXISTS `purchases_nueva` (`movement_id` TEXT NOT NULL, `person` TEXT NOT NULL, `isin` TEXT, " +
        "`plan_id` TEXT, `date` TEXT NOT NULL, `amount_cents` INTEGER NOT NULL, `price` TEXT, `price_date` TEXT, " +
        "`shares` TEXT, `assigned_by` TEXT NOT NULL, `actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, " +
        "`borrado` INTEGER NOT NULL, PRIMARY KEY(`person`, `movement_id`))",
    "INSERT INTO `purchases_nueva` (`movement_id`, `person`, `isin`, `plan_id`, `date`, `amount_cents`, `price`, " +
        "`price_date`, `shares`, `assigned_by`, `actualizado_en`, `origen`, `borrado`) " +
        "SELECT `movement_id`, `person`, `isin`, `plan_id`, `date`, `amount_cents`, `price`, `price_date`, `shares`, " +
        "`assigned_by`, `actualizado_en`, `origen`, `borrado` FROM `purchases` WHERE `person` IN ('p1', 'p2')",
    "DROP TABLE `purchases`",
    "ALTER TABLE `purchases_nueva` RENAME TO `purchases`",
    "CREATE INDEX IF NOT EXISTS `index_purchases_person` ON `purchases` (`person`)",
    "CREATE INDEX IF NOT EXISTS `index_purchases_isin` ON `purchases` (`isin`)",
)

/**
 * Versión 4: `accounts` lleva aparte la hora y el móvil del último cambio de alias o de titular (`ajustes_en` y
 * `ajustes_origen`, ver [CuentaE]). Las cuentas que ya había empiezan en 0 y vacío: nadie ha cambiado esos campos
 * aparte y siguen al resto de la fila, como hasta ahora. Los valores por defecto son los que declara la entidad.
 */
private val SELLO_DE_AJUSTES = listOf(
    "ALTER TABLE `accounts` ADD COLUMN `ajustes_en` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `accounts` ADD COLUMN `ajustes_origen` TEXT NOT NULL DEFAULT ''",
)

/**
 * Versión 5, tal como la crea Room (ver `schemas/.../5.json`): la tabla `goals` de objetivos de ahorro, la tabla
 * `pair_settings` con lo que la pareja acuerda sobre la cuenta conjunta, y en `snapshots` las tres columnas con las
 * que una tabla viaja entre móviles. Las fotos que ya había se quedan con la hora a 0 y sin origen: el móvil las sella
 * como suyas la primera vez que hace una foto (`RepositorioPanel.hacerFoto`), porque aquí no se sabe qué móvil es.
 */
private val VERSION_5 = listOf(
    "CREATE TABLE IF NOT EXISTS `goals` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `target_cents` INTEGER NOT NULL, " +
        "`deadline` TEXT, `scope` TEXT NOT NULL, `counts` TEXT NOT NULL, `account_id` TEXT, `icon` TEXT NOT NULL, " +
        "`created_at` INTEGER NOT NULL, `actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, " +
        "`borrado` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "CREATE TABLE IF NOT EXISTS `pair_settings` (`id` TEXT NOT NULL, `value` TEXT NOT NULL, " +
        "`actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, `borrado` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "ALTER TABLE `snapshots` ADD COLUMN `actualizado_en` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `snapshots` ADD COLUMN `origen` TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE `snapshots` ADD COLUMN `borrado` INTEGER NOT NULL DEFAULT 0",
)

/**
 * Versión 6, tal como la crea Room (ver `schemas/.../6.json`): la tabla `share_checks` con los cuadres con Trade
 * Republic, y en `accounts` la columna `invest_only`, que empieza sin valor: nadie ha dicho nada y la cuenta es solo
 * para invertir si es de Trade Republic.
 */
private val VERSION_6 = listOf(
    "CREATE TABLE IF NOT EXISTS `share_checks` (`person` TEXT NOT NULL, `isin` TEXT NOT NULL, `date` TEXT NOT NULL, " +
        "`shares` TEXT NOT NULL, `avg_price` TEXT, `actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, " +
        "`borrado` INTEGER NOT NULL, PRIMARY KEY(`person`, `isin`, `date`))",
    "ALTER TABLE `accounts` ADD COLUMN `invest_only` INTEGER",
)

/**
 * Versión 7, tal como la crea Room (ver `schemas/.../7.json`): las tablas `movement_notes` (notas y etiquetas de los
 * movimientos) y `shared_settings` (ajustes que viajan entre móviles), y en `movements` las columnas `bank_code` y
 * `mcc`, que empiezan sin valor: las rellena la siguiente lectura del banco.
 */
private val VERSION_7 = listOf(
    "CREATE TABLE IF NOT EXISTS `movement_notes` (`account_id` TEXT NOT NULL, `movement_id` TEXT NOT NULL, " +
        "`note` TEXT NOT NULL, `tags` TEXT NOT NULL, `actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, " +
        "`borrado` INTEGER NOT NULL, PRIMARY KEY(`account_id`, `movement_id`))",
    "CREATE TABLE IF NOT EXISTS `shared_settings` (`id` TEXT NOT NULL, `value` TEXT NOT NULL, " +
        "`actualizado_en` INTEGER NOT NULL, `origen` TEXT NOT NULL, `borrado` INTEGER NOT NULL, PRIMARY KEY(`id`))",
    "ALTER TABLE `movements` ADD COLUMN `bank_code` TEXT",
    "ALTER TABLE `movements` ADD COLUMN `mcc` TEXT",
)

/**
 * Versión 9, tal como la crea Room (ver `schemas/.../9.json`): en `movements` la columna `counterparty_account`, el IBAN
 * de la otra cuenta de una transferencia. Empieza sin valor: `Reparaciones` hace releer los últimos 90 días de los bancos
 * para rellenarla.
 */
private val VERSION_9 = listOf(
    "ALTER TABLE `movements` ADD COLUMN `counterparty_account` TEXT",
)

/**
 * Lo puesto a mano que no tiene su sello aparte (de antes de la versión 10, o de una copia de entonces) lo recibe de su
 * fila: la hora y el móvil del último cambio que se conoce. Así, al juntar los dos móviles, gana a la categoría
 * automática del otro aunque su fila sea más reciente.
 */
const val SELLAR_MANUALES =
    "UPDATE `movements` SET `categoria_en` = `actualizado_en`, `categoria_origen` = `origen` " +
        "WHERE `category_source` = 'manual' AND `categoria_en` = 0 AND `actualizado_en` > 0 AND `origen` != ''"

/**
 * Versión 10, tal como la crea Room (ver `schemas/.../10.json`): en `movements`, la hora y el móvil del último cambio de
 * la categoría hecho por una persona (`categoria_en` y `categoria_origen`, ver [MovimientoE]). Lo puesto a mano que ya
 * había se sella con su fila ([SELLAR_MANUALES]); el resto empieza en 0 y vacío.
 */
private val VERSION_10 = listOf(
    "ALTER TABLE `movements` ADD COLUMN `categoria_en` INTEGER NOT NULL DEFAULT 0",
    "ALTER TABLE `movements` ADD COLUMN `categoria_origen` TEXT NOT NULL DEFAULT ''",
    SELLAR_MANUALES,
)

@Database(
    version = 10,
    exportSchema = true,
    entities = [
        PersonaE::class, FondoE::class, PrecioE::class, PlanE::class, CompraE::class, FilaTrE::class,
        ImportacionE::class, ParticipacionesE::class, CuentaE::class, MovimientoE::class, ReglaE::class,
        PlanDescartadoE::class,
        FotoE::class, EjecucionE::class,
        PresupuestoE::class,
        ObjetivoE::class,
        AjusteParejaE::class,
        CuadreE::class,
        NotaMovimientoE::class,
        AjusteCompartidoE::class,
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
    abstract fun objetivos(): ObjetivosDao
    abstract fun pareja(): ParejaDao
    abstract fun notas(): NotasDao
    abstract fun ajustesCompartidos(): AjustesCompartidosDao

    companion object {
        const val NOMBRE = "cartera.db"

        /** Versión 2: tabla `budgets` de presupuestos mensuales. Solo crea la tabla; no toca nada de la versión 1. */
        val MIGRACION_1_2 = object : Migration(1, 2) {
            // La app abre la base con SupportSQLite; las pruebas de migración, con un SQLiteDriver.
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(CREAR_BUDGETS)
            override fun migrate(connection: SQLiteConnection) = connection.execSQL(CREAR_BUDGETS)
        }

        /** Versión 3: la clave de `purchases` lleva también a la persona. Las filas se conservan. */
        val MIGRACION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = CAMBIAR_CLAVE_COMPRAS.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = CAMBIAR_CLAVE_COMPRAS.forEach { connection.execSQL(it) }
        }

        /** Versión 4: `accounts` gana `ajustes_en` y `ajustes_origen`. Solo añade las dos columnas; las filas no cambian. */
        val MIGRACION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = SELLO_DE_AJUSTES.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = SELLO_DE_AJUSTES.forEach { connection.execSQL(it) }
        }

        /**
         * Versión 5: tablas `goals` y `pair_settings`, y `snapshots` pasa a viajar entre móviles. Crea las dos tablas
         * y añade tres columnas a las fotos; las filas que había no cambian.
         */
        val MIGRACION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = VERSION_5.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = VERSION_5.forEach { connection.execSQL(it) }
        }

        /**
         * Versión 6: tabla `share_checks` y columna `accounts.invest_only`. Crea la tabla y añade la columna; las
         * filas que había no cambian.
         */
        val MIGRACION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = VERSION_6.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = VERSION_6.forEach { connection.execSQL(it) }
        }

        /**
         * Versión 7: tablas `movement_notes` y `shared_settings`, y columnas `movements.bank_code` y `movements.mcc`.
         * Crea las tablas y añade las columnas; las filas que había no cambian.
         */
        val MIGRACION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = VERSION_7.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = VERSION_7.forEach { connection.execSQL(it) }
        }

        /**
         * Versión 8: las categorías de la versión 3, cuarta tanda (ocio, viajes, coche, vivienda, luz, agua y gas, ropa,
         * cuidado personal, deporte, educación, mascotas, regalos, comisiones, ayudas y ventas). Las tablas no cambian: los
         * ids de categoría siguen en las mismas columnas de texto. Sube la versión para que un móvil con la app anterior,
         * que no conoce las categorías nuevas, no reciba cambios del otro (con versiones distintas de la base de datos no
         * se pasan cambios) ni una copia de esta versión. Al arrancar, `Reparaciones` vuelve a categorizar todo una vez
         * con las palabras de fábrica nuevas, sin tocar lo puesto a mano.
         */
        val MIGRACION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = Unit
            override fun migrate(connection: SQLiteConnection) = Unit
        }

        /**
         * Versión 9: columna `movements.counterparty_account`, la cuenta de la otra parte que da el banco, para saber si una
         * transferencia va a una cuenta de la app (traspaso) o de fuera (gasto). Las filas que había no cambian.
         */
        val MIGRACION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) = VERSION_9.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = VERSION_9.forEach { connection.execSQL(it) }
        }

        /**
         * Versión 10: columnas `movements.categoria_en` y `movements.categoria_origen`, para que la categoría puesta a
         * mano se una entre los móviles aparte del resto de la fila. Lo puesto a mano que había se sella con su fila.
         */
        val MIGRACION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) = VERSION_10.forEach { db.execSQL(it) }
            override fun migrate(connection: SQLiteConnection) = VERSION_10.forEach { connection.execSQL(it) }
        }

        /** Las migraciones de cada versión nueva se añaden aquí y se prueban con los esquemas de `app/schemas`. */
        val MIGRACIONES = arrayOf<Migration>(
            MIGRACION_1_2, MIGRACION_2_3, MIGRACION_3_4, MIGRACION_4_5, MIGRACION_5_6, MIGRACION_6_7, MIGRACION_7_8,
            MIGRACION_8_9, MIGRACION_9_10,
        )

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

    /** Los nombres puestos en este móvil pasan a ser los más antiguos: al sincronizar valen los del otro. */
    @Query("UPDATE people SET actualizado_en = 1 WHERE actualizado_en > 1")
    suspend fun ceder()

    /** Si en este móvil no hay ni cuentas ni movimientos: recién estrenado. */
    @Query("SELECT NOT EXISTS (SELECT 1 FROM accounts WHERE borrado = 0) AND NOT EXISTS (SELECT 1 FROM movements WHERE borrado = 0)")
    suspend fun movilVacio(): Boolean
}
