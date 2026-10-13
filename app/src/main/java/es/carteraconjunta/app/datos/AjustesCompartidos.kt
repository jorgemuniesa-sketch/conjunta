package es.carteraconjunta.app.datos

import es.carteraconjunta.app.datos.db.AjusteCompartidoE
import es.carteraconjunta.app.datos.db.BaseDatos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/**
 * Ajustes que tienen que ser iguales en los dos móviles y no tienen tabla propia: van en `shared_settings` y viajan
 * como las demás tablas. Cada módulo usa ids que empiezan por su nombre (`bancos.saldos:<cuenta>`,
 * `recibos.oculto:<clave>`…) y solo escribe los suyos. De cada ajuste gana el último cambio, se haga en el móvil que se haga.
 *
 * Lo cambiado aquí se ve al momento en [valores] y se guarda en segundo plano, en orden; lo que llega del otro móvil
 * se ve en cuanto la sincronización lo guarda. Cada escritura sella la hora ([ahora]) y el móvil ([origen]); quitar es
 * marcar `borrado`.
 */
class AjustesCompartidos(
    private val db: BaseDatos,
    ambito: CoroutineScope,
    private val origen: () -> String,
    private val ahora: () -> Long,
) {

    private val dao get() = db.ajustesCompartidos()
    private val estado = MutableStateFlow<Map<String, String>>(emptyMap())
    private val leido = MutableStateFlow(false)

    /** Cambios hechos aquí que aún no están guardados. Mientras haya alguno, manda lo que se ve y no lo guardado. */
    private val pendientes = MutableStateFlow(0)
    private val escrituras = Channel<AjusteCompartidoE>(Channel.UNLIMITED)

    /** Los ajustes vivos, por id. Hasta la primera lectura está vacío: para decidir algo, usa [leidos] o [esperar]. */
    val valores: StateFlow<Map<String, String>> = estado.asStateFlow()

    /** Los ajustes vivos y cada cambio, sin dar nada hasta haber leído lo guardado. */
    val leidos: Flow<Map<String, String>> =
        combine(estado, leido) { valores, yaLeido -> valores.takeIf { yaLeido } }.mapNotNull { it }.distinctUntilChanged()

    init {
        // Lo guardado, y cada cambio que llega del otro móvil.
        // Si la base de datos se cierra (al restaurar una copia, o al acabar una prueba), se deja de escuchar sin romper nada.
        ambito.launch { dao.vivos().catch { }.collect(::publicar) }
        // Las escrituras, de una en una y en el orden en que se hicieron.
        ambito.launch {
            for (fila in escrituras) {
                // Si no se puede guardar, lo que se ve vuelve a ser lo guardado en la lectura de después.
                runCatching { dao.guardar(fila) }
                val ultima = synchronized(this@AjustesCompartidos) {
                    pendientes.value -= 1
                    pendientes.value == 0
                }
                if (ultima) runCatching { dao.leer() }.getOrNull()?.let(::publicar)
            }
        }
    }

    /** El valor de [id] y cada vez que cambia; null si no lo hay. No da nada hasta haber leído lo guardado. */
    fun valor(id: String): Flow<String?> = leidos.map { it[id] }.distinctUntilChanged()

    /** Los ajustes cuyo id empieza por [prefijo], sin el prefijo, y cada vez que cambian. */
    fun conPrefijo(prefijo: String): Flow<Map<String, String>> =
        leidos.map { todos -> todos.filterKeys { it.startsWith(prefijo) }.mapKeys { it.key.removePrefix(prefijo) } }
            .distinctUntilChanged()

    /** Los ajustes una vez leídos de la base de datos. */
    suspend fun esperar(): Map<String, String> {
        leido.first { it }
        return estado.value
    }

    /** Espera a que lo cambiado aquí esté guardado. */
    suspend fun asentar() {
        pendientes.first { it == 0 }
    }

    /** Guarda [valor] en [id]. Si ya tenía ese valor no escribe nada: no hay cambio que mandar al otro móvil. */
    @Synchronized
    fun guardar(id: String, valor: String) {
        if (estado.value[id] == valor) return
        cambiar(estado.value + (id to valor), AjusteCompartidoE(id, valor, ahora(), origen()))
    }

    /** Quita [id] (lo marca como borrado). Si no estaba, no escribe nada. */
    @Synchronized
    fun quitar(id: String) {
        val antes = estado.value[id] ?: return
        cambiar(estado.value - id, AjusteCompartidoE(id, antes, ahora(), origen(), borrado = true))
    }

    private fun cambiar(nuevos: Map<String, String>, fila: AjusteCompartidoE) {
        pendientes.value += 1
        estado.value = nuevos
        escrituras.trySend(fila)
    }

    private fun publicar(filas: List<AjusteCompartidoE>) = synchronized(this) {
        if (pendientes.value == 0) estado.value = filas.associate { it.id to it.value }
        leido.value = true
    }
}
