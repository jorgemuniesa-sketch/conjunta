package es.carteraconjunta.app.datos

import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import es.carteraconjunta.app.datos.db.BaseDatos

/**
 * Arreglos de datos que se ejecutan una sola vez al actualizar la app, cada uno con su marca en las preferencias.
 */
object Reparaciones {

    private const val PREFS = "reparaciones"
    private const val DIA_MS = 24 * 60 * 60_000L

    /** Devuelve si ha cambiado algo (y por tanto hay que recalcular categorías y compras). */
    suspend fun aplicar(context: Context, db: BaseDatos, origen: String, ahora: Long): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var cambios = false
        if (!prefs.getBoolean(DUPLICADOS_TRANSACTION_ID, false)) {
            cambios = quitarDuplicadosPorTransactionId(db, origen, ahora) || cambios
            prefs.edit { putBoolean(DUPLICADOS_TRANSACTION_ID, true) }
        }
        return cambios
    }

    private const val DUPLICADOS_TRANSACTION_ID = "duplicados_transaction_id_v1"

    /**
     * Hasta la versión 1.0.36 un movimiento sin `entry_reference` se identificaba por su `transaction_id`, que en
     * Trade Republic cambia en cada lectura: cada lectura volvía a guardar los mismos movimientos. Se marcan como
     * borrados los que tienen ese identificador (la siguiente lectura los vuelve a traer con uno estable), se fuerza a
     * esas cuentas a releer los últimos 90 días y se quitan las propuestas de plan y las compras sin ETF que salieron
     * de los duplicados (se vuelven a calcular solas).
     */
    internal suspend fun quitarDuplicadosPorTransactionId(db: BaseDatos, origen: String, ahora: Long): Boolean =
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            val cuentas = sql.query(
                "SELECT DISTINCT account_id FROM movements WHERE source = 'banco' AND id LIKE 'tx:%' AND borrado = 0",
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            if (cuentas.isEmpty()) return@withTransaction false
            sql.execSQL(
                "UPDATE movements SET borrado = 1, actualizado_en = ?, origen = ? " +
                    "WHERE source = 'banco' AND id LIKE 'tx:%' AND borrado = 0",
                arrayOf<Any>(ahora, origen),
            )
            val releer = ahora - 89 * DIA_MS
            for (cuenta in cuentas) {
                sql.execSQL("UPDATE accounts SET last_sync = ? WHERE id = ?", arrayOf<Any>(releer, cuenta))
            }
            // Las propuestas nunca se habían aceptado (sin ETF): se borran del todo para que se vuelvan a proponer bien.
            sql.execSQL("DELETE FROM plans WHERE source = 'detectado' AND isin IS NULL")
            sql.execSQL("DELETE FROM purchases WHERE isin IS NULL AND assigned_by = 'plan'")
            true
        }
}
