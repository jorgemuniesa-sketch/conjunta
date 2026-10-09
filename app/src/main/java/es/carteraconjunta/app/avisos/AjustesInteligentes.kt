package es.carteraconjunta.app.avisos

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.avisos.TipoInteligente
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista

/**
 * Qué avisos inteligentes quiere cada persona en su móvil y de qué cuentas. Van en preferencias propias del módulo:
 * son de este móvil y no viajan al otro (cada uno elige lo suyo). De fábrica, todos encendidos menos el de la nómina, y
 * de las cuentas de quien usa el móvil y de la conjunta.
 */
class AjustesInteligentes(context: Context) {

    private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    fun activo(tipo: TipoInteligente): Boolean = prefs.getBoolean(ACTIVO + tipo.id, tipo.deFabrica)

    fun activar(tipo: TipoInteligente, encendido: Boolean) = prefs.edit { putBoolean(ACTIVO + tipo.id, encendido) }

    /** Los tipos encendidos en este móvil. */
    val activos: Set<TipoInteligente> get() = TipoInteligente.entries.filterTo(LinkedHashSet(), ::activo)

    /** Si este móvil avisa de todas las cuentas, también de las de la otra persona. Apagado, de las suyas y la conjunta. */
    var todasLasCuentas: Boolean
        get() = prefs.getBoolean(TODAS, false)
        set(valor) = prefs.edit { putBoolean(TODAS, valor) }

    /** Las cuentas de las que avisa el móvil de [yo]. */
    fun cuentasDeInteres(cuentas: List<Cuenta>, yo: Persona): Set<String> = cuentas
        .filter { todasLasCuentas || it.titular == Titular.CONJUNTA || it.titular == Titular.de(yo) }
        .mapTo(HashSet()) { it.id }

    /**
     * Las vistas cuyos presupuestos avisan en el móvil de [yo]: la suya, la conjunta y la total (que es de los dos); con
     * todas las cuentas, también la de la otra persona.
     */
    fun vistasDeInteres(yo: Persona): Set<Vista> =
        if (todasLasCuentas) Vista.entries.toSet() else setOf(if (yo == Persona.P1) Vista.P1 else Vista.P2, Vista.CONJUNTA, Vista.TOTAL)

    private companion object {
        const val ARCHIVO = "avisos_inteligentes"
        const val ACTIVO = "activo."
        const val TODAS = "todas_las_cuentas"
    }
}
