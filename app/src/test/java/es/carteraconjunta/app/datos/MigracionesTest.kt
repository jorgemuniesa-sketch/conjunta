package es.carteraconjunta.app.datos

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.carteraconjunta.app.bancos.RepositorioBancos
import es.carteraconjunta.app.cartera.RepositorioCartera
import es.carteraconjunta.app.cartera.RepositorioPanel
import es.carteraconjunta.app.cartera.aModelo
import es.carteraconjunta.app.datos.db.AjusteCompartidoE
import es.carteraconjunta.app.datos.db.AjusteParejaE
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.CompraE
import es.carteraconjunta.app.datos.db.CuadreE
import es.carteraconjunta.app.datos.db.FotoE
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.app.datos.db.ObjetivoE
import es.carteraconjunta.app.movimientos.RepositorioMovimientos
import es.carteraconjunta.app.objetivos.RepositorioObjetivos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.objetivos.IconoObjetivo
import es.carteraconjunta.core.objetivos.Objetivo
import es.carteraconjunta.core.objetivos.QueCuenta
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Las migraciones de la base de datos, desde los esquemas guardados en `app/schemas`. Datos inventados.
 *
 * Cada migración se prueba dos veces: contra el esquema exportado de la versión nueva y abriendo la base como la abre
 * la app, que es donde Room comprueba que las tablas migradas son las que esperan las entidades.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigracionesTest {

    private val contexto = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val migraciones = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = contexto.getDatabasePath(NOMBRE),
        driver = AndroidSQLiteDriver(),
        databaseClass = BaseDatos::class,
    )

    private fun compra(movimiento: String, persona: String, asignada: String = "plan", borrado: Int = 0) =
        "INSERT INTO purchases (movement_id, person, isin, plan_id, date, amount_cents, price, price_date, shares, " +
            "assigned_by, actualizado_en, origen, borrado) VALUES ('$movimiento', '$persona', 'IE00INVENTADO1', " +
            "'plan-inventado', '2026-09-08', 5000, '100', '2026-09-08', '0.500000', '$asignada', 10, 'movil-a', $borrado)"

    private fun crearVersion2() {
        migraciones.createDatabase(2).apply {
            execSQL(compra("h:mismo-dia-mismo-importe", "p1"))
            execSQL(compra("er:REF-2", "p2", asignada = "manual"))
            execSQL(compra("er:REF-3", "p1", borrado = 1))
            // Una fila que no es de ninguna persona (la dejaría un móvil con la versión anterior al recibir de uno nuevo).
            execSQL(compra("[\"p1\",\"er:REF-9\"]", ""))
            execSQL("INSERT INTO people (id, name, actualizado_en, origen, borrado) VALUES ('p1', 'Ana Inventada', 1, 'movil-a', 0)")
            close()
        }
    }

    @Test
    fun deLaVersion2ALa3ElEsquemaEsElExportado() {
        crearVersion2()
        val conexion = migraciones.runMigrationsAndValidate(3, listOf(BaseDatos.MIGRACION_2_3))
        conexion.prepare("SELECT COUNT(*) FROM purchases").use {
            assertTrue(it.step())
            assertEquals(3L, it.getLong(0))
        }
        conexion.prepare("SELECT name FROM people WHERE id = 'p1'").use {
            assertTrue(it.step())
            assertEquals("Ana Inventada", it.getText(0))
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion2YConservaLasCompras() = runTest {
        crearVersion2()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.cartera()
            // Pasa por todas las migraciones que hay desde la 2.
            assertEquals(10, db.openHelper.writableDatabase.version)
            val deP1 = dao.compra("p1", "h:mismo-dia-mismo-importe")!!
            assertEquals("plan-inventado", deP1.planId)
            assertEquals("0.500000", deP1.shares)
            assertEquals("manual", dao.compra("p2", "er:REF-2")!!.assignedBy)
            assertTrue(dao.compra("p1", "er:REF-3")!!.borrado)
            assertEquals(2, dao.leerCompras().size)
            assertNull(dao.compra("", "[\"p1\",\"er:REF-9\"]"))

            // Con la clave nueva, la misma inversión el mismo día en la cuenta de la otra persona tiene su propia compra.
            dao.guardarCompras(listOf(deP1.copy(person = "p2", planId = "plan-de-p2", actualizadoEn = 20)))
            assertEquals("plan-inventado", dao.compra("p1", "h:mismo-dia-mismo-importe")!!.planId)
            assertEquals("plan-de-p2", dao.compra("p2", "h:mismo-dia-mismo-importe")!!.planId)
            assertEquals(3, dao.leerCompras().size)
            assertEquals(listOf<CompraE>(), dao.leerCompras().filter { it.person !in setOf("p1", "p2") })
        } finally {
            db.close()
        }
    }

    /** Una cuenta como las de la versión 3: sin las columnas de la hora y el móvil del último cambio de alias o titular. */
    private fun cuenta(id: String, alias: String?, titular: String) =
        "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, balance_cents, " +
            "balance_date, consent_until, status, last_sync, identification_hash, psu_headers, actualizado_en, origen, borrado) " +
            "VALUES ('$id', 'Banco Inventado', 'ES', 'Cuenta $id', '4321', 'EUR', '$titular', 'p1', " +
            (if (alias == null) "NULL" else "'$alias'") +
            ", 123456, '2026-10-01', NULL, 'activa', 50, 'hash-$id', NULL, 60, 'movil-a', 0)"

    private fun crearVersion3() {
        migraciones.createDatabase(3).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(cuenta("cta-2", null, "p2"))
            execSQL(compra("h:mismo-dia-mismo-importe", "p1"))
            close()
        }
    }

    @Test
    fun deLaVersion3ALa4ElEsquemaEsElExportado() {
        crearVersion3()
        val conexion = migraciones.runMigrationsAndValidate(4, listOf(BaseDatos.MIGRACION_3_4))
        // Las cuentas siguen como estaban y empiezan sin sello de ajustes: nadie ha cambiado el alias ni el titular aparte.
        conexion.prepare("SELECT alias, owner, balance_cents, actualizado_en, ajustes_en, ajustes_origen FROM accounts ORDER BY id").use {
            assertTrue(it.step())
            assertEquals("Casa", it.getText(0))
            assertEquals("conjunta", it.getText(1))
            assertEquals(123456L, it.getLong(2))
            assertEquals(60L, it.getLong(3))
            assertEquals(0L, it.getLong(4))
            assertEquals("", it.getText(5))
            assertTrue(it.step())
            assertTrue(it.isNull(0))
            assertEquals("p2", it.getText(1))
            assertEquals(0L, it.getLong(4))
            assertEquals("", it.getText(5))
        }
        // Quien inserta sin las columnas nuevas (una exportación de antes, las pruebas) obtiene los valores por defecto.
        conexion.execSQL(cuenta("cta-3", null, "p1"))
        conexion.prepare("SELECT COUNT(*) FROM accounts WHERE ajustes_en = 0 AND ajustes_origen = ''").use {
            assertTrue(it.step())
            assertEquals(3L, it.getLong(0))
        }
        conexion.prepare("SELECT COUNT(*) FROM purchases").use {
            assertTrue(it.step())
            assertEquals(1L, it.getLong(0))
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion3YConservaLasCuentas() = runTest {
        crearVersion3()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.bancos()
            assertEquals(10, db.openHelper.writableDatabase.version)
            assertEquals(2, dao.leerCuentas().size)
            val antes = dao.cuenta("cta-1")!!
            assertEquals("Casa", antes.alias)
            assertEquals("conjunta", antes.owner)
            assertEquals(123456L, antes.balanceCents)
            assertEquals(0L, antes.ajustesEn)
            assertEquals("", antes.ajustesOrigen)
            assertNull(dao.cuenta("cta-2")!!.alias)

            // Con la versión nueva, cambiar el alias sella solo los ajustes; lo del banco conserva su hora y su móvil.
            RepositorioBancos(db, { "movil-b" }, { 100L }).cambiarAlias("cta-1", "Nómina")
            assertEquals(antes.copy(alias = "Nómina", ajustesEn = 100, ajustesOrigen = "movil-b"), dao.cuenta("cta-1"))
        } finally {
            db.close()
        }
    }

    /** Una base de la versión 4, con datos en las tablas que ya había, entre ellas una foto de las que no viajaban. */
    private fun crearVersion4() {
        migraciones.createDatabase(4).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL("UPDATE accounts SET ajustes_en = 77, ajustes_origen = 'movil-b' WHERE id = 'cta-1'")
            execSQL(compra("h:mismo-dia-mismo-importe", "p1"))
            execSQL(
                "INSERT INTO budgets (id, scope, category, amount_cents, desde, actualizado_en, origen, borrado) " +
                    "VALUES ('total:todos:2026-09', 'total', 'todos', 260000, '2026-09', 30, 'movil-a', 0)",
            )
            execSQL(
                "INSERT INTO snapshots (date, portfolio_value_cents, invested_cents, p1_value_cents, p2_value_cents, cash_cents, estimated) " +
                    "VALUES ('2026-07-03', 1000000, 900000, 600000, 400000, 123456, 0)",
            )
            close()
        }
    }

    @Test
    fun deLaVersion4ALa5ElEsquemaEsElExportado() {
        crearVersion4()
        val conexion = migraciones.runMigrationsAndValidate(5, listOf(BaseDatos.MIGRACION_4_5))
        // La tabla nueva está y vacía, y admite un objetivo con y sin fecha y con y sin cuenta.
        conexion.prepare("SELECT COUNT(*) FROM goals").use {
            assertTrue(it.step())
            assertEquals(0L, it.getLong(0))
        }
        conexion.execSQL(
            "INSERT INTO goals (id, name, target_cents, deadline, scope, counts, account_id, icon, created_at, actualizado_en, origen, borrado) " +
                "VALUES ('obj-1', 'Entrada del piso', 6000000, '2028-06-30', 'total', 'todo', NULL, 'casa', 10, 10, 'movil-a', 0), " +
                "('obj-2', 'Colchón', 1200000, NULL, 'conjunta', 'cuenta', 'cta-1', 'colchon', 11, 12, 'movil-a', 1)",
        )
        conexion.prepare("SELECT name, target_cents, deadline, account_id, borrado FROM goals ORDER BY id").use {
            assertTrue(it.step())
            assertEquals("Entrada del piso", it.getText(0))
            assertEquals(6_000_000L, it.getLong(1))
            assertEquals("2028-06-30", it.getText(2))
            assertTrue(it.isNull(3))
            assertTrue(it.step())
            assertTrue(it.isNull(2))
            assertEquals("cta-1", it.getText(3))
            assertEquals(1L, it.getLong(4))
        }
        // La de los acuerdos de la pareja también está y vacía, y admite un ajuste vivo y uno quitado.
        conexion.prepare("SELECT COUNT(*) FROM pair_settings").use {
            assertTrue(it.step())
            assertEquals(0L, it.getLong(0))
        }
        conexion.execSQL(
            "INSERT INTO pair_settings (id, value, actualizado_en, origen, borrado) " +
                "VALUES ('reparto', '60', 10, 'movil-a', 0), ('palabra:taller', 'p1', 11, 'movil-b', 1)",
        )
        conexion.prepare("SELECT id, value, borrado FROM pair_settings ORDER BY id").use {
            assertTrue(it.step())
            assertEquals("palabra:taller", it.getText(0))
            assertEquals(1L, it.getLong(2))
            assertTrue(it.step())
            assertEquals("60", it.getText(1))
        }
        // La foto que había conserva sus cifras y gana las columnas con las que viaja: sin hora, sin origen y viva.
        conexion.prepare("SELECT cash_cents, actualizado_en, origen, borrado FROM snapshots WHERE date = '2026-07-03'").use {
            assertTrue(it.step())
            assertEquals(123_456L, it.getLong(0))
            assertEquals(0L, it.getLong(1))
            assertEquals("", it.getText(2))
            assertEquals(0L, it.getLong(3))
        }
        // Lo demás sigue como estaba.
        conexion.prepare("SELECT alias, ajustes_en, ajustes_origen FROM accounts").use {
            assertTrue(it.step())
            assertEquals("Casa", it.getText(0))
            assertEquals(77L, it.getLong(1))
            assertEquals("movil-b", it.getText(2))
        }
        for (tabla in listOf("purchases", "budgets", "snapshots")) {
            conexion.prepare("SELECT COUNT(*) FROM $tabla").use {
                assertTrue(it.step())
                assertEquals(tabla, 1L, it.getLong(0))
            }
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion4YGuardaObjetivos() = runTest {
        crearVersion4()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            // Los datos de antes siguen ahí.
            assertEquals("Casa", db.bancos().cuenta("cta-1")!!.alias)
            assertEquals(260_000L, db.presupuestos().buscar("total:todos:2026-09")!!.amountCents)
            assertEquals(1, db.cartera().leerCompras().size)
            assertEquals(FotoE("2026-07-03", 1_000_000, 900_000, 600_000, 400_000, 123_456, false), db.cartera().foto("2026-07-03"))

            // La primera foto que hace este móvil sella como suya la que había, para que viaje al otro.
            var reloj = 50L
            val panel = RepositorioPanel(db, { "movil-b" }, { reloj++ }) { Instant.parse("2026-10-02T10:00:00Z") }
            assertEquals(LocalDate.of(2026, 10, 2), panel.hacerFoto()!!.fecha)
            assertEquals(
                listOf("2026-07-03" to 50L, "2026-10-02" to 51L),
                db.cartera().fotos().first().map { it.date to it.actualizadoEn },
            )
            assertEquals(setOf("movil-b"), db.cartera().fotos().first().map { it.origen }.toSet())

            // La tabla de los acuerdos de la versión 2 sigue y admite filas: viajan entre los móviles como cualquier otra.
            db.pareja().guardar(AjusteParejaE("palabra:talleres", "p1", 60, "movil-b"))
            assertEquals(listOf("palabra:talleres"), db.pareja().leer().map { it.id })

            // Y la tabla nueva se usa como la usa la app: crear, leer y borrar con marca.
            val repo = RepositorioObjetivos(db, { "movil-b" }, { 100L }, RepositorioPanel(db, { "movil-b" }, { 100L }))
            assertEquals(emptyList<Objetivo>(), repo.objetivos.first())
            val objetivo = Objetivo(
                "obj-1", "Entrada del piso", Dinero(6_000_000), LocalDate.of(2028, 6, 30), Vista.CONJUNTA, QueCuenta.CUENTA, "cta-1",
                IconoObjetivo.CASA, 99,
            )
            repo.guardar(objetivo)
            assertEquals(listOf(objetivo), repo.objetivos.first())
            assertEquals(
                ObjetivoE("obj-1", "Entrada del piso", 6_000_000, "2028-06-30", "conjunta", "cuenta", "cta-1", "casa", 99, 100, "movil-b"),
                db.objetivos().buscar("obj-1"),
            )
            assertTrue(repo.borrar("obj-1"))
            assertEquals(emptyList<Objetivo>(), repo.objetivos.first())
            assertTrue(db.objetivos().buscar("obj-1")!!.borrado)
        } finally {
            db.close()
        }
    }

    /** Una base de la versión 5, con cuentas, una partida, una compra deducida y una foto. */
    private fun crearVersion5() {
        migraciones.createDatabase(5).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(
                "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, balance_cents, " +
                    "balance_date, consent_until, status, last_sync, identification_hash, psu_headers, actualizado_en, origen, borrado, " +
                    "ajustes_en, ajustes_origen) VALUES ('tr-1', 'Trade Republic', 'ES', 'Efectivo', NULL, 'EUR', 'p1', 'p1', 'Bolsa', " +
                    "50000, '2026-10-01', NULL, 'activa', 50, 'hash-tr-1', NULL, 60, 'movil-a', 0, 77, 'movil-b')",
            )
            execSQL(
                "INSERT INTO holdings (person, isin, shares, avg_price, as_of, source, actualizado_en, origen, borrado) " +
                    "VALUES ('p1', 'IE00B4L5Y983', '10', '90', '2026-09-01', 'manual', 10, 'movil-a', 0)",
            )
            execSQL(compra("h:una-compra", "p1"))
            execSQL(
                "INSERT INTO snapshots (date, portfolio_value_cents, invested_cents, p1_value_cents, p2_value_cents, cash_cents, " +
                    "estimated, actualizado_en, origen, borrado) VALUES ('2026-07-03', 1000000, 900000, 600000, 400000, 123456, 0, 5, 'movil-a', 0)",
            )
            close()
        }
    }

    @Test
    fun deLaVersion5ALa6ElEsquemaEsElExportado() {
        crearVersion5()
        val conexion = migraciones.runMigrationsAndValidate(6, listOf(BaseDatos.MIGRACION_5_6))
        // La tabla de los cuadres está y vacía, y admite un cuadre con y sin precio medio, y uno borrado.
        conexion.prepare("SELECT COUNT(*) FROM share_checks").use {
            assertTrue(it.step())
            assertEquals(0L, it.getLong(0))
        }
        conexion.execSQL(
            "INSERT INTO share_checks (person, isin, date, shares, avg_price, actualizado_en, origen, borrado) VALUES " +
                "('p1', 'IE00B4L5Y983', '2026-10-04', '147.1016', NULL, 10, 'movil-a', 0), " +
                "('p1', 'IE00B4L5Y983', '2026-10-11', '147.6021', '90.1234', 11, 'movil-a', 0), " +
                "('p2', 'IE00B4L5Y983', '2026-10-04', '3', NULL, 12, 'movil-b', 1)",
        )
        conexion.prepare("SELECT date, shares, avg_price, borrado FROM share_checks ORDER BY person, date").use {
            assertTrue(it.step())
            assertEquals("147.1016", it.getText(1))
            assertTrue(it.isNull(2))
            assertTrue(it.step())
            assertEquals("2026-10-11", it.getText(0))
            assertEquals("90.1234", it.getText(2))
            assertTrue(it.step())
            assertEquals(1L, it.getLong(3))
        }
        // Las cuentas que había no dicen si son solo para invertir, y conservan su alias y su sello de ajustes.
        conexion.prepare("SELECT id, alias, ajustes_en, ajustes_origen, invest_only FROM accounts ORDER BY id").use {
            assertTrue(it.step())
            assertEquals("cta-1", it.getText(0))
            assertTrue(it.isNull(4))
            assertTrue(it.step())
            assertEquals("Bolsa", it.getText(1))
            assertEquals(77L, it.getLong(2))
            assertEquals("movil-b", it.getText(3))
            assertTrue(it.isNull(4))
        }
        conexion.execSQL("UPDATE accounts SET invest_only = 0 WHERE id = 'tr-1'")
        // Lo demás sigue como estaba.
        for (tabla in listOf("holdings", "purchases", "snapshots")) {
            conexion.prepare("SELECT COUNT(*) FROM $tabla").use {
                assertTrue(it.step())
                assertEquals(tabla, 1L, it.getLong(0))
            }
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion5YGuardaCuadres() = runTest {
        crearVersion5()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            // Los datos de antes siguen ahí.
            assertEquals("10", db.cartera().participaciones().single().shares)
            assertEquals(1, db.cartera().leerCompras().size)
            assertEquals(123_456L, db.cartera().foto("2026-07-03")!!.cashCents)
            // Las cuentas no dicen nada: con las dos también se paga, la de Trade Republic incluida.
            val cuentas = db.cartera().leerCuentas().mapNotNull { it.aModelo() }.associateBy { it.id }
            assertNull(cuentas.getValue("tr-1").soloInversion)
            assertFalse(cuentas.getValue("tr-1").paraInvertir)
            assertFalse(cuentas.getValue("cta-1").paraInvertir)

            // Un cuadre se guarda, se lee y se borra con marca, como los usa la app.
            val repo = RepositorioCartera(db, { "movil-b" }, { 100L })
            val cuadre = Cuadre(Persona.P1, "IE00B4L5Y983", LocalDate.of(2026, 10, 4), BigDecimal("147.1016"), BigDecimal("90.12"))
            repo.guardarCuadres(listOf(cuadre))
            assertEquals(listOf(cuadre), repo.cuadres.first())
            assertEquals(
                CuadreE("p1", "IE00B4L5Y983", "2026-10-04", "147.1016", "90.12", 100, "movil-b"),
                db.cartera().cuadre("p1", "IE00B4L5Y983", "2026-10-04"),
            )
            // El del mismo día se sustituye.
            repo.guardarCuadres(listOf(cuadre.copy(participaciones = BigDecimal("147.2"), precioMedio = null)))
            assertEquals(listOf(BigDecimal("147.2")), repo.cuadres.first().map { it.participaciones })
            repo.borrarCuadre(cuadre)
            assertEquals(emptyList<Cuadre>(), repo.cuadres.first())
            assertTrue(db.cartera().cuadre("p1", "IE00B4L5Y983", "2026-10-04")!!.borrado)

            // Decir que con la cuenta también se paga lleva su sello de ajustes y no toca lo del banco.
            val bancos = RepositorioBancos(db, { "movil-b" }, { 200L })
            bancos.cambiarSoloInversion("tr-1", false)
            val fila = db.bancos().cuenta("tr-1")!!
            assertEquals(false, fila.investOnly)
            assertEquals(200L, fila.ajustesEn)
            assertEquals("movil-b", fila.ajustesOrigen)
            assertEquals(60L, fila.actualizadoEn)
            assertEquals("Bolsa", fila.alias)
        } finally {
            db.close()
        }
    }

    /** Una base de la versión 6, con una cuenta, un movimiento categorizado y un cuadre. */
    private fun crearVersion6() {
        migraciones.createDatabase(6).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(
                "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
                    "category_source, pair_id, actualizado_en, origen, borrado) VALUES ('cta-1', 'm1', '2026-10-02', -4550, " +
                    "'MERCADONA VALENCIA', NULL, 'banco', 'supermercado', 'regla', NULL, 10, 'movil-a', 0)",
            )
            execSQL(
                "INSERT INTO share_checks (person, isin, date, shares, avg_price, actualizado_en, origen, borrado) VALUES " +
                    "('p1', 'IE00B4L5Y983', '2026-10-04', '147.1016', NULL, 10, 'movil-a', 0)",
            )
            close()
        }
    }

    @Test
    fun deLaVersion6ALa7ElEsquemaEsElExportado() {
        crearVersion6()
        val conexion = migraciones.runMigrationsAndValidate(7, listOf(BaseDatos.MIGRACION_6_7))
        // Las dos tablas nuevas están y vacías.
        for (tabla in listOf("movement_notes", "shared_settings")) {
            conexion.prepare("SELECT COUNT(*) FROM $tabla").use {
                assertTrue(it.step())
                assertEquals(tabla, 0L, it.getLong(0))
            }
        }
        // El movimiento sigue como estaba, y los datos nuevos del banco empiezan sin valor.
        conexion.prepare("SELECT description, category, category_source, actualizado_en, bank_code, mcc FROM movements").use {
            assertTrue(it.step())
            assertEquals("MERCADONA VALENCIA", it.getText(0))
            assertEquals("supermercado", it.getText(1))
            assertEquals("regla", it.getText(2))
            assertEquals(10L, it.getLong(3))
            assertTrue(it.isNull(4))
            assertTrue(it.isNull(5))
        }
        conexion.execSQL("UPDATE movements SET bank_code = 'PMNT/CCRD: Pago con tarjeta', mcc = '5411' WHERE id = 'm1'")
        // Las filas nuevas caben: una nota con dos etiquetas y un ajuste compartido.
        conexion.execSQL(
            "INSERT INTO movement_notes (account_id, movement_id, note, tags, actualizado_en, origen, borrado) VALUES " +
                "('cta-1', 'm1', 'Compra de la semana', 'casa\nsemana', 20, 'movil-a', 0)",
        )
        conexion.execSQL(
            "INSERT INTO shared_settings (id, value, actualizado_en, origen, borrado) VALUES " +
                "('recibos.oculto:luz', '1', 23, 'movil-a', 0)",
        )
        conexion.prepare("SELECT tags FROM movement_notes").use {
            assertTrue(it.step())
            assertEquals("casa\nsemana", it.getText(0))
        }
        // Lo demás sigue como estaba.
        for (tabla in listOf("accounts", "share_checks")) {
            conexion.prepare("SELECT COUNT(*) FROM $tabla").use {
                assertTrue(it.step())
                assertEquals(tabla, 1L, it.getLong(0))
            }
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion6YGuardaLoNuevo() = runTest {
        crearVersion6()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            // El movimiento de antes sigue ahí, sin datos nuevos del banco.
            val movimiento = db.movimientos().buscarMovimiento("cta-1", "m1")!!
            assertEquals("supermercado", movimiento.category)
            assertNull(movimiento.bankCode)
            assertNull(movimiento.mcc)

            // Un ajuste compartido se guarda con su sello, se lee y se quita con marca.
            val ajustes = AjustesCompartidos(db, backgroundScope, { "movil-b" }, { 300L })
            assertEquals(emptyMap<String, String>(), ajustes.esperar())
            ajustes.guardar("recibos.oculto:luz", "1")
            ajustes.asentar()
            assertEquals(
                AjusteCompartidoE("recibos.oculto:luz", "1", 300, "movil-b"),
                db.ajustesCompartidos().buscar("recibos.oculto:luz"),
            )
            assertEquals("1", ajustes.valor("recibos.oculto:luz").first())
            assertEquals(mapOf("luz" to "1"), ajustes.conPrefijo("recibos.oculto:").first())
            ajustes.quitar("recibos.oculto:luz")
            ajustes.asentar()
            assertTrue(db.ajustesCompartidos().buscar("recibos.oculto:luz")!!.borrado)
            assertNull(ajustes.valor("recibos.oculto:luz").first())

            // Una nota se guarda y se lee con el DAO de su módulo.
            val nota = NotaMovimientoE("cta-1", "m1", "Compra de la semana", "casa\nsemana", 400, "movil-b")
            db.notas().guardar(nota)
            assertEquals(listOf(nota), db.notas().leer())
        } finally {
            db.close()
        }
    }

    // ---- Versión 8: todas las categorías ----

    private fun movimiento7(id: String, centimos: Long, texto: String, categoria: String, origen: String) =
        "INSERT INTO movements (account_id, id, date, amount_cents, description, counterparty, source, category, " +
            "category_source, pair_id, actualizado_en, origen, borrado, bank_code, mcc) VALUES ('cta-1', '$id', '2026-10-02', " +
            "$centimos, '$texto', NULL, 'banco', '$categoria', '$origen', NULL, 10, 'movil-a', 0, NULL, NULL)"

    private fun regla7(id: String, palabra: String, categoria: String, prioridad: Int, actualizadoEn: Long = 0, borrado: Int = 0) =
        "INSERT INTO category_rules (id, keyword, category, priority, actualizado_en, origen, borrado) VALUES " +
            "('$id', '$palabra', '$categoria', $prioridad, $actualizadoEn, 'movil-a', $borrado)"

    /**
     * Una base de la versión 7 como la deja la tercera tanda: movimientos categorizados con las categorías de antes
     * (hoteles en transporte, la luz en hogar, el gimnasio en salud, la ropa en compras…), uno puesto a mano, palabras de
     * fábrica con las prioridades de antes, palabras vuestras y presupuestos.
     */
    private fun crearVersion7() {
        migraciones.createDatabase(7).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(movimiento7("hotel", -12_000, "COMPRA TARJ. HOTEL NH CALDERON", "transporte", "regla"))
            execSQL(movimiento7("luz", -6_120, "RECIBO IBERDROLA CLIENTES", "hogar", "regla"))
            execSQL(movimiento7("gimnasio", -3_490, "GIMNASIO DELICIAS CUOTA", "salud", "regla"))
            execSQL(movimiento7("zara", -4_999, "COMPRA TARJ. ZARA GRAN VIA", "compras", "regla"))
            execSQL(movimiento7("alquiler", -89_000, "RECIBO ALQUILER VIVIENDA", "hogar", "regla"))
            execSQL(movimiento7("a-mano", -2_500, "COMPRA TARJ. CINES PALAFOX", "salud", "manual"))
            execSQL(movimiento7("pepe", -4_000, "TRANSF. ELECTRICIDAD PEPE", "hogar", "regla"))
            execSQL(regla7("inicial-transporte-hotel", "hotel", "transporte", 1_000))
            execSQL(regla7("inicial-hogar-iberdrola", "iberdrola", "hogar", 900))
            execSQL(regla7("inicial-salud-gimnasio", "gimnasio", "salud", 500))
            execSQL(regla7("inicial-compras-zara", "zara", "compras", 600))
            execSQL(regla7("inicial-hogar-alquiler", "alquiler", "hogar", 900))
            execSQL(regla7("inicial-supermercado-mercadona", "mercadona", "supermercado", 1_200))
            // Vuestras: una de hogar (de cuando era hogar y suministros) y una de dejar como está.
            execSQL(regla7("propia-hogar-electricidad pepe", "electricidad pepe", "hogar", 900, actualizadoEn = 70))
            execSQL(regla7("propia-otros_gastos-artesania", "artesania", "otros_gastos", 0, actualizadoEn = 71))
            execSQL(
                "INSERT INTO budgets (id, scope, category, amount_cents, desde, actualizado_en, origen, borrado) VALUES " +
                    "('total:hogar:2026-01', 'total', 'hogar', 120000, '2026-01', 80, 'movil-a', 0)",
            )
            execSQL(
                "INSERT INTO budgets (id, scope, category, amount_cents, desde, actualizado_en, origen, borrado) VALUES " +
                    "('total:transporte:2026-01', 'total', 'transporte', 15000, '2026-01', 80, 'movil-a', 0)",
            )
            close()
        }
    }

    @Test
    fun deLaVersion7ALa8ElEsquemaEsElExportadoYNoCambiaNada() {
        crearVersion7()
        val conexion = migraciones.runMigrationsAndValidate(8, listOf(BaseDatos.MIGRACION_7_8))
        // La migración no toca ninguna fila: las categorías de antes siguen hasta el recálculo.
        conexion.prepare("SELECT id, category, category_source FROM movements ORDER BY id").use {
            val filas = buildList { while (it.step()) add(Triple(it.getText(0), it.getText(1), it.getText(2))) }
            assertEquals(7, filas.size)
            assertEquals(Triple("hotel", "transporte", "regla"), filas.first { f -> f.first == "hotel" })
        }
        for ((tabla, cuantas) in listOf("category_rules" to 8L, "budgets" to 2L, "accounts" to 1L)) {
            conexion.prepare("SELECT COUNT(*) FROM $tabla").use {
                assertTrue(it.step())
                assertEquals(tabla, cuantas, it.getLong(0))
            }
        }
        conexion.close()
    }

    @Test
    fun unaBaseDeLaVersion7QuedaBienTrasActualizar() = runTest {
        crearVersion7()
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            // Lo que hace la app al arrancar tras actualizar: sembrar, ajustar y recategorizar.
            val repo = RepositorioMovimientos(db, { "movil-b" }, { 500L })
            assertTrue(repo.recalcular() > 0)
            val categorias = db.movimientos().movimientos().associate { it.id to it.category }
            assertEquals("viajes", categorias["hotel"])
            assertEquals("suministros", categorias["luz"])
            assertEquals("deporte", categorias["gimnasio"])
            assertEquals("ropa", categorias["zara"])
            assertEquals("vivienda", categorias["alquiler"])
            // Lo puesto a mano no se toca; la palabra vuestra sigue llevando a hogar.
            assertEquals("salud", categorias["a-mano"])
            assertEquals("hogar", categorias["pepe"])
            // Al pasar por la versión 10, lo puesto a mano queda sellado con su fila; el recálculo no sella nada.
            val sellos = db.movimientos().movimientos().associate { it.id to (it.categoriaEn to it.categoriaOrigen) }
            assertEquals(10L to "movil-a", sellos["a-mano"])
            assertEquals(sellos.keys - "a-mano", sellos.filterValues { it == (0L to "") }.keys)

            val reglas = db.movimientos().todasLasReglas().associateBy { it.id }
            // Las de fábrica que cambiaron de categoría se retiran, sin cambiar su sello; las nuevas se siembran.
            for (id in listOf("inicial-transporte-hotel", "inicial-hogar-iberdrola", "inicial-salud-gimnasio", "inicial-compras-zara", "inicial-hogar-alquiler")) {
                assertTrue(id, reglas.getValue(id).borrado)
                assertEquals(id, 0L, reglas.getValue(id).actualizadoEn)
            }
            for (id in listOf("inicial-viajes-hotel", "inicial-suministros-iberdrola", "inicial-deporte-gimnasio", "inicial-ropa-zara", "inicial-vivienda-alquiler")) {
                assertFalse(id, reglas.getValue(id).borrado)
            }
            // La que sigue en su categoría coge la prioridad de su bloque.
            assertEquals(ReglasIniciales.prioridadDe(Categoria.SUPERMERCADO), reglas.getValue("inicial-supermercado-mercadona").priority)
            // Las vuestras siguen en su categoría, con la prioridad de su bloque y su sello; la de dejar, igual que estaba.
            val vuestra = reglas.getValue("propia-hogar-electricidad pepe")
            assertEquals("hogar", vuestra.category)
            assertEquals(ReglasIniciales.prioridadDe(Categoria.HOGAR), vuestra.priority)
            assertEquals(70L, vuestra.actualizadoEn)
            assertEquals(0, reglas.getValue("propia-otros_gastos-artesania").priority)

            // Los presupuestos siguen igual: el de hogar vale ahora para Hogar (muebles, limpieza…), sin moverse a otra.
            val presupuestos = db.presupuestos().leer().associate { it.id to it.category }
            assertEquals(mapOf("total:hogar:2026-01" to "hogar", "total:transporte:2026-01" to "transporte"), presupuestos)

            // Hacerlo otra vez no cambia nada más.
            assertEquals(0, repo.recalcular())
        } finally {
            db.close()
        }
    }

    // ---- Versión 9: la cuenta de la otra parte ----

    @Test
    fun deLaVersion8ALa9ElEsquemaEsElExportadoYLaCuentaEmpiezaVacia() {
        migraciones.createDatabase(8).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(movimiento7("hipoteca", -40_000, "Transferencia Interna", "vivienda", "regla"))
            close()
        }
        val conexion = migraciones.runMigrationsAndValidate(9, listOf(BaseDatos.MIGRACION_8_9))
        conexion.prepare("SELECT id, category, counterparty_account FROM movements").use {
            assertTrue(it.step())
            assertEquals("hipoteca", it.getText(0))
            assertEquals("vivienda", it.getText(1))
            assertTrue(it.isNull(2))
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion8YGuardaLaCuentaDeLaOtraParte() = runTest {
        migraciones.createDatabase(8).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(movimiento7("hipoteca", -40_000, "Transferencia Interna", "vivienda", "regla"))
            close()
        }
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            val fila = db.movimientos().movimientos().single()
            assertEquals(null, fila.counterpartyAccount)
            db.bancos().guardarMovimientos(listOf(fila.copy(counterpartyAccount = "ES00 0000 0000 0000 0000 4444")))
            assertEquals("ES00 0000 0000 0000 0000 4444", db.movimientos().movimientos().single().counterpartyAccount)
        } finally {
            db.close()
        }
    }

    // ---- Versión 10: la categoría puesta a mano se une aparte ----

    @Test
    fun deLaVersion9ALa10ElEsquemaEsElExportadoYLoPuestoAManoQuedaSellado() {
        migraciones.createDatabase(9).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(movimiento7("a-mano", -2_500, "COMPRA TARJ. CINES PALAFOX", "viajes", "manual"))
            execSQL(movimiento7("auto", -4_999, "COMPRA TARJ. ZARA GRAN VIA", "ropa", "regla"))
            close()
        }
        val conexion = migraciones.runMigrationsAndValidate(10, listOf(BaseDatos.MIGRACION_9_10))
        conexion.prepare("SELECT id, category, categoria_en, categoria_origen FROM movements ORDER BY id").use {
            assertTrue(it.step())
            // Lo puesto a mano se sella con la hora y el móvil de su fila; lo automático, sin sello.
            assertEquals("a-mano", it.getText(0))
            assertEquals("viajes", it.getText(1))
            assertEquals(10L, it.getLong(2))
            assertEquals("movil-a", it.getText(3))
            assertTrue(it.step())
            assertEquals("auto", it.getText(0))
            assertEquals(0L, it.getLong(2))
            assertEquals("", it.getText(3))
        }
        conexion.close()
    }

    @Test
    fun laAppAbreUnaBaseDeLaVersion9YLaCategoriaPuestaAManoSigueGanando() = runTest {
        migraciones.createDatabase(9).apply {
            execSQL(cuenta("cta-1", "Casa", "conjunta"))
            execSQL(movimiento7("a-mano", -2_500, "COMPRA TARJ. CINES PALAFOX", "viajes", "manual"))
            close()
        }
        val db = Room.databaseBuilder(contexto, BaseDatos::class.java, NOMBRE)
            .addMigrations(*BaseDatos.MIGRACIONES)
            .allowMainThreadQueries()
            .build()
        try {
            assertEquals(10, db.openHelper.writableDatabase.version)
            val fila = db.movimientos().movimientos().single()
            assertEquals(10L, fila.categoriaEn)
            assertEquals("movil-a", fila.categoriaOrigen)
            // Una lectura posterior del banco reescribe la fila sin tocar la categoría ni su sello.
            val repo = RepositorioBancos(db, { "movil-b" }, { 500L })
            val leido = es.carteraconjunta.core.modelo.Movimiento(
                "cta-1", "a-mano", LocalDate.parse("2026-10-02"), Dinero(-2_500), "COMPRA TARJ. CINES PALAFOX", null,
                es.carteraconjunta.core.modelo.OrigenMovimiento.BANCO, null, null, null, mcc = "7832",
            )
            assertEquals(1, repo.guardarMovimientos("cta-1", listOf(leido)))
            val despues = db.movimientos().movimientos().single()
            assertEquals("7832", despues.mcc)
            assertEquals("viajes", despues.category)
            assertEquals(10L, despues.categoriaEn)
            assertEquals(500L, despues.actualizadoEn)
        } finally {
            db.close()
        }
    }

    private companion object {
        const val NOMBRE = "prueba-migraciones.db"
    }
}
