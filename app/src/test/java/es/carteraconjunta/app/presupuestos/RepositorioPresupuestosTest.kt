package es.carteraconjunta.app.presupuestos

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.carteraconjunta.app.analisis.RepositorioAnalisis
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.EstadoPresupuesto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    // El ámbito solo lo usan los flujos del análisis, que aquí no se piden: los presupuestos leen su resumen.
    private val analisis = RepositorioAnalisis(db, CoroutineScope(Dispatchers.Unconfined)) { LocalDate.of(2026, 9, 15) }
    private val repo = RepositorioPresupuestos(db, { "movil-a" }, { reloj++ }, movimientos, analisis)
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
    fun laPrevisionEsLaDelAnalisisConLaMediaDeLosMesesPrevios() = runTest {
        cuenta("ibercaja", "conjunta")
        // Agosto: 600 € de gasto, 450 de supermercado. Septiembre, a día 10: 100 €, 60 de supermercado.
        movimiento("ibercaja", "a1", "2026-08-03", -45_000, "supermercado")
        movimiento("ibercaja", "a2", "2026-08-20", -15_000, "hogar")
        movimiento("ibercaja", "s1", "2026-09-01", -6_000, "supermercado")
        movimiento("ibercaja", "s2", "2026-09-05", -4_000, "restaurantes")
        repo.guardar(Vista.CONJUNTA, null, Dinero(40_000), septiembre)
        repo.guardar(Vista.CONJUNTA, Categoria.SUPERMERCADO, Dinero(30_000), septiembre)
        repo.guardar(Vista.CONJUNTA, Categoria.RESTAURANTES, Dinero(5_000), septiembre)
        val dia10 = LocalDate.of(2026, 9, 10)

        val (total, supermercado, restaurantes) = repo.progreso(Vista.CONJUNTA, septiembre) { dia10 }.first()
        // Gasto total: 100 € + 600 € × 20/30 = 500 €. Al ritmo del mes serían 300 € y no avisaría.
        assertEquals(Dinero(10_000), total.gastado)
        assertEquals(Dinero(50_000), total.proyeccion)
        assertTrue(total.seVaAPasar)
        // Es la misma cifra que enseña el análisis del mes.
        val delAnalisis = RepositorioAnalisis(db, backgroundScope) { dia10 }.calcular(Vista.CONJUNTA, septiembre)
        assertEquals(delAnalisis.acumulado.proyeccion!!.estimada, total.proyeccion)
        assertEquals(delAnalisis.resumen, analisis.resumen(Vista.CONJUNTA, septiembre, dia10))
        // Supermercado, con su media: 60 € + 450 € × 20/30 = 360 €.
        assertEquals(Dinero(36_000), supermercado.proyeccion)
        assertTrue(supermercado.seVaAPasar)
        // Restaurantes no tuvo gasto en agosto: sin media, al ritmo del mes (40 € en 10 días son 120 €).
        assertEquals(Dinero(12_000), restaurantes.proyeccion)
        assertTrue(restaurantes.seVaAPasar)

        // En un mes ya cerrado no hay nada que prever.
        val cerrado = repo.progreso(Vista.CONJUNTA, septiembre) { LocalDate.of(2026, 10, 2) }.first()
        assertEquals(listOf(Dinero(10_000), Dinero(6_000), Dinero(4_000)), cerrado.map { it.proyeccion })
        assertTrue(cerrado.none { it.seVaAPasar })
    }

    @Test
    fun leeYValidaLosImportesEscritos() {
        assertEquals(Dinero(35_000), RepositorioPresupuestos.leerImporte("350"))
        assertEquals(Dinero(35_050), RepositorioPresupuestos.leerImporte(" 350,5\u00A0€ "))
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

    @Test
    fun elPresupuestoDelDiaADiaSeGuardaAparteDelTotal() = runTest {
        repo.guardar(Vista.TOTAL, null, Dinero(200_000), septiembre)
        assertTrue(repo.guardar(Vista.TOTAL, null, Dinero(90_000), septiembre, diaADia = true))
        val fila = db.presupuestos().buscar("total:dia_a_dia:2026-09")!!
        assertEquals("dia_a_dia", fila.category)
        val vigentes = repo.vigentes(Vista.TOTAL, octubre).first()
        assertEquals(listOf(false, true), vigentes.map { it.diaADia })
        assertEquals(listOf(Dinero(200_000), Dinero(90_000)), vigentes.map { it.importe })
        // Quitarlo deja el del total.
        assertEquals(1, repo.borrar(Vista.TOTAL, null, diaADia = true))
        assertEquals(listOf(Dinero(200_000)), repo.vigentes(Vista.TOTAL, octubre).first().map { it.importe })
        // El progreso de los presupuestos (destacados, avisos, «Este mes») no lo cuenta nunca como gasto total.
        repo.guardar(Vista.TOTAL, null, Dinero(90_000), septiembre, diaADia = true)
        assertEquals(listOf(null), repo.progreso(Vista.TOTAL, septiembre) { LocalDate.of(2026, 9, 15) }.first().map { it.categoria })
    }

    @Test
    fun elGastoDelDiaADiaDejaFueraLosRecibosYSeMideConSuPresupuesto() = runTest {
        cuenta("ibercaja", "conjunta")
        movimiento("ibercaja", "alquiler", "2026-09-01", -80_000, "vivienda")
        movimiento("ibercaja", "compra", "2026-09-05", -12_000, "supermercado")
        movimiento("ibercaja", "cena", "2026-09-12", -4_000, "restaurantes")
        repo.guardar(Vista.CONJUNTA, null, Dinero(30_000), septiembre, diaADia = true)
        val alquiler = es.carteraconjunta.core.analisis.Recibo(
            id = "r", idBase = "r", idConDia = "r", cuentaId = "ibercaja", clave = "alquiler", nombre = "ALQUILER", categoria = Categoria.VIVIENDA,
            segunElBanco = null, cadaMeses = 1, dia = 1, importe = Dinero(80_000), variable = false,
            cobros = listOf(es.carteraconjunta.core.analisis.CobroRecibo(LocalDate.of(2026, 9, 1), Dinero(80_000), "alquiler")),
            siguiente = LocalDate.of(2026, 10, 1), alMes = Dinero(80_000), alAno = Dinero(960_000), cambio = null,
            cambioReciente = false, estado = es.carteraconjunta.core.analisis.EstadoRecibo.ACTIVO, retrasado = false,
        )
        val recibos = kotlinx.coroutines.flow.flowOf(mapOf(Vista.CONJUNTA to RecibosDeLaVista(listOf(alquiler), emptySet())))
        val diaADia = RepositorioDiaADia(movimientos, repo.presupuestos, recibos) { LocalDate.of(2026, 9, 15) }
        val gasto = diaADia.gasto(Vista.CONJUNTA, septiembre).first()
        assertEquals(Dinero(16_000), gasto.gastado)
        assertEquals(Dinero(80_000), gasto.recibos)
        assertEquals(Dinero(14_000), gasto.restante)
        // 140 € entre los 16 días que quedan: 8,75 € al día.
        assertEquals(Dinero(875), gasto.ritmoDiario)
        val desglose = diaADia.desglose(Vista.CONJUNTA, septiembre).first()
        assertEquals(listOf("cena", "compra"), desglose.desglose.movimientos(es.carteraconjunta.core.analisis.CifraDelMes.GASTOS).map { it.id })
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
