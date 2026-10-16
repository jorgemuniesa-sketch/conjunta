package es.carteraconjunta.app.sincronizacion

import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.capturas.KeystoreDePrueba
import es.carteraconjunta.app.datos.Reparaciones
import es.carteraconjunta.core.sincronizacion.MarcaDeAgua
import es.carteraconjunta.core.sincronizacion.Registro
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Lo que llega del otro móvil se recategoriza aunque Android cierre la app justo después de aplicarlo: el recálculo
 * queda apuntado antes de que la sincronización suelte su hilo (lo termina el siguiente arranque). Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecalculoAlRecibirTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun preparar() {
        KeystoreDePrueba.poner()
        runBlocking { app.reparaciones?.join() }
    }

    @After
    fun recoger() = KeystoreDePrueba.quitar()

    @Test
    fun loRecibidoQuedaApuntadoParaRecalcularAntesDeVolver() {
        val antes = Reparaciones.pedidos(app)
        val nombre = Registro("people", "p1", 1, "movil-otro", false, JsonObject(mapOf("name" to JsonPrimitive("Ana"))))
        // Como la sincronización: en un hilo de fondo.
        runBlocking(Dispatchers.IO) { app.sincronizador.datos.aplicar("movil-otro", listOf(nombre), emptyMap(), MarcaDeAgua()) }
        // Ya apuntado al volver, sin esperar al recálculo, que va en segundo plano.
        assertTrue(Reparaciones.pedidos(app) > antes)
    }
}
