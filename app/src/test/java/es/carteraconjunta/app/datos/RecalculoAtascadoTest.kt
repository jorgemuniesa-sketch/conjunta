package es.carteraconjunta.app.datos

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/**
 * Apuntar y quitar un recálculo no depende de la cola de escrituras de SharedPreferences. En Robolectric esa cola se
 * queda a veces esperando para siempre una escritura que se descarta al pasar de una prueba a otra; quien la esperaba
 * tenía cogido el candado de [Reparaciones] y todos los demás (el arranque de la app, `alCambiarMovimientos`) se
 * quedaban detrás: CI colgada (visto en `InicioConLetraGrandeTest` y `ReparacionesTest`). Aquí, unas preferencias que
 * no terminan nunca de escribir: antes se colgaba, ahora apunta, cuenta y quita igual.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecalculoAtascadoTest {

    private val app = ApplicationProvider.getApplicationContext<AppConjunta>()

    @Before
    fun esperarArranque() {
        runBlocking { app.reparaciones?.join() }
    }

    @Test
    fun conLasPreferenciasAtascadasSeApuntaYSeQuitaIgual() {
        val nunca = CountDownLatch(1)
        val atascadas = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                atascar(super.getSharedPreferences(name, mode), nunca)
        }
        try {
            val antes = Reparaciones.pedidos(app)
            var primero = 0L
            var segundo = 0L
            val hilo = thread {
                primero = Reparaciones.pedirRecalculo(atascadas)
                segundo = Reparaciones.pedirRecalculo(app)
                Reparaciones.recalculado(atascadas, primero)
            }
            hilo.join(5_000)
            assertFalse("Se quedó esperando a las preferencias", hilo.isAlive)
            assertEquals(antes + 1, primero)
            assertEquals(antes + 2, segundo)
            // El segundo sigue pendiente: el siguiente arranque lo haría (y lo vuelve a apuntar)…
            assertTrue(runBlocking { Reparaciones.aplicar(app, app.db, app.preferencias.origen, app.ahora()) })
            // …hasta que termina un recálculo con todo lo apuntado.
            Reparaciones.recalculado(atascadas, Reparaciones.pedidos(atascadas))
            assertFalse(runBlocking { Reparaciones.aplicar(app, app.db, app.preferencias.origen, app.ahora()) })
        } finally {
            nunca.countDown()
        }
    }

    @Test
    fun loApuntadoEnLasPreferenciasDeAntesSigueContando() {
        // Una versión anterior lo guardaba en las preferencias: un recálculo que quedó a medias se sigue haciendo.
        java.io.File(app.noBackupFilesDir, "recalculos-pendientes").delete()
        app.getSharedPreferences("reparaciones", 0).edit().putLong("recalculos_pedidos", 7).putBoolean("recalculo_pendiente", true).commit()
        assertEquals(7, Reparaciones.pedidos(app))
        assertTrue(runBlocking { Reparaciones.aplicar(app, app.db, app.preferencias.origen, app.ahora()) })
        // Se sigue contando desde lo de antes.
        assertEquals(8, Reparaciones.pedidos(app))
        Reparaciones.recalculado(app, 8)
        assertFalse(runBlocking { Reparaciones.aplicar(app, app.db, app.preferencias.origen, app.ahora()) })
    }

    /** Las preferencias de verdad, salvo que escribir no termina nunca (hasta [soltar]), como una cola atascada. */
    private fun atascar(real: SharedPreferences, soltar: CountDownLatch): SharedPreferences =
        object : SharedPreferences by real {
            override fun edit(): SharedPreferences.Editor {
                val editor = real.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean {
                        soltar.await()
                        return editor.commit()
                    }

                    override fun apply() {
                        soltar.await()
                        editor.apply()
                    }
                }
            }
        }
}
