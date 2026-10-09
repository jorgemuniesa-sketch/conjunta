package es.carteraconjunta.app.movimientos

import androidx.room.withTransaction
import es.carteraconjunta.app.AppConjunta
import es.carteraconjunta.app.datos.db.BaseDatos
import es.carteraconjunta.app.datos.db.NotaMovimientoE
import es.carteraconjunta.core.etiquetas.Anotaciones
import es.carteraconjunta.core.etiquetas.Etiquetas
import es.carteraconjunta.core.etiquetas.IdMovimiento
import es.carteraconjunta.core.etiquetas.NotaMovimiento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Las notas y las etiquetas de los movimientos (tabla `movement_notes`). */
val AppConjunta.notas: RepositorioNotas
    get() = servicio("movimientos.notas") { RepositorioNotas(db, { preferencias.origen }, ::ahora) }

/**
 * Lo que cambió al poner (o quitar) una etiqueta a muchos movimientos a la vez, con lo que hace falta para deshacerlo:
 * solo se toca lo que cambió, así que deshacer no pisa lo que se haya escrito después en esos movimientos.
 */
data class Lote(
    /** La etiqueta, como se guardó. */
    val etiqueta: String,
    val clave: String,
    /** Los movimientos que cambiaron: los que no la llevaban (o la llevaban, si se quitó). */
    val cambiados: List<IdMovimiento>,
    /** Cuántos de los pedidos ya la llevaban y se quedaron como estaban. */
    val yaLaLlevaban: Int,
    /** true si el lote quitó la etiqueta (al borrarla) en vez de ponerla. */
    val quitada: Boolean = false,
)

/**
 * Las notas y las etiquetas de los movimientos. Van en su propia tabla, aparte de `movements`, para que una lectura
 * del banco, que reescribe la fila del movimiento, no pise lo escrito a mano. Cada escritura sella `actualizado_en` y
 * `origen` para que viaje al otro móvil, y no se escribe nada si no cambia nada. Un movimiento que se queda sin nota y
 * sin etiquetas tiene su fila marcada como borrada. Leer y escribir van juntos en una transacción: dos cambios a la vez
 * (la nota que se guarda sola y una etiqueta que se pone) no se pisan.
 */
class RepositorioNotas(
    private val db: BaseDatos,
    private val origen: () -> String,
    private val ahora: () -> Long,
) {
    private val dao get() = db.notas()

    /**
     * Las notas y las etiquetas de todos los movimientos, y las etiquetas que hay, vivas: cambian con cada nota, también
     * con las que llegan del otro móvil. Se leen y se ordenan fuera del hilo de la pantalla.
     */
    val anotaciones: Flow<Anotaciones> =
        dao.vivas().map { filas -> Anotaciones.de(filas.map(::aNota)) }.flowOn(Dispatchers.Default)

    /** Las anotaciones de ahora mismo, leídas de la tabla. */
    suspend fun leer(): Anotaciones = Anotaciones.de(dao.leer().map(::aNota))

    /** Cambia la nota de un movimiento (vacía, la quita). Sus etiquetas no se tocan. */
    suspend fun guardarNota(cuentaId: String, movimientoId: String, texto: String) = db.withTransaction {
        val previa = viva(cuentaId, movimientoId)
        guardarSiCambia(cuentaId, movimientoId, previa, texto, etiquetasDe(previa))
    }

    /**
     * Le pone a un movimiento la etiqueta [etiqueta]. Si ya existe en otros movimientos (sin contar mayúsculas ni
     * tildes), se guarda como se escribió la primera vez. Devuelve cómo se guardó, o null si no vale.
     */
    suspend fun anadirEtiqueta(cuentaId: String, movimientoId: String, etiqueta: String): String? = db.withTransaction {
        val forma = leer().comoSeGuarda(etiqueta) ?: return@withTransaction null
        val previa = viva(cuentaId, movimientoId)
        guardarSiCambia(cuentaId, movimientoId, previa, previa?.note.orEmpty(), Etiquetas.anadir(etiquetasDe(previa), forma))
        forma
    }

    /** Le quita a un movimiento la etiqueta de [clave]. */
    suspend fun quitarEtiqueta(cuentaId: String, movimientoId: String, clave: String) = db.withTransaction {
        val previa = viva(cuentaId, movimientoId) ?: return@withTransaction
        guardarSiCambia(cuentaId, movimientoId, previa, previa.note, Etiquetas.quitar(etiquetasDe(previa), clave))
    }

    /**
     * Le pone [etiqueta] a todos los [movimientos] a la vez (los de unos resultados del buscador). Los que ya la llevan
     * se quedan como están. Devuelve el [Lote] para deshacerlo, o null si la etiqueta no vale.
     */
    suspend fun etiquetarEnLote(movimientos: Collection<IdMovimiento>, etiqueta: String): Lote? = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val forma = Anotaciones.de(vivas.values.map(::aNota)).comoSeGuarda(etiqueta) ?: return@withTransaction null
        val cambiados = mutableListOf<IdMovimiento>()
        var yaLaLlevaban = 0
        val filas = movimientos.distinct().mapNotNull { id ->
            val previa = vivas[id]
            val etiquetas = etiquetasDe(previa)
            if (Etiquetas.contiene(etiquetas, forma)) {
                yaLaLlevaban += 1
                null
            } else {
                cambiados += id
                fila(id.cuentaId, id.id, previa, previa?.note.orEmpty(), etiquetas + forma)
            }
        }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
        Lote(forma, Etiquetas.clave(forma), cambiados, yaLaLlevaban)
    }

    /**
     * Quita la etiqueta de [clave] de todos los movimientos que la llevan; los que se quedan sin nota ni etiquetas dejan
     * de tener fila. Devuelve el [Lote] para deshacerlo, o null si esa etiqueta no existe.
     */
    suspend fun borrarEtiqueta(clave: String): Lote? = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val forma = Anotaciones.de(vivas.values.map(::aNota)).forma(clave) ?: return@withTransaction null
        val cambiados = mutableListOf<IdMovimiento>()
        val filas = vivas.mapNotNull { (id, previa) ->
            val etiquetas = etiquetasDe(previa)
            val sin = Etiquetas.quitar(etiquetas, clave)
            if (sin.size == etiquetas.size) return@mapNotNull null
            cambiados += id
            fila(id.cuentaId, id.id, previa, previa.note, sin)
        }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
        Lote(forma, clave, cambiados, yaLaLlevaban = 0, quitada = true)
    }

    /**
     * Deshace un [Lote]: quita la etiqueta de los movimientos que la recibieron (o se la vuelve a poner a los que la
     * perdieron). Lo demás que se haya escrito después en esos movimientos se queda.
     */
    suspend fun deshacer(lote: Lote) = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val filas = lote.cambiados.distinct().mapNotNull { id ->
            val previa = vivas[id]
            val etiquetas = etiquetasDe(previa)
            val vueltas = if (lote.quitada) Etiquetas.anadir(etiquetas, lote.etiqueta) else Etiquetas.quitar(etiquetas, lote.clave)
            fila(id.cuentaId, id.id, previa, previa?.note.orEmpty(), vueltas)
        }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
    }

    /**
     * Cambia el nombre de la etiqueta de [clave] por [nueva] en todos los movimientos que la llevan. Si [nueva] es otra
     * etiqueta que ya existía, las dos se juntan en una, escrita como [nueva] (ver [Etiquetas.renombrar]). Devuelve en
     * cuántos movimientos ha cambiado algo.
     */
    suspend fun renombrar(clave: String, nueva: String): Int = db.withTransaction {
        val limpia = Etiquetas.limpiar(nueva) ?: return@withTransaction 0
        val filas = dao.leer().mapNotNull { previa ->
            val etiquetas = etiquetasDe(previa)
            val renombradas = Etiquetas.renombrar(etiquetas, clave, limpia)
            if (renombradas == etiquetas) null else fila(previa.accountId, previa.movementId, previa, previa.note, renombradas)
        }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
        filas.size
    }

    /**
     * Cuando el banco corrige la fecha o el texto de un movimiento sin `entry_reference`, el movimiento vuelve con otro
     * identificador y el antiguo se da de baja (ver *Movimientos de los bancos* en docs/PLAN.md). Como la categoría puesta
     * a mano, la nota y las etiquetas del antiguo pasan al nuevo; si el nuevo ya tenía las suyas, se juntan (su nota,
     * si la tiene, manda). [herederos] va del identificador nuevo al del movimiento al que sustituye, como lo da
     * `ConciliarLectura.Resultado.herederos`, todos de la cuenta [cuentaId]. Lo llama la lectura del banco.
     */
    suspend fun heredar(cuentaId: String, herederos: Map<String, String>) {
        if (herederos.isEmpty()) return
        db.withTransaction {
            val filas = herederos.flatMap { (nuevo, antiguo) ->
                val vieja = viva(cuentaId, antiguo) ?: return@flatMap emptyList()
                val actual = viva(cuentaId, nuevo)
                val nota = actual?.note?.takeIf { it.isNotBlank() } ?: vieja.note
                val etiquetas = etiquetasDe(vieja).fold(etiquetasDe(actual), Etiquetas::anadir)
                listOfNotNull(
                    fila(cuentaId, nuevo, actual, nota, etiquetas),
                    fila(cuentaId, antiguo, vieja, "", emptyList()),
                )
            }
            if (filas.isNotEmpty()) dao.guardarVarias(filas)
        }
    }

    // ---- Lo común ----

    private suspend fun viva(cuentaId: String, movimientoId: String): NotaMovimientoE? =
        dao.buscar(cuentaId, movimientoId)?.takeUnless { it.borrado }

    private suspend fun vivasPorMovimiento(): Map<IdMovimiento, NotaMovimientoE> =
        dao.leer().associateBy { IdMovimiento(it.accountId, it.movementId) }

    private suspend fun guardarSiCambia(cuentaId: String, movimientoId: String, previa: NotaMovimientoE?, nota: String, etiquetas: List<String>) {
        fila(cuentaId, movimientoId, previa, nota, etiquetas)?.let { dao.guardar(it) }
    }

    /**
     * La fila que hay que guardar para que el movimiento tenga [nota] y [etiquetas], con el sello de ahora; null si ya
     * las tiene. Sin nota ni etiquetas, la fila viva se marca como borrada (y si no la había, no hay nada que guardar).
     * [previa] es la fila viva que tiene ahora, si la tiene.
     */
    private fun fila(cuentaId: String, movimientoId: String, previa: NotaMovimientoE?, nota: String, etiquetas: List<String>): NotaMovimientoE? {
        val limpia = Etiquetas.limpiarNota(nota)
        val columna = Etiquetas.escribir(etiquetas)
        if (limpia.isEmpty() && columna.isEmpty()) {
            return previa?.copy(note = "", tags = "", actualizadoEn = ahora(), origen = origen(), borrado = true)
        }
        if (previa != null && previa.note == limpia && previa.tags == columna) return null
        return NotaMovimientoE(cuentaId, movimientoId, limpia, columna, ahora(), origen(), borrado = false)
    }

    private fun etiquetasDe(fila: NotaMovimientoE?): List<String> = fila?.let { Etiquetas.leer(it.tags) }.orEmpty()

    private fun aNota(e: NotaMovimientoE) = NotaMovimiento(e.accountId, e.movementId, e.note, Etiquetas.leer(e.tags), e.actualizadoEn)
}
