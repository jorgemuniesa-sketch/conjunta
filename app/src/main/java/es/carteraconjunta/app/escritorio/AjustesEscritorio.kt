package es.carteraconjunta.app.escritorio

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.modelo.Vista

/**
 * Lo que se elige al poner cada widget en la pantalla de inicio: qué vista enseña y si tapa los importes. Se guarda por
 * widget en las preferencias de este móvil (no viaja al otro) y se olvida al quitar el widget.
 */
internal class AjustesEscritorio(context: Context) {

    private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    /** La vista elegida para el widget [id]; null si aún no se ha elegido. */
    fun vista(id: Int): Vista? = prefs.getString(CLAVE_VISTA + id, null)?.let { guardada ->
        Vista.entries.firstOrNull { it.name.lowercase() == guardada }
    }

    /** Si el widget [id] tapa siempre sus importes, aunque en la app se vean. */
    fun ocultos(id: Int): Boolean = prefs.getBoolean(CLAVE_OCULTOS + id, false)

    /** Si el widget [id] ya se configuró alguna vez. */
    fun elegido(id: Int): Boolean = prefs.contains(CLAVE_VISTA + id)

    /** Se escribe al momento: quien lo llama pinta el widget justo después con lo elegido. */
    fun guardar(id: Int, vista: Vista, ocultos: Boolean) = prefs.edit(commit = true) {
        putString(CLAVE_VISTA + id, vista.name.lowercase())
        putBoolean(CLAVE_OCULTOS + id, ocultos)
    }

    fun olvidar(ids: IntArray) = prefs.edit {
        ids.forEach { id ->
            remove(CLAVE_VISTA + id)
            remove(CLAVE_OCULTOS + id)
        }
    }

    private companion object {
        const val ARCHIVO = "escritorio"
        const val CLAVE_VISTA = "vista_"
        const val CLAVE_OCULTOS = "ocultos_"
    }
}
