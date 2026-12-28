package es.carteraconjunta.app.cartera

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.cartera.DatosDePartida
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositorioCarteraTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BaseDatos::class.java)
        .allowMainThreadQueries()
        .build()
    private var reloj = 1_000L
    private val repo = RepositorioCartera(db, { "movil-a" }, { reloj++ })

    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World", Indice.WORLD, BigDecimal("0.20"))
    private val plan = Plan("plan-1", Persona.P1, world.isin, Dinero(5000), 2, LocalDate.of(2026, 1, 6), null, OrigenPlan.MANUAL)

    @get:Rule
    val migraciones = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        file = ApplicationProvider.getApplicationContext<android.content.Context>().getDatabasePath("prueba-v1.db"),
        driver = AndroidSQLiteDriver(),
        databaseClass = BaseDatos::class,
    )

    @After
    fun cerrar() = db.close()

    @Test
    fun guardaYLeeFondosPlanesYParticipacionesSinPerderPrecision() = runTest {
        repo.guardarFondo(world)
        repo.guardarPlan(plan)
        val partida = Participaciones(Persona.P2, world.isin, BigDecimal("12.345678"), BigDecimal("98.7654"), LocalDate.of(2026, 9, 30), OrigenParticipaciones.MANUAL)
        repo.guardarParticipaciones(partida)

        assertEquals(listOf(world), repo.fondos.first())
        assertEquals(listOf(plan), repo.planes.first())
        assertEquals(listOf(partida), repo.participaciones.first())
    }

    @Test
    fun unaFilaQueNoSeEntiendeSeSaltaEnVezDeCerrarLaApp() = runTest {
        repo.guardarFondo(world)
        repo.guardarPlan(plan)
        // Como llegarían de una copia tocada a mano o de otra versión de la app.
        val sql = db.openHelper.writableDatabase
        sql.execSQL(
            "INSERT INTO funds (isin, ticker, name, index_key, ter, actualizado_en, origen, borrado) " +
                "VALUES ('IE00INVENTADO2', 'XXXX', 'ETF con TER raro', 'world', 'cero coma dos', 1, 'movil-b', 0)",
        )
        sql.execSQL(
            "INSERT INTO plans (id, person, isin, amount_cents, weekday, start, `end`, source, actualizado_en, origen, borrado) " +
                "VALUES ('plan-raro', 'p1', NULL, 5000, 2, 'ayer', NULL, 'manual', 1, 'movil-b', 0)",
        )
        sql.execSQL(
            "INSERT INTO holdings (person, isin, shares, avg_price, as_of, source, actualizado_en, origen, borrado) " +
                "VALUES ('p1', 'IE00B4L5Y983', 'muchas', '1', '2026-09-30', 'manual', 1, 'movil-b', 0)",
        )
        sql.execSQL(
            "INSERT INTO prices (isin, date, price, source, actualizado_en, origen, borrado) " +
                "VALUES ('IE00B4L5Y983', 'hoy', 'caro', 'eodhd', 1, 'movil-b', 0)",
        )

        // El ETF sale sin TER; el plan y las participaciones que no se entienden, no salen.
        val fondos = repo.fondos.first()
        assertEquals(2, fondos.size)
        assertEquals(null, fondos.first { it.isin == "IE00INVENTADO2" }.ter)
        assertEquals(listOf(plan), repo.planes.first())
        assertTrue(repo.participaciones.first().isEmpty())
        // Y los precios: ni la lista ni la última fecha de cada ETF fallan por la fila rara.
        val precios = RepositorioPrecios(db, { "movil-a" }, { reloj++ })
        assertTrue(precios.ultimasFechas().isEmpty())
        assertTrue(db.cartera().leerPrecios().mapNotNull { it.aModelo() }.isEmpty())
    }

    @Test
    fun cadaEscrituraSellaOrigenYHora() = runTest {
        repo.guardarFondo(world)
        val fila = db.fondos().buscar(world.isin)!!
        assertEquals("movil-a", fila.origen)
        assertTrue(fila.actualizadoEn >= 1_000L)
    }

    @Test
    fun borrarEsUnaMarcaYNoSeVe() = runTest {
        repo.guardarFondo(world)
        repo.guardarPlan(plan)
        repo.borrarPlan(plan.id)
        assertTrue(repo.planes.first().isEmpty())
        assertTrue(db.planes().buscar(plan.id)!!.borrado)
    }

    @Test
    fun noSeBorraUnFondoEnUso() = runTest {
        repo.guardarFondo(world)
        repo.guardarPlan(plan)
        assertFalse(repo.borrarFondo(world.isin))
        assertEquals(1, repo.fondos.first().size)
        repo.borrarPlan(plan.id)
        assertTrue(repo.borrarFondo(world.isin))
        assertTrue(repo.fondos.first().isEmpty())
    }

    @Test
    fun elEsquemaExportadoDeLaVersion1SeCrea() {
        // Si alguien cambia las tablas sin subir la versión ni añadir migración, esto o Room fallan.
        migraciones.createDatabase(1).close()
    }

    @Test
    fun importarUnArchivoConPlanesSustituyeALosDeAntesYRepetirNoCambiaNada() = runTest {
        repo.guardarFondo(world)
        repo.guardarPlan(plan)
        val texto = """
            ETF;IE00B5BMR087;SXR8;S&P 500 inventado;sp500;0,07
            PARTIDA;yo;IE00B4L5Y983;2;100;28/12/2026
            PLAN;yo;IE00B5BMR087;25;cualquiera;04/01/2027
            PLAN;yo;IE00B4L5Y983;45;cualquiera;04/01/2027
        """.trimIndent()
        val datos = (DatosDePartida.leer(texto, Persona.P1, setOf(world.isin)) as DatosDePartida.Lectura.Valida).datos
        repo.importar(datos)
        assertEquals(listOf(world.isin, "IE00B5BMR087").sorted(), repo.fondos.first().map { it.isin }.sorted())
        assertEquals(1, repo.participaciones.first().size)
        val planes = repo.planes.first()
        assertEquals(3, planes.size)
        assertEquals(LocalDate.of(2027, 1, 3), planes.single { it.id == "plan-1" }.fin)
        assertEquals(listOf(2_500L, 4_500L), planes.filter { it.fin == null }.map { it.importe.centimos }.sorted())

        repo.importar(datos)
        assertEquals(planes.toSet(), repo.planes.first().toSet())
    }
}
