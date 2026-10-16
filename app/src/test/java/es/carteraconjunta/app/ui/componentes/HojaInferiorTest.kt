package es.carteraconjunta.app.ui.componentes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Una hoja con un formulario más alto que la pantalla (conectar un banco con la letra grande en un móvil pequeño) deja
 * llegar a su botón de abajo: antes no se desplazaba y «Ir al banco» quedaba fuera, sin poder tocarlo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "es-rES-w360dp-h520dp")
class HojaInferiorTest {

    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun elBotonDeAbajoSeAlcanzaAunqueNoQuepa() {
        pantalla.setContent {
            TemaConjunta {
                HojaInferior(alCerrar = {}, titulo = "Conectar banco", desplazable = true) {
                    Box(Modifier.fillMaxWidth().height(700.dp))
                    Button(onClick = {}) { Text("Ir al banco") }
                }
            }
        }
        pantalla.onNodeWithText("Ir al banco").performScrollTo().assertIsDisplayed()
    }
}
