package es.carteraconjunta.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertTrue
import org.junit.Test

/** Que todo lo que se lee llega a AA (4,5 a 1) en los dos temas y en las cuatro vistas, y que con más contraste se ve más. */
class ContrasteTest {

    private fun contraste(a: Color, b: Color): Float {
        val (claro, oscuro) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (claro + 0.05f) / (oscuro + 0.05f)
    }

    private fun cadaTema(prueba: (que: String, oscuro: Boolean, tinta: Tinta) -> Unit) {
        for (oscuro in listOf(false, true)) for (vista in Vista.entries) prueba("$vista ${if (oscuro) "de noche" else "de día"}", oscuro, tintaDe(vista, oscuro))
    }

    private fun seLee(que: String, letra: Color, fondo: Color, minimo: Float = 4.5f) =
        assertTrue("$que: ${contraste(letra, fondo)}", contraste(letra, fondo) >= minimo)

    @Test
    fun todoLoQueSeLeeLlegaAAA() = cadaTema { que, oscuro, tinta ->
        val e = esquemaDe(oscuro, tinta)
        val c = ColoresConjunta.de(oscuro, tinta)
        for (papel in listOf(e.background, e.surfaceContainerLow, e.surfaceContainer)) {
            seLee("$que, tinta", e.onSurface, papel)
            seLee("$que, gris", e.onSurfaceVariant, papel)
            seLee("$que, lo que se toca", e.primary, papel)
            seLee("$que, atención", c.atencion, papel)
            seLee("$que, gana", c.positivo, papel)
            seLee("$que, pierde", c.negativo, papel)
        }
        seLee("$que, un botón", e.onPrimary, e.primary)
        seLee("$que, un aviso", c.atencion, c.atencionSuave)
        seLee("$que, un error", c.negativo, c.negativoSuave)
        seLee("$que, lo de un aviso", e.onSurface, c.atencionSuave)
        seLee("$que, el aviso breve", e.inverseOnSurface, e.inverseSurface)
        // El borde de un campo o de un interruptor apagado no es letra: basta con 3 a 1.
        seLee("$que, borde", e.outline, e.background, minimo = 3f)
    }

    @Test
    fun conMasContrasteLosGrisesYLasLineasSeVenMas() = cadaTema { que, oscuro, tinta ->
        val normal = esquemaDe(oscuro, tinta)
        val alto = esquemaDe(oscuro, tinta, contraste = true)
        seLee("$que, gris", alto.onSurfaceVariant, alto.background, minimo = 7f)
        seLee("$que, borde de un botón", alto.outlineVariant, alto.background, minimo = 3f)
        val linea = ColoresConjunta.de(oscuro, tinta, contraste = true).trazo
        assertTrue(que, contraste(linea, alto.background) > contraste(ColoresConjunta.de(oscuro, tinta).trazo, normal.background))
    }
}
