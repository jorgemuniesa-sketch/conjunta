package es.carteraconjunta.app.ui.inicio

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.bancos.TrabajoBancos
import es.carteraconjunta.app.bancos.bancos
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * Tirar para actualizar con lo que hay en la app: usa la misma lectura de bancos que el botón «Actualizar» (un trabajo
 * único de WorkManager), no la duplica, espera a la que haya y dice cómo fue por la pasada que deja en `sync_runs`.
 * Sin red real: la lectura de la cuenta inventada falla porque no tiene sesión en este móvil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ActualizacionAppTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()
    private lateinit var trabajos: WorkManager

    /** Con esperas cortas: lo que en el móvil son segundos con la pantalla delante. */
    private val partes by lazy { PartesDeActualizar(app, esperaBancosMs = 2_000, esperaPreciosMs = 500, esperaAQueEmpieceMs = 500) }

    @Before
    fun preparar() {
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Benito")
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        trabajos = WorkManager.getInstance(app)
    }

    private fun lecturas(): List<WorkInfo> = trabajos.getWorkInfosForUniqueWork(TrabajoBancos.AHORA).get()

    private fun conUnaCuenta() {
        app.db.openHelper.writableDatabase.execSQL(
            "INSERT INTO accounts (id, bank, country, name, iban_last4, currency, owner, connected_by, alias, " +
                "balance_cents, balance_date, consent_until, status, last_sync, identification_hash, psu_headers, " +
                "actualizado_en, origen, borrado) VALUES ('conjunta', 'Banco Inventado', 'ES', 'Cuenta inventada', NULL, " +
                "'EUR', 'conjunta', 'p1', NULL, 150000, NULL, NULL, 'activa', NULL, 'hash-conjunta', NULL, 1, 'movil-a', 0)",
        )
    }

    @Test
    fun sinCuentasNoSePideNingunaLectura() = runBlocking {
        assertEquals(FinPaso.NADA, partes.leerBancos())
        assertTrue(lecturas().isEmpty())
    }

    @Test
    fun sinClaveDePreciosNiEmparejarEsasPartesNoTienenNadaQueHacer() = runBlocking {
        assertEquals(FinPaso.NADA, partes.leerPrecios())
        assertEquals(FinPaso.NADA, partes.pasarPorElBuzon())
    }

    @Test
    fun conUnaCuentaSePideLaLecturaYSiNoArrancaATiempoEsQueEsperaALaRed() = runBlocking {
        conUnaCuenta()

        // En la prueba nadie le da red al trabajo: se queda en cola, como en un móvil sin conexión.
        assertEquals(FinPaso.SIN_RED, partes.leerBancos())
        assertEquals(listOf(WorkInfo.State.ENQUEUED), lecturas().map { it.state })

        // Pedirlo otra vez no pone otra lectura en cola: se espera a la que ya hay.
        val pedida = lecturas().single().id
        assertEquals(FinPaso.SIN_RED, partes.leerBancos())
        assertEquals(listOf(pedida), lecturas().map { it.id })
    }

    @Test
    fun cuandoLaLecturaTerminaSeDiceComoFueYLaSiguienteVezNoValeLaYaTerminada() = runBlocking {
        conUnaCuenta()
        val lectura = async(Dispatchers.IO) { partes.leerBancos() }
        // En cuanto el trabajo está en cola se le da la red: corre y deja su pasada en `sync_runs`.
        val id = esperarA { lecturas().singleOrNull()?.id }
        WorkManagerTestInitHelper.getTestDriver(app)!!.setAllConstraintsMet(id)

        // La cuenta no tiene sesión en este móvil: la pasada queda como fallida, y eso es lo que se cuenta.
        assertEquals(FinPaso.FALLO, lectura.await())
        val pasada = app.bancos.repo.ultimaEjecucionAhora()!!
        assertFalse(pasada.ok)

        // Otra actualización pide otra lectura: la que ya terminó es de la vez anterior y no se da por buena.
        assertEquals(FinPaso.SIN_RED, partes.leerBancos())
        assertEquals(1, lecturas().count { !it.state.isFinished })
    }

    @Test
    fun hayRedSoloSiLaRedActivaSaleAInternet() {
        val conexiones = app.getSystemService(ConnectivityManager::class.java)
        val red = conexiones.activeNetwork!!
        fun conCapacidades(internet: Boolean) {
            val capacidades = ShadowNetworkCapabilities.newInstance()
            if (internet) shadowOf(capacidades).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(conexiones).setNetworkCapabilities(red, capacidades)
        }

        conCapacidades(internet = true)
        assertTrue(partes.hayRed())
        // Una red que no sale a internet (una wifi sin conexión, por ejemplo) no vale.
        conCapacidades(internet = false)
        assertFalse(partes.hayRed())
        // Y sin ninguna red activa, tampoco.
        conCapacidades(internet = true)
        shadowOf(conexiones).setActiveNetworkInfo(null)
        assertFalse(partes.hayRed())
    }

    private fun <T : Any> esperarA(leer: () -> T?): T {
        val limite = System.currentTimeMillis() + 10_000
        while (true) {
            leer()?.let { return it }
            check(System.currentTimeMillis() < limite) { "No llega" }
            Thread.sleep(20)
        }
    }
}
