package es.carteraconjunta.app.avisos

import android.app.NotificationManager
import android.database.sqlite.SQLiteDatabase
import android.content.ContentValues
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalTime
import java.time.ZonedDateTime

/** Enganches con la app: programar, el trabajo diario y exportar/restaurar con las preferencias. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AvisosAppTest {
    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    private fun contar(condicion: String): Int =
        app.db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sync_runs WHERE $condicion").use { c -> c.moveToFirst(); c.getInt(0) }

    @Test
    fun programarSinWorkManagerNoFallaYCreaElCanal() {
        ProgramacionAvisos.programar(app)
        assertNotNull(app.getSystemService(NotificationManager::class.java).getNotificationChannel(Notificador.CANAL))
    }

    @Test
    fun programarDejaUnaSolaRevisionDiaria() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        ProgramacionAvisos.programar(app)
        ProgramacionAvisos.programar(app)
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosForUniqueWork(TrabajoAvisos.DIARIA).get().size)
    }

    @Test
    fun esperaHastaLaMananaSiguiente() {
        val ahora = ZonedDateTime.parse("2026-10-07T10:00:00+02:00[Europe/Madrid]")
        assertEquals(23 * 60 + 30L, TrabajoAvisos.esperaHasta(LocalTime.of(9, 30), ahora).toMinutes())
        assertEquals(30L, TrabajoAvisos.esperaHasta(LocalTime.of(10, 30), ahora).toMinutes())
    }

    @Test
    fun elTrabajoNoHaceNadaHastaElPrimerArranqueYLuegoRevisa() = runTest {
        val trabajo = TestListenableWorkerBuilder<TrabajoAvisos>(app).build()
        assertEquals(ListenableWorker.Result.success(), trabajo.doWork())
        assertEquals(0, contar("kind = 'avisos'"))

        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<TrabajoAvisos>(app).build().doWork())
        assertEquals(1, contar("kind = 'avisos'"))
    }

    @Test
    fun restaurarConLaAppDevuelveLosNombresYNoCambiaQuienUsaElMovil() = runTest {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        val v = ContentValues().apply {
            put("id", "p1"); put("name", "Ana"); put("actualizado_en", 1L); put("origen", DatosDePrueba.ORIGEN); put("borrado", 0)
        }
        app.db.openHelper.writableDatabase.insert("people", SQLiteDatabase.CONFLICT_REPLACE, v)
        val salida = ByteArrayOutputStream()
        CopiasApp.exportar(app, salida)

        // Otro móvil: la persona 2, con otros nombres.
        app.preferencias.guardarPrimerArranque(Persona.P2, "X", "Y")
        app.db.openHelper.writableDatabase.delete("people", null, null)
        CopiasApp.restaurar(app, CopiasApp.leer(app, ByteArrayInputStream(salida.toByteArray())))

        assertEquals("Ana", app.preferencias.nombre(Persona.P1))
        assertEquals("Benito", app.preferencias.nombre(Persona.P2))
        assertEquals(Persona.P2, app.preferencias.yo)
        assertEquals(1, app.db.personas().leer().size)
    }
}
