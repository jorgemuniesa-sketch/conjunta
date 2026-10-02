package es.carteraconjunta.app.datos

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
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
    fun nombresSeSiembranUnaSolaVez() = runTest {
        repo.sembrarNombres(mapOf(Persona.P1 to "Ana", Persona.P2 to "Luis"))
        repo.sembrarNombres(mapOf(Persona.P1 to "Otro", Persona.P2 to "Otra"))
        assertEquals(mapOf(Persona.P1 to "Ana", Persona.P2 to "Luis"), repo.personas.first())
    }

    @Test
    fun elEsquemaExportadoDeLaVersion1SeCrea() {
        // Si alguien cambia las tablas sin subir la versión ni añadir migración, esto o Room fallan.
        migraciones.createDatabase(1).close()
    }
}
