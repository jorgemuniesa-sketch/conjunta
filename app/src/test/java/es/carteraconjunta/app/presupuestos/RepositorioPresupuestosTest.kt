package es.carteraconjunta.app.presupuestos

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

/** Datos inventados: cuentas, importes y conceptos no son de nadie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioPresupuestosTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private var reloj = 1_000L
    private val movimientos = RepositorioMovimientos(db, { "movil-a" }, { reloj })
    private val repo = RepositorioPresupuestos(db, { "movil-a" }, { reloj++ }, movimientos)
    private val sql get() = db.openHelper.writableDatabase

    private val septiembre = YearMonth.of(2026, 9)
    private val octubre = YearMonth.of(2026, 10)

    @get:Rule
    val migraciones = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = ApplicationProvider.getApplicationContext<android.content.Context>().getDatabasePath("prueba-presupuestos.db"),
        driver = AndroidSQLiteDriver(),
        databaseClass = BaseDatos::class,
    )

    @After
    fun cerrar() = db.close()

    @Test
    fun guardaSellaYLeeElPresupuesto() = runTest {
        assertTrue(repo.guardar(Vista.CONJUNTA, Categoria.SUPERMERCADO, Dinero(40_000), septiembre))
        val fila = db.presupuestos().buscar("conjunta:supermercado:2026-09")!!
        assertEquals("conjunta", fila.scope)
        assertEquals("supermercado", fila.category)
        assertEquals(40_000L, fila.amountCents)
        assertEquals("2026-09", fila.desde)
        assertEquals("movil-a", fila.origen)
        assertTrue(fila.actualizadoEn >= 1_000L)
        val leido = repo.vigentes(Vista.CONJUNTA, septiembre).first().single()
        assertEquals(Categoria.SUPERMERCADO, leido.categoria)
        assertEquals(Dinero(40_000), leido.importe)
    }

    @Test
    fun noGuardaImportesNoPositivos() = runTest {
        assertFalse(repo.guardar(Vista.P1, null, Dinero.CERO, septiembre))
        assertFalse(repo.guardar(Vista.P1, null, Dinero(-1), septiembre))
        assertTrue(repo.presupuestos.first().isEmpty())
    }

    @Test
    fun unCambioValeDesdeSuMesYLosAnterioresConservanElSuyo() = runTest {
        repo.guardar(Vista.TOTAL, null, Dinero(100_000), septiembre)
        repo.guardar(Vista.TOTAL, null, Dinero(120_000), octubre)
        assertEquals(Dinero(100_000), repo.vigentes(Vista.TOTAL, septiembre).first().single().importe)
        assertEquals(Dinero(120_000), repo.vigentes(Vista.TOTAL, octubre).first().single().importe)

        // Guardar otra vez en septiembre anula el tramo de octubre: el nuevo vale desde septiembre en adelante.
        repo.guardar(Vista.TOTAL, null, Dinero(90_000), septiembre)
        assertEquals(Dinero(90_000), repo.vigentes(Vista.TOTAL, octubre).first().single().importe)
        assertTrue(db.presupuestos().buscar("total:todos:2026-10")!!.borrado)
    }

    @Test
    fun borrarEsUnaMarcaEnTodosLosTramos() = runTest {
        repo.guardar(Vista.P2, Categoria.RESTAURANTES, Dinero(10_000), septiembre)
        repo.guardar(Vista.P2, Categoria.RESTAURANTES, Dinero(12_000), octubre)
        repo.guardar(Vista.P2, Categoria.SALUD, Dinero(5_000), septiembre)
        assertEquals(2, repo.borrar(Vista.P2, Categoria.RESTAURANTES))
        assertEquals(listOf(Categoria.SALUD), repo.vigentes(Vista.P2, octubre).first().map { it.categoria })
        assertTrue(db.presupuestos().buscar("p2:restaurantes:2026-09")!!.borrado)
        // Volver a crearlo revive la misma fila (id determinista).
        repo.guardar(Vista.P2, Categoria.RESTAURANTES, Dinero(11_000), septiembre)
        assertFalse(db.presupuestos().buscar("p2:restaurantes:2026-09")!!.borrado)
    }

    @Test
    fun elProgresoSaleDeLosMovimientosDeLaVista() = runTest {
        cuenta("ibercaja", "conjunta")
        cuenta("tr-p1", "p1")
        movimiento("ibercaja", "m1", "2026-09-03", -12_000, "supermercado")
        movimiento("ibercaja", "m2", "2026-09-12", -20_000, "supermercado")
        movimiento("tr-p1", "m3", "2026-09-05", -50_000, "supermercado")
        movimiento("ibercaja", "m4", "2026-08-30", -99_000, "supermercado")
        movimiento("ibercaja", "m5", "2026-09-15", -30_000, "traspaso")
        repo.guardar(Vista.CONJUNTA, Categoria.SUPERMERCADO, Dinero(40_000), septiembre)
        repo.guardar(Vista.CONJUNTA, null, Dinero(30_000), septiembre)

        val progreso = repo.progreso(Vista.CONJUNTA, septiembre) { LocalDate.of(2026, 9, 15) }.first()
        assertEquals(listOf(null, Categoria.SUPERMERCADO), progreso.map { it.categoria })
        val total = progreso[0]
        assertEquals(Dinero(32_000), total.gastado)
        assertEquals(EstadoPresupuesto.ROJO, total.estado)
        val compra = progreso[1]
        assertEquals(Dinero(32_000), compra.gastado)
        assertEquals(80, compra.porcentaje)
        assertEquals(EstadoPresupuesto.AMBAR, compra.estado)
        assertEquals(16, compra.diasRestantes)
        assertEquals(Dinero(500), compra.ritmoDiario)
        assertTrue(compra.seVaAPasar)
    }

    @Test
    fun leeYValidaLosImportesEscritos() {
        assertEquals(Dinero(35_000), RepositorioPresupuestos.leerImporte("350"))
        assertEquals(Dinero(35_050), RepositorioPresupuestos.leerImporte(" 350,5 € "))
        assertEquals(Dinero(35_055), RepositorioPresupuestos.leerImporte("350.55"))
        assertNull(RepositorioPresupuestos.leerImporte("0"))
        assertNull(RepositorioPresupuestos.leerImporte("-3"))
        assertNull(RepositorioPresupuestos.leerImporte("3,555"))
        assertNull(RepositorioPresupuestos.leerImporte("1e5"))
        assertNull(RepositorioPresupuestos.leerImporte(""))
        assertEquals("350", RepositorioPresupuestos.textoImporte(Dinero(35_000)))
        assertEquals("350,05", RepositorioPresupuestos.textoImporte(Dinero(35_005)))
    }

    @Test
    fun unaFilaDeOtraVersionSeSalta() = runTest {
        sql.execSQL(
            "INSERT INTO budgets (id, scope, category, amount_cents, desde, actualizado_en, origen, borrado) " +
                "VALUES ('raro', 'nadie', 'supermercado', 100, '2026-09', 1, 'movil-b', 0)",
        )
        assertTrue(repo.presupuestos.first().isEmpty())
    }

    @Test
    fun laMigracionDe1A2CreaBudgetsSinTocarLoDemas() {
        migraciones.createDatabase(1).apply {
            execSQL("INSERT INTO people (id, name, actualizado_en, origen, borrado) VALUES ('p1', 'Ana Inventada', 1, 'movil-a', 0)")
            close()
        }
        val conexion = migraciones.runMigrationsAndValidate(2, listOf(BaseDatos.MIGRACION_1_2))
        conexion.prepare("SELECT name FROM people WHERE id = 'p1'").use {
            assertTrue(it.step())
            assertEquals("Ana Inventada", it.getText(0))
        }
        conexion.prepare("SELECT COUNT(*) FROM budgets").use {
            assertTrue(it.step())
            assertEquals(0L, it.getLong(0))
        }
        conexion.close()
    }

    private fun cuenta(id: String, titular: String) {
        sql.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES (?, 'Banco Inventado', 'ES', ?, NULL, 'EUR', ?, 'p1', NULL, " +
                "NULL, NULL, NULL, 'activa', NULL, ?, NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(id, "Cuenta $id", titular, "hash-$id"),
        )
    }

    private fun movimiento(cuenta: String, id: String, fecha: String, centimos: Long, categoria: String) {
        sql.execSQL(
            "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                "category_source, pair_id, actualizado_en, origen, borrado) VALUES (?, ?, ?, ?, 'Concepto inventado', " +
                "NULL, 'banco', ?, 'manual', NULL, 1, 'movil-a', 0)",
            arrayOf<Any>(cuenta, id, fecha, centimos, categoria),
        )
    }
}
