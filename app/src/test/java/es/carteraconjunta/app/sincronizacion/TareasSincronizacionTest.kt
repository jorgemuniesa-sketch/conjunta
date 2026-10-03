package es.carteraconjunta.app.sincronizacion

import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Las tareas programadas de la sincronización con la app de verdad y el WorkManager de pruebas: cuándo se programan,
 * que arrancar la app no aplaza el turno de la wifi y que desemparejar las cancela.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TareasSincronizacionTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private lateinit var trabajos: WorkManager

    @Before
    fun preparar() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        trabajos = WorkManager.getInstance(app)
    }

    private fun tarea(nombre: String): List<WorkInfo> = trabajos.getWorkInfosForUniqueWork(nombre).get()

    @Test
    fun arrancarLaAppNoAplazaElTurnoDeLaWifiYaProgramado() {
        val periodo = TrabajoWifi.PERIODO_MS
        val ahora = System.currentTimeMillis()
        TrabajoWifi.programar(app, ahora)
        val primera = tarea(TrabajoWifi.NOMBRE).single()
        assertEquals(WorkInfo.State.ENQUEUED, primera.state)
        assertEquals(TrabajoWifi.proximoTurno(ahora), primera.nextScheduleTimeMillis)

        // Llega el turno y Android despierta al proceso para ejecutar la tarea: al arrancar, la app vuelve a programar.
        // No puede tocar la tarea, o WorkManager descartaría la ejecución que está a punto de empezar.
        TrabajoWifi.programar(app, ahora + periodo)
        val trasArrancar = tarea(TrabajoWifi.NOMBRE).single()
        assertEquals(primera.id, trasArrancar.id)
        assertEquals(primera.generation, trasArrancar.generation)
        assertEquals(TrabajoWifi.proximoTurno(ahora), trasArrancar.nextScheduleTimeMillis)

        // La propia tarea, al terminar, sí deja programado el turno siguiente.
        TrabajoWifi.programar(app, ahora + periodo, desdeLaTarea = true)
        val trasEjecutar = tarea(TrabajoWifi.NOMBRE).single()
        assertEquals(primera.id, trasEjecutar.id)
        assertEquals(TrabajoWifi.proximoTurno(ahora + periodo), trasEjecutar.nextScheduleTimeMillis)
    }

    @Test
    fun sinEmparejarNoSeProgramaNada() {
        assertFalse(app.emparejado())
        ProgramacionSincronizacion.reprogramar(app)
        for (nombre in ProgramacionSincronizacion.TAREAS) assertTrue(nombre, tarea(nombre).isEmpty())
    }

    @Test
    fun desemparejarCancelaLasTareasYOlvidaLaUltimaSincronizacion() {
        TrabajoWifi.programar(app)
        TrabajoBuzon.programarPeriodica(app)
        TrabajoBuzon.pedir(app, retrasoSegundos = 600)
        for (nombre in ProgramacionSincronizacion.TAREAS) assertEquals(nombre, WorkInfo.State.ENQUEUED, tarea(nombre).single().state)
        val estado = EstadoSincronizacion(app)
        estado.guardar(UltimaSincronizacion(1_000, Via.BUZON, true, 3, 4))
        estado.guardarBuzon(2_000, null)
        assertEquals(1_000L, EstadoSincronizacion(app).ultima()!!.cuando)
        assertEquals(2_000L, EstadoSincronizacion(app).buzonBien())

        ProgramacionSincronizacion.desemparejar(app)

        for (nombre in ProgramacionSincronizacion.TAREAS) assertEquals(nombre, WorkInfo.State.CANCELLED, tarea(nombre).single().state)
        assertNull(app.sincronizador.ultima.value)
        assertEquals(EstadoPasadaBuzon(false, 0L, null), app.sincronizador.buzon.value)
        assertNull(EstadoSincronizacion(app).ultima())
        assertEquals(0L, EstadoSincronizacion(app).ultimaBien())
        assertEquals(0L, EstadoSincronizacion(app).buzonBien())
        assertFalse(app.emparejado())

        // Y sin emparejar, el siguiente arranque no las vuelve a programar.
        ProgramacionSincronizacion.reprogramar(app)
        for (nombre in ProgramacionSincronizacion.TAREAS) assertTrue(nombre, tarea(nombre).all { it.state.isFinished })
    }

    @Test
    fun unaTareaQueQuedoProgramadaSinEmparejarSeRetiraSola() = runTest {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        TrabajoWifi.programar(app)
        TrabajoBuzon.programarPeriodica(app)

        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<TrabajoWifi>(app).build().doWork())
        assertEquals(WorkInfo.State.CANCELLED, tarea(TrabajoWifi.NOMBRE).single().state)

        assertEquals(ListenableWorker.Result.success(), TestListenableWorkerBuilder<TrabajoBuzon>(app).build().doWork())
        assertEquals(WorkInfo.State.CANCELLED, tarea(TrabajoBuzon.PERIODICA).single().state)
    }
}
