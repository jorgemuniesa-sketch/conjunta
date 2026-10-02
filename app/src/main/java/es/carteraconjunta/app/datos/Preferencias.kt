package es.carteraconjunta.app.datos

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Persona

/** Ajustes sin secretos: quién usa este móvil y cómo se llama cada uno. */
class Preferencias(context: Context) {

    private val prefs = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

    val configurada: Boolean get() = yo != null

    /** Identificador de este móvil para la unión de cambios entre los dos móviles. Se crea una vez. */
    val origen: String
        get() = prefs.getString("origen", null) ?: java.util.UUID.randomUUID().toString().also { nuevo ->
            prefs.edit(commit = true) { putString("origen", nuevo) }
        }

    val yo: Persona? get() = prefs.getString("yo", null)?.let(Persona::deId)

    /** Qué tarjetas salen en Inicio y en qué orden (ver `DisposicionInicio`). Es de este móvil: no viaja al otro. */
    var disposicionInicio: String?
        get() = prefs.getString("inicio_tarjetas", null)
        set(valor) = prefs.edit { putString("inicio_tarjetas", valor) }

    /**
     * Si los avisos enseñan su detalle (banco, cuenta, importes) también con el móvil bloqueado. Apagado, que es lo
     * de fábrica, ahí solo se ve que hay un aviso (ver `Notificador`). Es de este móvil: no viaja al otro.
     */
    var avisosConDetalle: Boolean
        get() = prefs.getBoolean("avisos_detalle_bloqueado", false)
        set(valor) = prefs.edit { putBoolean("avisos_detalle_bloqueado", valor) }

    /** Lo último que guardó el reloj con el que se sellan los cambios (ver `RelojDeCambios`). No es un dato de nadie. */
    var relojDeCambios: Long
        get() = prefs.getLong("reloj_cambios", 0L)
        set(valor) = prefs.edit { putLong("reloj_cambios", valor) }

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
