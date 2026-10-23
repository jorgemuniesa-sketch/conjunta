package es.carteraconjunta.app.notificaciones

import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La pasada que pone los conceptos tras llegar notificaciones: por muchas que lleguen seguidas no se encadena una por
 * notificación, y la que llega con otra en marcha tiene una detrás. Sin red ni notificaciones reales.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProgramarPasadaTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun pendientes(): List<WorkInfo> =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork(Notificaciones.TRABAJO).get().filter { !it.state.isFinished }

    @Test
    fun variasNotificacionesSeguidasPidenUnaSolaPasada() {
        // Como el servicio: desde un hilo de fondo, una vez por notificación.
        runBlocking(Dispatchers.IO) { repeat(5) { Notificaciones.programar(app) } }

        val esperando = pendientes()
        assertEquals(1, esperando.size)
        assertEquals(WorkInfo.State.ENQUEUED, esperando.single().state)
    }

    @Test
    fun trasTerminarLaPasadaUnaNotificacionNuevaPideOtra() {
        runBlocking(Dispatchers.IO) { Notificaciones.programar(app) }
        val primera = pendientes().single()
        // Pasa la espera y se hace (la app sin configurar no tiene nada que poner).
        WorkManagerTestInitHelper.getTestDriver(app)!!.setInitialDelayMet(primera.id)
        // Un CoroutineWorker acaba en su propio hilo: se espera a que termine.
        val limite = System.currentTimeMillis() + 5_000
        fun estado() = WorkManager.getInstance(app).getWorkInfoById(primera.id).get()!!.state
        while (!estado().isFinished && System.currentTimeMillis() < limite) Thread.sleep(20)
        assertEquals(WorkInfo.State.SUCCEEDED, estado())

        runBlocking(Dispatchers.IO) { Notificaciones.programar(app) }
        assertEquals(1, pendientes().size)
    }

    @Test
    fun conUnaEnMarchaVaUnaDetrasYNoMas() {
        // Ninguna pendiente, o solo terminadas: una nueva.
        assertEquals(ExistingWorkPolicy.REPLACE, Notificaciones.politicaPara(emptyList()))
        assertEquals(ExistingWorkPolicy.REPLACE, Notificaciones.politicaPara(listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED)))
        // Una en marcha pudo leer antes de que llegara esta: va otra detrás.
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, Notificaciones.politicaPara(listOf(WorkInfo.State.RUNNING)))
        // Si ya hay una esperando (sola o detrás de la que está en marcha), esa la verá: nada más.
        assertNull(Notificaciones.politicaPara(listOf(WorkInfo.State.ENQUEUED)))
        assertNull(Notificaciones.politicaPara(listOf(WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED)))
    }
}
