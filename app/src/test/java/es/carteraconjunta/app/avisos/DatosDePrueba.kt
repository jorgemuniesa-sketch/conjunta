package es.carteraconjunta.app.avisos

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import java.time.Instant

/** Base en memoria y filas inventadas para las pruebas del módulo de avisos y copias. */
class DatosDePrueba : AutoCloseable {
    val db: BaseDatos = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()

    val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    fun insertar(tabla: String, valores: Map<String, Any?>) {
        val v = ContentValues()
        for ((k, valor) in valores) {
            when (valor) {
                null -> v.putNull(k)
                is String -> v.put(k, valor)
                is Long -> v.put(k, valor)
                is Int -> v.put(k, valor)
                is Boolean -> v.put(k, if (valor) 1 else 0)
                else -> error("tipo no previsto")
            }
        }
        sql.insert(tabla, SQLiteDatabase.CONFLICT_REPLACE, v)
    }

    fun cuenta(
        id: String,
        banco: String = "Banco Inventado",
        titular: String = "p1",
        permisoHasta: Long? = null,
        estado: String = "activa",
        alias: String? = null,
        saldo: Long? = 123_456,
        borrado: Boolean = false,
        conectadaPor: String = "p1",
        ultimaLectura: Long? = null,
    ) = insertar(
        "accounts",
        mapOf(
            "id" to id, "bank" to banco, "country" to "ES", "name" to "Cuenta $id", "iban_last4" to "9999",
            "currency" to "EUR", "owner" to titular, "connected_by" to conectadaPor, "alias" to alias, "balance_cents" to saldo,
            "balance_date" to "2026-10-01", "consent_until" to permisoHasta, "status" to estado, "last_sync" to ultimaLectura,
            "identification_hash" to "hash-$id", "psu_headers" to null, "actualizado_en" to 1_000L, "origen" to ORIGEN,
            "borrado" to borrado,
        ),
    )

    fun movimiento(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        categoria: String? = null,
        descripcion: String = "Movimiento inventado",
        borrado: Boolean = false,
    ) = insertar(
        "movements",
        mapOf(
            "account_id" to cuenta, "id" to id, "date" to fecha, "amount_cents" to centimos, "description" to descripcion,
            "counterparty" to null, "source" to "banco", "category" to categoria, "category_source" to categoria?.let { "manual" },
            "pair_id" to null, "actualizado_en" to 1_000L, "origen" to ORIGEN, "borrado" to borrado,
        ),
    )

    fun ejecucion(tipo: String, cuando: Long, ok: Boolean, nota: String? = null) =
        insertar("sync_runs", mapOf("kind" to tipo, "started_at" to cuando, "ok" to ok, "note" to nota))

    fun contar(tabla: String, condicion: String = "1"): Int =
        sql.query("SELECT COUNT(*) FROM `$tabla` WHERE $condicion").use { c -> c.moveToFirst(); c.getInt(0) }

    override fun close() = db.close()

    companion object {
        const val ORIGEN = "0f0e0d0c-0000-4000-8000-000000000001"
        const val DIA = 24L * 60 * 60 * 1000

        /** Miércoles 7 de octubre de 2026, 10:00 en Madrid: no toca resumen semanal. */
        val MIERCOLES: Long = Instant.parse("2026-10-07T08:00:00Z").toEpochMilli()

        /** Domingo 4 de octubre de 2026, 10:00 en Madrid. */
        val DOMINGO: Long = Instant.parse("2026-10-04T08:00:00Z").toEpochMilli()

        /** Lunes 5 de octubre de 2026, 9:30 en Madrid: la revisión de la mañana, tras la lectura de las 8:00. */
        val LUNES: Long = Instant.parse("2026-10-05T07:30:00Z").toEpochMilli()
    }
}
