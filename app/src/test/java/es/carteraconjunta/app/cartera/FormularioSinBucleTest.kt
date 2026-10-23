package es.carteraconjunta.app.cartera

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * El formulario de un ETF que ya existe (ISIN fijo, ticker, nombre, índice y TER puestos) se mide una vez y se queda
 * quieto. Con el ancho de diálogo del sistema, Android mide la ventana primero al ancho preferido de un diálogo y luego
 * al de la pantalla; la etiqueta del TER, larga y ya arriba del campo por tener valor, se partía en dos líneas en una
 * pasada y no en la otra, el campo cambiaba de alto y la ventana se volvía a medir sin parar: en el móvil,
 * fotogramas sin fin mientras estaba abierto; en las capturas (`cartera-un-etf-editar`), un bucle que acababa en
 * OutOfMemoryError. Se cuentan las tareas del hilo principal tras abrirlo: sin bucle son unas decenas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp-port-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormularioSinBucleTest {

    @Test
    fun editarUnEtfNoSeMideSinParar() {
        ActivityScenario.launch(ComponentActivity::class.java).use { escenario ->
            escenario.onActivity { it.setContent { TemaConjunta { DialogoFondo(BaseDePrueba.WORLD, {}, {}, null) } } }
            val looper = shadowOf(Looper.getMainLooper())
            var tareas = 0
            while (!looper.isIdle && tareas < LIMITE) {
                looper.runOneTask()
                tareas++
            }
            assertTrue("El formulario sigue midiéndose tras $tareas tareas", tareas < LIMITE)
        }
    }

    private companion object {
        const val LIMITE = 2_000
    }
}
