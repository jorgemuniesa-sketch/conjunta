package es.carteraconjunta.app.avisos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Ajustes > Copias > Exportar datos: lo de dentro del diálogo de la contraseña. Lo que falta para que el botón se
 * encienda se dice desde el principio (DISENO.md, *Formularios cortos*: nunca un botón gris sin explicación) y el
 * interruptor es el de la marca, que se lee como interruptor. Sin el diálogo: en Robolectric un diálogo con campos no
 * llega a reposar.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class DialogoContrasenaTest {

    @get:Rule
    val pantalla = createComposeRule()

    private fun montar() {
        pantalla.setContent {
            TemaConjunta {
                var sin by remember { mutableStateOf(false) }
                var contrasena by remember { mutableStateOf("") }
                var repetida by remember { mutableStateOf("") }
                CamposContrasenaExportar(sin, { sin = it }, contrasena, { contrasena = it }, repetida, { repetida = it })
            }
        }
    }

    @Test
    fun loQueFaltaSeDiceAntesDeEscribirNada() {
        montar()
        // Sin haber escrito nada ya se ve qué hace falta (antes solo salía como error al empezar a escribir).
        pantalla.onNodeWithText("Al menos 8 caracteres.").assertExists()
        pantalla.onNode(hasText("Contraseña") and !isToggleable()).performTextInput("una frase larga")
        pantalla.onNodeWithText("Repetidla").performTextInput("otra")
        pantalla.onNodeWithText("No es la misma que arriba.").assertExists()
    }

    @Test
    fun elInterruptorEsElDeLaMarcaYQuitarlaAvisa() {
        montar()
        val interruptor = pantalla.onNode(hasText("Ponerle contraseña") and isToggleable())
        interruptor.assertIsOn().performClick()
        interruptor.assertIsOff()
        pantalla.onNodeWithText("Sin contraseña, cualquiera que tenga el archivo puede leer vuestros movimientos, saldos e IBAN.")
            .assertExists()
    }
}
