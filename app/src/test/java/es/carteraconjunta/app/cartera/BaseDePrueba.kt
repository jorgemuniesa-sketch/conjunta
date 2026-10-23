package es.carteraconjunta.app.cartera

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import java.math.BigDecimal
import java.time.LocalDate

/** Base en memoria y datos inventados para las pruebas de Room del módulo de cartera. */
class BaseDePrueba : AutoCloseable {
    val db: BaseDatos = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    var reloj = 1_000L
    val ahora: () -> Long = { reloj++ }
    val origen: () -> String = { "movil-a" }

    private val sql get() = db.openHelper.writableDatabase

    /** Apunta que la cuenta se leyó entera del banco en ese momento (`last_sync`). */
    fun leida(cuenta: String, cuando: java.time.Instant) =
        sql.execSQL("UPDATE accounts SET last_sync = ? WHERE id = ?", arrayOf<Any?>(cuando.toEpochMilli(), cuenta))

    /** Cuenta de efectivo de Trade Republic (o de otro banco) sin pasar por el módulo de bancos. */
    fun cuenta(id: String, titular: String, banco: String = "Trade Republic", saldoCentimos: Long? = null) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, ?, 'DE', 'Cuenta inventada', NULL, 'EUR', ?, 'p1', NULL, ?, " +
                "NULL, NULL, 'activa', NULL, ?, NULL, 1, 'pruebas', 0)",
            arrayOf<Any?>(id, banco, titular, saldoCentimos, "hash-$id"),
        )
    }

    fun movimiento(
        cuenta: String,
        id: String,
        fecha: String,
        centimos: Long,
        categoria: String? = "inversion",
        descripcion: String = "",
        origenCategoria: String? = "auto",
    ) {
        sql.execSQL(
            "INSERT OR REPLACE INTO movements (account_id, id, date, amount_cents, description, counterparty, source, " +
                "category, category_source, pair_id, actualizado_en, origen, borrado) " +
                "VALUES (?, ?, ?, ?, ?, NULL, 'banco', ?, ?, NULL, 1, 'pruebas', 0)",
            arrayOf<Any?>(cuenta, id, fecha, centimos, descripcion, categoria, origenCategoria),
        )
    }

    fun descripcion(cuenta: String, id: String): String? =
        sql.query("SELECT description FROM movements WHERE account_id = ? AND id = ?", arrayOf<Any?>(cuenta, id)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun contar(tabla: String, condicion: String = "1"): Int =
        sql.query("SELECT COUNT(*) FROM $tabla WHERE $condicion").use { c -> c.moveToFirst(); c.getInt(0) }

    override fun close() = db.close()

    companion object {
        val WORLD = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
        val SP500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, null)

        fun plan(id: String, persona: Persona, isin: String?, centimos: Long, dia: Int, inicio: String) =
            Plan(id, persona, isin, Dinero(centimos), dia, LocalDate.parse(inicio), null, OrigenPlan.MANUAL)
    }
}
