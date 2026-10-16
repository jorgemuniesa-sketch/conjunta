package es.carteraconjunta.app.estabilidad

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * Lo que una pantalla calcula en otro hilo (`withContext(LocalCalculo…)`, `flowOn`, una lectura de Room) vuelve al hilo
 * principal antes de tocar la pantalla, como en el móvil.
 *
 * En el móvil eso lo asegura Compose. En las pruebas depende de la regla: la de antes (`junit4.createComposeRule`)
 * seguía en el hilo del cálculo (`DefaultDispatcher-worker`) y de ahí salían los fallos sueltos de CI
 * («CalledFromWrongThreadException» en `requestLayout`, «removeObserver must be called on the main thread»). Las pruebas
 * usan la de `junit4.v2`, que vuelve siempre al principal; esta prueba lo comprueba.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HilosDeLaPantallaTest {

    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun loQueVuelveDeUnCalculoSigueEnElHiloPrincipal() {
        val hilos = Collections.synchronizedList(mutableListOf<String>())
        pantalla.setContent {
            LaunchedEffect(Unit) {
                withContext(Dispatchers.Default) { Thread.sleep(5) }
                hilos += hilo()
            }
        }
        pantalla.waitUntil(5_000) { hilos.isNotEmpty() }
        assertEquals(listOf(PRINCIPAL), hilos.toList())
    }

    @Test
    fun loQueLlegaDeOtroHiloSePintaEnElPrincipal() {
        val hilos = Collections.synchronizedSet(mutableSetOf<String>())
        val cambios = flow {
            repeat(VECES) {
                Thread.sleep(2)
                emit(it)
            }
        }.flowOn(Dispatchers.Default)
        pantalla.setContent {
            val n by cambios.collectAsStateWithLifecycle(-1)
            hilos += hilo()
            // Lo que cambia con cada valor quita y pone un efecto con ciclo de vida, como al cambiar de pantalla.
            if (n % 2 == 0) {
                Column {
                    Text("par $n")
                    ConObservador()
                }
            } else {
                Text("impar $n")
            }
        }
        // Mientras llegan valores, el hilo principal no siempre está libre (como en las pruebas que esperan).
        repeat(40) {
            Thread.sleep(5)
            pantalla.waitForIdle()
        }
        pantalla.waitUntil(20_000) { pantalla.onAllNodes(hasText("impar ${VECES - 1}")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(setOf(PRINCIPAL), hilos.toSet())
    }

    @Composable
    private fun ConObservador() {
        LifecycleStartEffect(Unit) { onStopOrDispose { } }
    }

    private fun hilo(): String = if (Looper.myLooper() == Looper.getMainLooper()) PRINCIPAL else Thread.currentThread().name

    private companion object {
        const val VECES = 200
        const val PRINCIPAL = "principal"
    }
}
