package es.carteraconjunta.app.datos

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.datos.db.BaseDatos
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReparacionesTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private val sql get() = db.openHelper.writableDatabase
    private val ahora = 1_800_000_000_000L

    @After
    fun cerrar() = db.close()

    private fun movimiento(cuenta: String, id: String) = sql.execSQL(
        "INSERT INTO movements (account_id, id, date, amount_cents, description, source, actualizado_en, origen, borrado) " +
            "VALUES (?, ?, '2026-09-28', -3000, '', 'banco', 1, 'otro', 0)",
        arrayOf<Any>(cuenta, id),
    )

    private fun cuenta(id: String) = sql.execSQL(
        "INSERT INTO accounts (id, bank, country, name, currency, owner, connected_by, status, last_sync, " +
            "identification_hash, actualizado_en, origen, borrado) " +
            "VALUES (?, 'Banco inventado', 'ES', 'Cuenta', 'EUR', 'p1', 'p1', 'activa', ?, ?, 1, 'otro', 0)",
        arrayOf<Any>(id, ahora - 1000, "hash-$id"),
    )

    private fun contar(consulta: String): Int = sql.query(consulta).use { c -> c.moveToFirst(); c.getInt(0) }

    @Test
    fun quitaLosDuplicadosPorTransactionIdYFuerzaARelee90Dias() = runTest {
        cuenta("tr")
        cuenta("ibercaja")
        movimiento("tr", "tx:aaa")
        movimiento("tr", "tx:bbb")
        movimiento("tr", "h:0123")
        movimiento("ibercaja", "er:1")
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, source, actualizado_en, origen, borrado) " +
                "VALUES ('detectado-1', 'p1', NULL, 3000, 1, '2026-08-03', 'detectado', 1, 'otro', 0)",
        )
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, source, actualizado_en, origen, borrado) " +
                "VALUES ('mio', 'p1', 'IE00B5BMR087', 3000, 1, '2026-08-03', 'manual', 1, 'otro', 0)",
        )

        assertTrue(Reparaciones.quitarDuplicadosPorTransactionId(db, "este", ahora))

        assertEquals(2, contar("SELECT COUNT(*) FROM movements WHERE id LIKE 'tx:%' AND borrado = 1 AND origen = 'este'"))
        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE id = 'h:0123' AND borrado = 0"))
        assertEquals(1, contar("SELECT COUNT(*) FROM movements WHERE id = 'er:1' AND borrado = 0"))
        assertEquals(1, contar("SELECT COUNT(*) FROM accounts WHERE id = 'tr' AND last_sync < ${ahora - 88L * 24 * 3600 * 1000}"))
        assertEquals(1, contar("SELECT COUNT(*) FROM accounts WHERE id = 'ibercaja' AND last_sync = ${ahora - 1000}"))
        assertEquals(0, contar("SELECT COUNT(*) FROM plans WHERE id = 'detectado-1'"))
        assertEquals(1, contar("SELECT COUNT(*) FROM plans WHERE id = 'mio'"))
    }

    @Test
    fun sinDuplicadosNoHaceNada() = runTest {
        cuenta("ibercaja")
        movimiento("ibercaja", "er:1")
        assertFalse(Reparaciones.quitarDuplicadosPorTransactionId(db, "este", ahora))
        assertEquals(0, contar("SELECT COUNT(*) FROM movements WHERE borrado = 1"))
    }
}
