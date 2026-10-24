package es.carteraconjunta.app.datos

import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import es.carteraconjunta.app.AppConjunta
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Una escritura a disco que no termina (en las pruebas, la que Robolectric descarta al cambiar de prueba mientras otro
 * hilo la espera) no deja a nadie más sin apuntar ni quitar recálculos: antes, quien la esperaba tenía cogido el candado
 * de [Reparaciones] y todos los demás se quedaban esperando con él, la app y CI colgadas.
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
    fun unaEscrituraAtascadaNoBloqueaALasDemas() {
        val atascada = CountDownLatch(1)
        val soltar = CountDownLatch(1)
        val conDiscoAtascado = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                atascar(super.getSharedPreferences(name, mode), atascada, soltar)
        }
        try {
            val antes = Reparaciones.pedidos(app)
            var primero = 0L
            val hilo = thread { primero = Reparaciones.pedirRecalculo(conDiscoAtascado) }
            assertTrue("La primera no llegó a escribir", atascada.await(5, TimeUnit.SECONDS))

            // Con la primera atascada en el disco, otra apunta la suya, y se quita la marca al recalcular, sin esperar.
            var segundo = 0L
            val otra = thread {
                segundo = Reparaciones.pedirRecalculo(app)
                Reparaciones.recalculado(app, segundo)
                Reparaciones.releida(app, "cuenta-inventada")
            }
            otra.join(5_000)
            assertTrue("La segunda se quedó esperando a la primera", !otra.isAlive)
            assertEquals(antes + 2, segundo)

            soltar.countDown()
            hilo.join(5_000)
            assertEquals(antes + 1, primero)
            assertEquals(antes + 2, Reparaciones.pedidos(app))
        } finally {
            soltar.countDown()
        }
    }

    /** Las preferencias de verdad, con un `commit` que avisa de que empieza y espera a [soltar] (un disco atascado). */
    private fun atascar(real: SharedPreferences, atascada: CountDownLatch, soltar: CountDownLatch): SharedPreferences =
        object : SharedPreferences by real {
            override fun edit(): SharedPreferences.Editor {
                val editor = real.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean {
                        atascada.countDown()
                        soltar.await()
                        return editor.commit()
                    }
                }
            }
        }
}
