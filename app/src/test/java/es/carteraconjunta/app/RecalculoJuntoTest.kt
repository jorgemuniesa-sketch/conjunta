package es.carteraconjunta.app

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `alCambiarMovimientos` con la app de verdad: varias peticiones seguidas (una lectura de bancos que cambia varias
 * cuentas, varias notificaciones) hacen un solo recálculo, cada una queda apuntada antes ([Reparaciones]) y todas vuelven
 * con lo suyo ya recalculado.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecalculoJuntoTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        app.preferencias.guardarPrimerArranque(Persona.P1, "Ana", "Luis")
        runBlocking { app.reparaciones?.join() }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun dosPeticionesSeguidasHacenUnSoloRecalculo() {
        val antes = app.recalculos.get()
        val pedidosAntes = Reparaciones.pedidos(app)

        runBlocking(Dispatchers.Default) { List(2) { async { app.alCambiarMovimientos() } }.awaitAll() }

        assertEquals(antes + 1, app.recalculos.get())
        // Las dos quedaron apuntadas, por si Android cerraba la app antes de recalcular.
        assertEquals(pedidosAntes + 2, Reparaciones.pedidos(app))
        // Y la pasada las dejó hechas: el siguiente arranque no tiene nada que repetir.
        assertEquals(false, runBlocking { Reparaciones.aplicar(app, app.db, app.preferencias.origen, app.ahora()) })
    }

    @Test
    fun lasPruebasUsanLaAppQueEsperaASuTrabajoAlAcabar() {
        // Si robolectric.properties dejara de apuntar a ella, el trabajo de una prueba volvería a seguir en la siguiente.
        assertTrue(ApplicationProvider.getApplicationContext<android.content.Context>() is AppConjuntaDePrueba)
    }

    @Test
    fun unaQueLlegaDespuesDeTerminarTieneSuPropioRecalculo() {
        val antes = app.recalculos.get()
        runBlocking { app.alCambiarMovimientos() }
        runBlocking { app.alCambiarMovimientos() }
        assertEquals(antes + 2, app.recalculos.get())
    }
}
