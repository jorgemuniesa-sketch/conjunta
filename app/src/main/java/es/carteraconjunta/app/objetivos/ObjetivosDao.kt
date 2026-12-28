package es.carteraconjunta.app.objetivos

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.ObjetivoE
import kotlinx.coroutines.flow.Flow

/** Un movimiento reducido a lo que hace falta para rehacer el saldo de su cuenta un día pasado. */
data class FilaApunte(
    @ColumnInfo(name = "cuenta") val cuenta: String,
    @ColumnInfo(name = "fecha") val fecha: String,
    @ColumnInfo(name = "centimos") val centimos: Long,
    /** Para saber si es una devolución y de qué gasto: el ritmo deja fuera las de gastos de antes. */
    @ColumnInfo(name = "id") val id: String = "",
    @ColumnInfo(name = "categoria") val categoria: String? = null,
    @ColumnInfo(name = "origen_categoria") val origenCategoria: String? = null,
    @ColumnInfo(name = "par") val par: String? = null,
)

/** La fecha del movimiento más antiguo de una cuenta. */
data class FilaPrimerApunte(
    @ColumnInfo(name = "cuenta") val cuenta: String,
    @ColumnInfo(name = "fecha") val fecha: String,
)

/** La hora (ms) del último cambio en las participaciones de partida de una persona, borradas incluidas. */
data class FilaCambioDePartida(
    @ColumnInfo(name = "persona") val persona: String,
    @ColumnInfo(name = "cambio") val cambio: Long,
)

/**
 * Tabla `goals`. Solo la escribe este módulo (y la sincronización con lo que llega del otro móvil). Además lee, sin
 * escribir, lo que la estimación necesita de los movimientos y de las participaciones de partida.
 */
@Dao
interface ObjetivosDao {

    @Query("SELECT * FROM goals WHERE borrado = 0 ORDER BY created_at, id")
    fun vivos(): Flow<List<ObjetivoE>>

    @Query("SELECT * FROM goals WHERE borrado = 0 ORDER BY created_at, id")
    suspend fun leer(): List<ObjetivoE>

    @Query("SELECT * FROM goals WHERE id = :id")
    suspend fun buscar(id: String): ObjetivoE?

    @Upsert
    suspend fun guardar(objetivo: ObjetivoE)

    /** Borrar es marcar: así el borrado viaja al otro móvil. */
    @Query("UPDATE goals SET borrado = 1, actualizado_en = :ahora, origen = :origen WHERE id = :id AND borrado = 0")
    suspend fun borrar(id: String, ahora: Long, origen: String): Int

    /** Los movimientos posteriores a [desde] (`YYYY-MM-DD`), de todas las cuentas. */
    @Query(
        "SELECT account_id AS cuenta, date AS fecha, amount_cents AS centimos, id, category AS categoria, " +
            "category_source AS origen_categoria, pair_id AS par FROM movements WHERE borrado = 0 AND date > :desde",
    )
    fun apuntesDesde(desde: String): Flow<List<FilaApunte>>

    @Query("SELECT account_id AS cuenta, MIN(date) AS fecha FROM movements WHERE borrado = 0 GROUP BY account_id")
    fun primerosApuntes(): Flow<List<FilaPrimerApunte>>

    @Query("SELECT person AS persona, MAX(actualizado_en) AS cambio FROM holdings GROUP BY person")
    fun cambiosDePartida(): Flow<List<FilaCambioDePartida>>
}
