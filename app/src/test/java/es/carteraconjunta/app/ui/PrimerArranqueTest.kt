package es.carteraconjunta.app.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import es.carteraconjunta.core.Persona
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** El primer arranque de cero y quién es, al llegar todo del otro móvil: qué falta para seguir, y nada escrito se pierde. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1200dp")
class PrimerArranqueTest {

    @get:Rule
    val pantalla = createComposeRule()

    private var acabado: Triple<Persona, String, String>? = null

    private fun empezar() = pantalla.onNodeWithText("Empezar")

    @Test
    fun deCeroPideDosNombresDistintosYDeQuienEsElMovil() {
        pantalla.setContent { TemaConjunta { PantallaPrimerArranque { yo, n1, n2 -> acabado = Triple(yo, n1, n2) } } }
        pantalla.onNodeWithText("Empezar de cero").performScrollTo().performClick()
        pantalla.esperarTexto("Escribid los dos nombres para seguir.")
        empezar().assertIsNotEnabled()

        campo("Primera persona").performTextInput("Ana")
        campo("Segunda persona").performTextInput("ana ")
        pantalla.esperarTexto("Escribid dos nombres distintos para seguir.")
        pantalla.esperarTexto("Los dos nombres son iguales: poned algo que los distinga.")
        empezar().assertIsNotEnabled()

        campo("Segunda persona").performTextReplacement("Luis")
        pantalla.esperarTexto("Elegid de quién es este móvil para seguir.")

        // Volver un momento a la bienvenida no borra lo escrito.
        pantalla.onNode(hasText("Volver") and hasClickAction()).performClick()
        pantalla.esperarTexto("Empezar de cero")
        pantalla.onNodeWithText("Empezar de cero").performScrollTo().performClick()
        pantalla.esperarTexto("Elegid de quién es este móvil para seguir.")

        pantalla.onNode(hasText("Luis") and hasClickAction() and !hasSetTextAction()).performScrollTo().performClick()
        empezar().performScrollTo().assertIsEnabled().performClick()
        assertEquals(Triple(Persona.P2, "Ana", "Luis"), acabado)
    }

    @Test
    fun alLlegarTodoDelOtroSoloFaltaDecirDeQuienEsYSeDice() {
        var elegida: Persona? = null
        pantalla.setContent { TemaConjunta { PantallaQuienEs({ if (it == Persona.P1) "Ana" else "Luis" }) { elegida = it } } }
        empezar().assertIsNotEnabled()
        pantalla.esperarTexto("Elegid de quién es este móvil para seguir.")
        pantalla.onNode(hasText("Ana") and hasClickAction()).performClick()
        pantalla.esperarTexto("Elegid de quién es este móvil para seguir.", falta = true)
        empezar().assertIsEnabled().performClick()
        assertEquals(Persona.P1, elegida)
    }

    private fun campo(etiqueta: String) = pantalla.onNode(hasText(etiqueta) and hasSetTextAction())
}
