package es.carteraconjunta.app.pareja

import android.content.Context
import androidx.core.content.edit
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.ReglasPareja
import es.carteraconjunta.core.pareja.Reparto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException

/** Lo que este móvil guarda para repartir las aportaciones a la conjunta entre las dos personas. */
data class AjustesPareja(
    /** Las palabras propias de cada persona, ya sin mayúsculas ni tildes, en el orden en que se añadieron. */
    val palabras: Map<Persona, List<String>>,
    val reparto: Reparto,
    val asignaciones: Map<ClaveMovimiento, AsignacionManual>,
) {
    fun palabrasDe(persona: Persona): List<String> = palabras[persona].orEmpty()

    fun reglas(nombres: Map<Persona, String>) = ReglasPareja(nombres, palabras, asignaciones)
}

/** Lo que pasa al añadir una palabra propia de una persona. */
enum class ResultadoPalabraPropia { ANADIDA, VACIA, YA_ESTA, DE_LA_OTRA }

/**
 * Los ajustes del módulo de pareja: las palabras propias de cada persona, el reparto acordado y las aportaciones
 * asignadas a mano. Van en su propio archivo de preferencias y son de este móvil: no viajan al otro ni entran en las
 * copias. [nombre] da el nombre actual de cada persona, que cuenta como una palabra más y no se puede repetir.
 */
class PreferenciasPareja(context: Context, private val nombre: (Persona) -> String) {

    private val prefs = context.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)
    private val estado = MutableStateFlow(leer())

    /** Los ajustes de ahora; quien los mira se entera de cada cambio. */
    val ajustes: StateFlow<AjustesPareja> = estado.asStateFlow()

    /**
     * Añade [texto] a las palabras de [persona], sin mayúsculas ni tildes. No se añade si está vacía, si ya es suya (o
     * es su nombre) o si es de la otra persona: una palabra de las dos no distinguiría nada.
     */
    @Synchronized
    fun anadirPalabra(persona: Persona, texto: String): ResultadoPalabraPropia {
        val palabra = Texto.normalizar(texto).take(LARGO_MAXIMO).trim()
        if (palabra.isEmpty()) return ResultadoPalabraPropia.VACIA
        val ahora = estado.value
        if (palabra in ahora.palabrasDe(persona) || palabra == Texto.normalizar(nombre(persona))) return ResultadoPalabraPropia.YA_ESTA
        if (palabra in ahora.palabrasDe(persona.otra) || palabra == Texto.normalizar(nombre(persona.otra))) {
            return ResultadoPalabraPropia.DE_LA_OTRA
        }
        guardar(ahora.copy(palabras = ahora.palabras + (persona to (ahora.palabrasDe(persona) + palabra))))
        return ResultadoPalabraPropia.ANADIDA
    }

    @Synchronized
    fun quitarPalabra(persona: Persona, palabra: String) {
        val ahora = estado.value
        if (palabra !in ahora.palabrasDe(persona)) return
        guardar(ahora.copy(palabras = ahora.palabras + (persona to (ahora.palabrasDe(persona) - palabra))))
    }

    @Synchronized
    fun cambiarReparto(reparto: Reparto) {
        val ahora = estado.value
        if (ahora.reparto != reparto) guardar(ahora.copy(reparto = reparto))
    }

    /** Asigna a mano la entrada [clave]; con [asignacion] null vuelve a decidirse sola. */
    @Synchronized
    fun asignar(clave: ClaveMovimiento, asignacion: AsignacionManual?) {
        val ahora = estado.value
        if (ahora.asignaciones[clave] == asignacion) return
        val nuevas = if (asignacion == null) ahora.asignaciones - clave else ahora.asignaciones + (clave to asignacion)
        guardar(ahora.copy(asignaciones = nuevas))
    }

    private fun guardar(nuevos: AjustesPareja) {
        prefs.edit {
            Persona.entries.forEach { p -> putString(clavePalabras(p), JSONArray(nuevos.palabrasDe(p)).toString()) }
            putInt(CLAVE_REPARTO, nuevos.reparto.porcentajeP1)
            val filas = JSONArray()
            nuevos.asignaciones.forEach { (clave, valor) -> filas.put(JSONArray(listOf(clave.cuentaId, clave.id, valor.id))) }
            putString(CLAVE_ASIGNACIONES, filas.toString())
        }
        estado.value = nuevos
    }

    /** Indulgente: lo que no se entiende se salta en vez de tumbar la app. */
    private fun leer(): AjustesPareja {
        val palabras = Persona.entries.associateWith { p ->
            lista(prefs.getString(clavePalabras(p), null)) { filas, i -> Texto.normalizar(filas.getString(i)).takeIf { it.isNotEmpty() } }.distinct()
        }
        val reparto = Reparto.deGuardado(if (prefs.contains(CLAVE_REPARTO)) prefs.getInt(CLAVE_REPARTO, 0) else null)
        val asignaciones = lista(prefs.getString(CLAVE_ASIGNACIONES, null)) { filas, i ->
            val fila = filas.getJSONArray(i)
            AsignacionManual.deId(fila.getString(2))?.let { ClaveMovimiento(fila.getString(0), fila.getString(1)) to it }
        }.toMap()
        return AjustesPareja(palabras, reparto, asignaciones)
    }

    private fun <T : Any> lista(json: String?, leer: (JSONArray, Int) -> T?): List<T> {
        if (json == null) return emptyList()
        val filas = try {
            JSONArray(json)
        } catch (e: JSONException) {
            return emptyList()
        }
        return (0 until filas.length()).mapNotNull { i ->
            try {
                leer(filas, i)
            } catch (e: JSONException) {
                null
            }
        }
    }

    companion object {
        const val ARCHIVO = "pareja"
        const val LARGO_MAXIMO = 40

        private const val CLAVE_REPARTO = "reparto_p1"
        private const val CLAVE_ASIGNACIONES = "asignaciones"

        private fun clavePalabras(persona: Persona) = "palabras_${persona.id}"
    }
}
