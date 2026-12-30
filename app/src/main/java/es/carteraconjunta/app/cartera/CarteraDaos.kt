package es.carteraconjunta.app.cartera

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuadreE
import es.carteraconjunta.app.datos.db.CuentaE
import es.carteraconjunta.app.datos.db.EjecucionE
import es.carteraconjunta.app.datos.db.FilaTrE
import es.carteraconjunta.app.datos.db.FondoE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.ImportacionE
import es.carteraconjunta.app.datos.db.MovimientoE
import es.carteraconjunta.app.datos.db.ParticipacionesE
import es.carteraconjunta.app.datos.db.PlanDescartadoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.app.datos.db.PrecioE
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

/** Último cierre de EODHD guardado de un ETF. */
data class UltimaFecha(val isin: String, @ColumnInfo(name = "fecha") val fecha: String)

/**
 * Precios, compras, CSV y fotos. Las lecturas de cuentas y movimientos son solo de lectura: esas tablas son de
 * los módulos de bancos y movimientos, salvo el concepto que completa el CSV de Trade Republic.
 */
@Dao
interface CarteraDao {

    // --- Fondos, planes y participaciones (lecturas puntuales para las tareas) ---

    @Query("SELECT * FROM funds WHERE borrado = 0")
    suspend fun fondos(): List<FondoE>

    /** Todos los planes, también los borrados: un plan detectado borrado no se vuelve a crear. */
    @Query("SELECT * FROM plans")
    suspend fun planesConBorrados(): List<PlanE>

    @Upsert
    suspend fun guardarPlanes(planes: List<PlanE>)

    @Query("SELECT * FROM plan_rejections WHERE borrado = 0")
    suspend fun descartes(): List<PlanDescartadoE>

    @Upsert
    suspend fun guardarDescarte(descarte: PlanDescartadoE)

    @Query("SELECT * FROM holdings WHERE borrado = 0")
    suspend fun participaciones(): List<ParticipacionesE>

    @Query("SELECT * FROM holdings WHERE person = :persona")
    suspend fun participacionesConBorradas(persona: String): List<ParticipacionesE>

    @Upsert
    suspend fun guardarParticipaciones(filas: List<ParticipacionesE>)

    // --- Cuadres con Trade Republic ---

    @Query("SELECT * FROM share_checks WHERE borrado = 0 ORDER BY date, person, isin")
    fun cuadres(): Flow<List<CuadreE>>

    @Query("SELECT * FROM share_checks WHERE borrado = 0 ORDER BY date, person, isin")
    suspend fun leerCuadres(): List<CuadreE>

    @Query("SELECT * FROM share_checks WHERE person = :persona AND isin = :isin AND date = :fecha")
    suspend fun cuadre(persona: String, isin: String, fecha: String): CuadreE?

    @Upsert
    suspend fun guardarCuadres(cuadres: List<CuadreE>)

    // --- Precios ---

    @Query("SELECT * FROM prices WHERE borrado = 0 ORDER BY isin, date")
    fun precios(): Flow<List<PrecioE>>

    @Query("SELECT * FROM prices WHERE borrado = 0 ORDER BY isin, date")
    suspend fun leerPrecios(): List<PrecioE>

    @Query("SELECT * FROM prices WHERE isin = :isin AND date IN (:fechas)")
    suspend fun preciosDe(isin: String, fechas: List<String>): List<PrecioE>

    /**
     * Hasta qué día está descargado cada ETF: la fecha de su último cierre de EODHD. Los precios a mano no cuentan:
     * si contaran, un precio a mano daría por descargados todos los cierres anteriores y no se pedirían nunca.
     */
    @Query("SELECT isin, MAX(date) AS fecha FROM prices WHERE borrado = 0 AND source = 'eodhd' GROUP BY isin")
    suspend fun ultimasFechas(): List<UltimaFecha>

    @Upsert
    suspend fun guardarPrecios(precios: List<PrecioE>)

    // --- Compras deducidas ---

    @Query("SELECT * FROM purchases WHERE borrado = 0 ORDER BY date DESC, movement_id, person")
    fun compras(): Flow<List<CompraE>>

    @Query("SELECT * FROM purchases WHERE borrado = 0")
    suspend fun leerCompras(): List<CompraE>

    /** También las borradas: conservan la asignación a mano si el movimiento vuelve a ser una inversión. */
    @Query("SELECT * FROM purchases WHERE person = :persona")
    suspend fun comprasConBorradas(persona: String): List<CompraE>

    @Query("SELECT * FROM purchases WHERE person = :persona AND movement_id = :movimiento")
    suspend fun compra(persona: String, movimiento: String): CompraE?

    @Upsert
    suspend fun guardarCompras(compras: List<CompraE>)

    // --- CSV de Trade Republic ---

    @Query("SELECT * FROM tr_trades WHERE person = :persona AND borrado = 0")
    suspend fun operacionesCsv(persona: String): List<FilaTrE>

    @Upsert
    suspend fun guardarOperacionesCsv(filas: List<FilaTrE>)

    @Query("SELECT * FROM imports WHERE borrado = 0 ORDER BY imported_at DESC")
    fun importaciones(): Flow<List<ImportacionE>>

    @Upsert
    suspend fun guardarImportacion(importacion: ImportacionE)

    // --- Cuentas y movimientos (de otros módulos; aquí solo se leen) ---

    @Query("SELECT * FROM accounts WHERE borrado = 0")
    fun cuentas(): Flow<List<CuentaE>>

    @Query("SELECT * FROM accounts WHERE borrado = 0")
    suspend fun leerCuentas(): List<CuentaE>

    @Query("SELECT * FROM movements WHERE borrado = 0")
    suspend fun movimientos(): List<MovimientoE>

    /** Las salidas de inversión, por lo que dice su concepto: de qué ETF son y por qué (ver `Asignaciones`). */
    @Query("SELECT * FROM movements WHERE borrado = 0 AND category = 'inversion' AND amount_cents < 0")
    fun salidasDeInversion(): Flow<List<MovimientoE>>

    @Query("SELECT * FROM movements WHERE borrado = 0 AND account_id IN (:cuentas) ORDER BY date, id")
    suspend fun movimientosDe(cuentas: List<String>): List<MovimientoE>

    /** Cuántos movimientos de esas cuentas no tienen ningún texto. */
    @Query("SELECT COUNT(*) FROM movements WHERE borrado = 0 AND account_id IN (:cuentas) AND TRIM(description) = ''")
    suspend fun cuantosSinConcepto(cuentas: List<String>): Int

    /** Lo que completa el CSV en un movimiento de Trade Republic: el concepto, la otra parte, su cuenta y el tipo de comercio. */
    @Query(
        "UPDATE movements SET description = :descripcion, counterparty = :contraparte, counterparty_account = :cuentaOtraParte, " +
            "mcc = :mcc, actualizado_en = :ahora, origen = :origen WHERE account_id = :cuenta AND id = :id",
    )
    suspend fun completarMovimiento(
        cuenta: String,
        id: String,
        descripcion: String,
        contraparte: String?,
        cuentaOtraParte: String?,
        mcc: String?,
        ahora: Long,
        origen: String,
    )

    // --- Fotos diarias y registro de tareas ---

    @Query("SELECT * FROM snapshots WHERE borrado = 0 ORDER BY date")
    fun fotos(): Flow<List<FotoE>>

    /** La fila de ese día tal como está, también si llegó borrada del otro móvil. */
    @Query("SELECT * FROM snapshots WHERE date = :fecha")
    suspend fun foto(fecha: String): FotoE?

    /** Las fotos de antes de la versión 5 no dicen de qué móvil son: pasan a ser de este, con la hora de ahora. */
    @Query("UPDATE snapshots SET actualizado_en = :ahora, origen = :origen WHERE origen = ''")
    suspend fun sellarFotosSinOrigen(ahora: Long, origen: String): Int

    @Upsert
    suspend fun guardarFoto(foto: FotoE)

    @Insert
    suspend fun registrar(ejecucion: EjecucionE)

    @Query("SELECT * FROM sync_runs WHERE kind = :tipo ORDER BY started_at DESC LIMIT 1")
    suspend fun ultimaEjecucion(tipo: String): EjecucionE?
}
