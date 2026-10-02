package es.carteraconjunta.app.datos

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Persona

/** Ajustes sin secretos: quién usa este móvil y cómo se llama cada uno. */
class Preferencias(context: Context) {

    private val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

    val configurada: Boolean get() = yo != null

    val yo: Persona? get() = prefs.getString("yo", null)?.let(Persona::deId)

    fun nombre(persona: Persona): String =
        prefs.getString("nombre_${persona.id}", null) ?: if (persona == Persona.P1) "Persona 1" else "Persona 2"

    fun guardarPrimerArranque(yo: Persona, nombreP1: String, nombreP2: String) {
        prefs.edit {
            putString("yo", yo.id)
            putString("nombre_p1", nombreP1.trim())
            putString("nombre_p2", nombreP2.trim())
        }
    }

    fun guardarNombre(persona: Persona, nombre: String) {
        prefs.edit { putString("nombre_${persona.id}", nombre.trim()) }
    }
}
