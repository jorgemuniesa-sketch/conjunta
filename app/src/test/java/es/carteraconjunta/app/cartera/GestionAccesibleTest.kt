package es.carteraconjunta.app.cartera

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performClick
import es.carteraconjunta.app.ui.Anunciado
import es.carteraconjunta.app.ui.TemaConjunta
import es.carteraconjunta.app.ui.anunciados
import org.junit.Assert.assertEquals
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
        var vista: View? = null
        pantalla.setContent {
            vista = LocalView.current
            TemaConjunta { GestionCartera(estado, estado.vistas.getValue(es.carteraconjunta.core.modelo.Vista.TOTAL), emptyList(), null, false, { "Ana" }, acciones) }
        }

        listOf(
            "Planes semanales" to "Ninguno todavía",
            "Participaciones de partida" to "Ninguna todavía",
            "Compras" to "Ninguna todavía",
            "CSV de Trade Republic" to "Pone nombre a los pagos y deja exactos los ETF",
            "Precios" to "Aún sin precios",
        ).forEach { (titulo, resumen) ->
            val fila = pantalla.onNode(hasText(titulo) and hasClickAction())
            fila.assert(hasText(resumen))
            fila.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            fila.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Plegada"))
        }
        // Y lo que de verdad le llega a TalkBack, con los nodos de Android: título, resumen, estado y botón.
        pantalla.waitForIdle()
        var leidos = emptyList<Anunciado>()
        pantalla.runOnUiThread { leidos = anunciados(vista!!) }
        val planes = leidos.single { it.nombre.startsWith("Planes semanales") }
        assertEquals(planes.toString(), "Planes semanales, Ninguno todavía", planes.nombre)
        assertEquals(planes.toString(), "Plegada", planes.estado)
        assertEquals(planes.toString(), "Button", planes.rol)
        assertEquals(5, leidos.count { it.estado == "Plegada" && it.nombre.contains(", ") })
        pantalla.onNode(hasText("Precios") and hasClickAction()).performClick()
        pantalla.onNode(hasText("Precios") and hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Abierta"))
    }
}
