package es.carteraconjunta.app.cartera

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.TemaConjunta
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

/**
 * La gestión de Cartera con lector de pantalla (revisión A7, que no se reproduce): cada sección plegada es un botón que se
 * anuncia con su título, lo que hay dentro y si está plegada o abierta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp")
class GestionAccesibleTest {
    @get:Rule
    val pantalla = createComposeRule()

    @Test
    fun cadaSeccionSeAnunciaConSuTituloSuResumenYSuEstado() {
        val estado = EstadoCartera.de(DatosPanel(), emptyList(), emptyList(), LocalDate.parse("2026-10-25"), Instant.parse("2026-10-25T10:00:00Z"))
        val acciones = AccionesCartera({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
        pantalla.setContent { TemaConjunta { GestionCartera(estado, emptyList(), null, false, { "Ana" }, acciones) } }

        listOf(
            "Planes semanales" to "Ninguno todavía",
            "Participaciones de partida" to "Ninguna todavía",
            "Compras deducidas" to "Ninguna todavía",
            "CSV de Trade Republic" to "Opcional: para tener cifras exactas",
            "Precios" to "Aún sin precios",
        ).forEach { (titulo, resumen) ->
            val fila = pantalla.onNode(hasText(titulo) and hasClickAction())
            fila.assert(hasText(resumen))
            fila.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            fila.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Plegada"))
        }
        pantalla.onNode(hasText("Precios") and hasClickAction()).performClick()
        pantalla.onNode(hasText("Precios") and hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Abierta"))
    }
}
