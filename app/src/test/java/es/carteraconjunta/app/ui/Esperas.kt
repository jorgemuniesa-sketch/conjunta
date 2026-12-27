package es.carteraconjunta.app.ui

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText

/**
 * Espera a que haya en pantalla un [texto] (o, con [falta], a que deje de haberlo): los datos llegan de Room y los cálculos
 * se hacen fuera del hilo principal. Si no llega, el fallo dice qué hay en la pantalla.
 */
fun ComposeContentTestRule.esperarTexto(texto: String, subcadena: Boolean = false, falta: Boolean = false, limite: Long = 10_000) = try {
    waitUntil(timeoutMillis = limite) { onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty() != falta }
} catch (e: ComposeTimeoutException) {
    throw AssertionError("${if (falta) "No se va" else "No llega"} «$texto». En pantalla: ${textos()}", e)
}

/** Todo lo que se lee ahora en la pantalla, de arriba abajo; lo que solo se dice a quien no ve, entre corchetes. */
fun ComposeContentTestRule.textos(): String {
    fun de(n: SemanticsNode): List<String> =
        n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().map { "[$it]" } +
            n.children.flatMap(::de)
    return onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap(::de).joinToString(" | ")
}
