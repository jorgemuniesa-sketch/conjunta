package es.carteraconjunta.app.avisos

import android.content.Intent
import es.carteraconjunta.core.Persona
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lo que pide abrir un aviso tocado. El de cuadrar la cartera lleva a la pestaña Cartera (con el extra de los widgets,
 * `AperturaDesdeWidget`) y, aquí, a la pantalla de cuadrar de la persona del móvil.
 *
 * Enganche (del integrador):
 * - `MainActivity.onCreate` y `onNewIntent`: `AperturaDesdeAviso.recoger(intent)`, junto al de los widgets.
 * - `PantallaCartera`: cuando tiene su estado, si [cuadre] no es null abre el cuadre de esa persona y llama a [atendido].
 */
object AperturaDesdeAviso {

    internal const val EXTRA_CUADRAR = "es.carteraconjunta.app.avisos.CUADRAR"

    private val pedido = MutableStateFlow<Persona?>(null)

    /** La persona cuya pantalla de cuadrar pidió abrir el último aviso tocado, aún sin atender. */
    val cuadre: StateFlow<Persona?> = pedido.asStateFlow()

    /** Apunta lo que pide [intent] si viene del aviso de cuadrar; si no, no hace nada. */
    fun recoger(intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_CUADRAR) ?: return
        pedido.value = Persona.entries.firstOrNull { it.id == id } ?: return
    }

    fun atendido() {
        pedido.value = null
    }
}
