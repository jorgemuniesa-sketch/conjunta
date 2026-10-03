package es.carteraconjunta.app.pareja

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import es.carteraconjunta.app.datos.db.AjusteParejaE
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.categorias.Texto
import es.carteraconjunta.core.pareja.AsignacionManual
import es.carteraconjunta.core.pareja.ClaveMovimiento
import es.carteraconjunta.core.pareja.ReglasPareja
import es.carteraconjunta.core.pareja.Reparto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException

/** Lo que la pareja ha acordado y marcado para repartir las aportaciones a la conjunta entre las dos personas. */
data class AjustesPareja(
    /** Las palabras propias de cada persona, ya sin mayúsculas ni tildes, en el orden en que se añadieron. */
    val palabras: Map<Persona, List<String>>,
    val reparto: Reparto,
    val asignaciones: Map<ClaveMovimiento, AsignacionManual>,
) {
    fun palabrasDe(persona: Persona): List<String> = palabras[persona].orEmpty()

    fun reglas(nombres: Map<Persona, String>) = ReglasPareja(nombres, palabras, asignaciones)

    companion object {
        /** Sin palabras propias ni nada marcado a mano, y a partes iguales. */
        val DE_FABRICA = AjustesPareja(Persona.entries.associateWith { emptyList() }, Reparto.A_PARTES_IGUALES, emptyMap())
    }
}

/** Lo que pasa al añadir una palabra propia de una persona. */
enum class ResultadoPalabraPropia { ANADIDA, VACIA, YA_ESTA, DE_LA_OTRA }

/** Tabla `pair_settings`. Solo la escribe este módulo (y la sincronización con lo que llega del otro móvil). */
@Dao
interface ParejaDao {

    @Query("SELECT * FROM pair_settings WHERE borrado = 0 ORDER BY actualizado_en, id")
    fun vivos(): Flow<List<AjusteParejaE>>

    @Query("SELECT * FROM pair_settings WHERE borrado = 0 ORDER BY actualizado_en, id")
    suspend fun leer(): List<AjusteParejaE>

    @Upsert
    suspend fun guardar(fila: AjusteParejaE)
}

/**
 * Los acuerdos de la pareja sobre la cuenta conjunta: las palabras propias de cada persona, el reparto acordado y las
 * aportaciones asignadas a mano. Van en la tabla `pair_settings` y viajan al otro móvil como las demás tablas, para
 * que los dos enseñen las mismas cuentas: de cada ajuste gana el último cambio. [nombre] da el nombre actual de cada
 * persona, que cuenta como una palabra más y no se puede repetir.
 *
 * Un cambio hecho aquí se ve al momento ([ajustes]) y se guarda en segundo plano, en orden; lo que llega del otro
 * móvil se ve en cuanto se guarda. Cada escritura sella la hora ([ahora]) y el móvil ([origen]); quitar es marcar.
 */
class AcuerdosPareja(
    private val db: BaseDatos,
    ambito: CoroutineScope,
    private val origen: () -> String,
    private val ahora: () -> Long,
    private val nombre: (Persona) -> String,
) {

    private val dao get() = db.pareja()
    private val estado = MutableStateFlow(AjustesPareja.DE_FABRICA)
    private val leido = MutableStateFlow(false)

    /** Cambios hechos aquí que aún no están guardados. Mientras haya alguno, manda lo que se ve y no lo guardado. */
    private val pendientes = MutableStateFlow(0)
    private val escrituras = Channel<AjusteParejaE>(Channel.UNLIMITED)

    /** Los ajustes de ahora; quien los mira se entera de cada cambio. Hasta la primera lectura son los de fábrica. */
    val ajustes: StateFlow<AjustesPareja> = estado.asStateFlow()

    /** Lo mismo, pero sin dar nada hasta haber leído lo guardado: para calcular sin enseñar antes un reparto que no es. */
    val leidos: Flow<AjustesPareja> =
        combine(estado, leido) { ajustes, yaLeido -> ajustes.takeIf { yaLeido } }.mapNotNull { it }.distinctUntilChanged()

    init {
        // Lo guardado, y cada cambio que llega del otro móvil.
        ambito.launch { dao.vivos().collect(::publicar) }
        // Las escrituras, de una en una y en el orden en que se hicieron.
        ambito.launch {
            for (fila in escrituras) {
                // Si no se puede guardar, lo que se ve vuelve a ser lo guardado en la lectura de después.
                runCatching { dao.guardar(fila) }
                val ultima = synchronized(this@AcuerdosPareja) {
                    pendientes.value -= 1
                    pendientes.value == 0
                }
                if (ultima) runCatching { dao.leer() }.getOrNull()?.let(::publicar)
            }
        }
    }

    /** Los ajustes una vez leídos de la base de datos. */
    suspend fun esperar(): AjustesPareja {
        leido.first { it }
        return estado.value
    }

    /** Espera a que lo cambiado aquí esté guardado. */
    suspend fun asentar() {
        pendientes.first { it == 0 }
    }

    private fun publicar(filas: List<AjusteParejaE>) = synchronized(this) {
        if (pendientes.value == 0) estado.value = deFilas(filas)
        leido.value = true
    }

    /**
     * Añade [texto] a las palabras de [persona], sin mayúsculas ni tildes. No se añade si está vacía, si ya es suya (o
     * es su nombre) o si es de la otra persona: una palabra de las dos no distinguiría nada.
     */
    @Synchronized
    fun anadirPalabra(persona: Persona, texto: String): ResultadoPalabraPropia {
        val palabra = Texto.normalizar(texto).take(LARGO_MAXIMO).trim()
        if (palabra.isEmpty()) return ResultadoPalabraPropia.VACIA
        val actuales = estado.value
        if (palabra in actuales.palabrasDe(persona) || palabra == Texto.normalizar(nombre(persona))) return ResultadoPalabraPropia.YA_ESTA
        if (palabra in actuales.palabrasDe(persona.otra) || palabra == Texto.normalizar(nombre(persona.otra))) {
            return ResultadoPalabraPropia.DE_LA_OTRA
        }
        cambiar(
            actuales.copy(palabras = actuales.palabras + (persona to (actuales.palabrasDe(persona) + palabra))),
            fila(PALABRA + palabra, persona.id),
        )
        return ResultadoPalabraPropia.ANADIDA
    }

    @Synchronized
    fun quitarPalabra(persona: Persona, palabra: String) {
        val actuales = estado.value
        if (palabra !in actuales.palabrasDe(persona)) return
        cambiar(
            actuales.copy(palabras = actuales.palabras + (persona to (actuales.palabrasDe(persona) - palabra))),
            fila(PALABRA + palabra, persona.id, borrado = true),
        )
    }

    @Synchronized
    fun cambiarReparto(reparto: Reparto) {
        val actuales = estado.value
        if (actuales.reparto != reparto) cambiar(actuales.copy(reparto = reparto), fila(REPARTO, reparto.porcentajeP1.toString()))
    }

    /** Asigna a mano la entrada [clave]; con [asignacion] null vuelve a decidirse sola. */
    @Synchronized
    fun asignar(clave: ClaveMovimiento, asignacion: AsignacionManual?) {
        val actuales = estado.value
        if (actuales.asignaciones[clave] == asignacion) return
        val nuevas = if (asignacion == null) actuales.asignaciones - clave else actuales.asignaciones + (clave to asignacion)
        cambiar(actuales.copy(asignaciones = nuevas), fila(idDe(clave), asignacion?.id.orEmpty(), borrado = asignacion == null))
    }

    private fun fila(id: String, valor: String, borrado: Boolean = false) = AjusteParejaE(id, valor, ahora(), origen(), borrado)

    /** Se llama con el candado de esta clase: lo nuevo se ve ya y la fila se guarda en su turno. */
    private fun cambiar(nuevos: AjustesPareja, fila: AjusteParejaE) {
        pendientes.value += 1
        estado.value = nuevos
        escrituras.trySend(fila)
    }

    companion object {
        const val LARGO_MAXIMO = 40

        const val REPARTO = "reparto"
        const val PALABRA = "palabra:"
        const val ASIGNACION = "asignacion:"

        /** El id de la fila de una entrada asignada a mano. Los identificadores de los bancos traen cualquier carácter. */
        fun idDe(clave: ClaveMovimiento): String = ASIGNACION + JSONArray(listOf(clave.cuentaId, clave.id)).toString()

        /**
         * Los ajustes que dicen [filas], que vienen por orden de cambio. Indulgente: una fila que no se entiende (de
         * otra versión de la app, o tocada a mano) se salta en vez de tumbar la pantalla.
         */
        fun deFilas(filas: List<AjusteParejaE>): AjustesPareja {
            val palabras = Persona.entries.associateWith { ArrayList<String>() }
            var reparto = Reparto.A_PARTES_IGUALES
            val asignaciones = LinkedHashMap<ClaveMovimiento, AsignacionManual>()
            for (fila in filas) {
                if (fila.borrado) continue
                when {
                    fila.id == REPARTO -> reparto = Reparto.deGuardado(fila.value.toIntOrNull())
                    fila.id.startsWith(PALABRA) -> {
                        val palabra = fila.id.removePrefix(PALABRA)
                        val persona = Persona.entries.firstOrNull { it.id == fila.value } ?: continue
                        if (palabra.isEmpty() || palabra.length > LARGO_MAXIMO || palabra != Texto.normalizar(palabra)) continue
                        palabras.getValue(persona) += palabra
                    }
                    fila.id.startsWith(ASIGNACION) -> {
                        val clave = claveDe(fila.id.removePrefix(ASIGNACION)) ?: continue
                        asignaciones[clave] = AsignacionManual.deId(fila.value) ?: continue
                    }
                }
            }
            return AjustesPareja(palabras, reparto, asignaciones)
        }

        private fun claveDe(json: String): ClaveMovimiento? = try {
            val partes = JSONArray(json)
            if (partes.length() == 2) ClaveMovimiento(partes.getString(0), partes.getString(1)) else null
        } catch (e: JSONException) {
            null
        }
    }
}
