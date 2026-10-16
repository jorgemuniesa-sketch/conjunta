package es.carteraconjunta.app.ui.componentes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Una cifra que cambia por otra del mismo ancho se vuelve a pintar. Con cifras de ancho fijo, «-514,70 €» y «-212,40 €»
 * miden lo mismo: el tamaño no cambiaba, no se repintaba y en la cabecera de Movimientos seguían las cifras de la
 * persona de antes al cambiar de Jorge a Nerea (13/10/2026).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-rES-w411dp-h891dp")
class TextoImporteTest {

    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun otraCifraDelMismoAnchoSeVuelveAPintar() {
        var texto by mutableStateOf("-514,70\u00A0€")
        pantalla.setContent { TemaConjunta { TextoImporte(texto, Modifier.testTag("cifra")) } }
        pantalla.waitForIdle()
        val antes = pantalla.onNodeWithTag("cifra").captureToImage().asAndroidBitmap()
        texto = "-212,40\u00A0€"
        pantalla.waitForIdle()
        val despues = pantalla.onNodeWithTag("cifra").captureToImage().asAndroidBitmap()
        assertFalse("Se ve la cifra de antes", antes.sameAs(despues))
    }
}
