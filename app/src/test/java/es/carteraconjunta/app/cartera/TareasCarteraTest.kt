package es.carteraconjunta.app.cartera

import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime
import java.time.ZonedDateTime

/** Las tareas diarias de la cartera caen siempre a su hora, aunque Android retrase una. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TareasCarteraTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private lateinit var trabajos: WorkManager

    @Before
    fun preparar() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        trabajos = WorkManager.getInstance(app)
        // Las que pueda haber programado la app al arrancar no cuentan.
        for (nombre in listOf(Tareas.PRECIOS_DIARIOS, Tareas.FOTO_DIARIA)) trabajos.cancelUniqueWork(nombre).result.get()
        trabajos.pruneWork().result.get()
    }

    private fun tarea(nombre: String): WorkInfo = trabajos.getWorkInfosForUniqueWork(nombre).get().single()

    private fun proxima(hora: LocalTime): Long =
        Calendario.proximaVez(ZonedDateTime.now(AppConjunta.MADRID), hora).toInstant().toEpochMilli()

    private fun hora(texto: String): ZonedDateTime = ZonedDateTime.parse("$texto[Europe/Madrid]")

    @Test
    fun unRetrasoNoSeQuedaParaSiempre() {
        Tareas.programarPrecios(app, hora("2030-10-01T12:00:00+02:00"))
        val primera = tarea(Tareas.PRECIOS_DIARIOS)
        assertEquals(hora("2030-10-01T18:30:00+02:00").toInstant().toEpochMilli(), primera.nextScheduleTimeMillis)

        // Android la retrasa hasta las 8:00 del día siguiente. Al arrancar el proceso no se toca la que hay…
        Tareas.programarPrecios(app, hora("2030-10-02T08:00:00+02:00"))
        assertEquals(primera.nextScheduleTimeMillis, tarea(Tareas.PRECIOS_DIARIOS).nextScheduleTimeMillis)
        // …y al terminar, la siguiente vuelve a ser a las 18:30, no a las 8:00.
        Tareas.programarPrecios(app, hora("2030-10-02T08:00:00+02:00"), desdeLaTarea = true)
        val siguiente = tarea(Tareas.PRECIOS_DIARIOS)
        assertEquals(primera.id, siguiente.id)
        assertEquals(hora("2030-10-02T18:30:00+02:00").toInstant().toEpochMilli(), siguiente.nextScheduleTimeMillis)
    }

    @Test
    fun cadaTareaDejaFijadaLaHoraDeLaSiguiente() = runBlocking {
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<TrabajoFoto>(app).build().doWork())
        assertEquals(proxima(Calendario.HORA_FOTO), tarea(Tareas.FOTO_DIARIA).nextScheduleTimeMillis)
        // Sin clave de EODHD no hay nada que leer, pero mañana se vuelve a mirar a su hora.
        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<TrabajoPrecios>(app).build().doWork())
        assertEquals(proxima(Calendario.HORA_PRECIOS), tarea(Tareas.PRECIOS_DIARIOS).nextScheduleTimeMillis)
    }

    @Test
    fun laLecturaAlAbrirNoTocaLaDiaria() = runBlocking {
        TestListenableWorkerBuilder<TrabajoPrecios>(app, tags = listOf(TrabajoPrecios.AL_ABRIR)).build().doWork()
        assertTrue(trabajos.getWorkInfosForUniqueWork(Tareas.PRECIOS_DIARIOS).get().none { !it.state.isFinished })
    }
}
