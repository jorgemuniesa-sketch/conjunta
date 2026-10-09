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

/** Lo que se hizo a la vez a muchos movimientos: poner una etiqueta, quitarla, borrarla o renombrarla. */
enum class Operacion { PUESTA, QUITADA, BORRADA, RENOMBRADA }

/** Cómo cambiaron las etiquetas de un movimiento: las que tenía y las que se le dejaron. */
data class CambioEtiquetas(val id: IdMovimiento, val antes: List<String>, val despues: List<String>)

/**
 * Lo que cambió al tocar una etiqueta en muchos movimientos a la vez, con lo que hace falta para deshacerlo: solo se
 * toca lo que cambió, así que deshacer no pisa lo que se haya escrito después en esos movimientos, aquí o en el otro
 * móvil (ver [Etiquetas.revertir]).
 */
data class Lote(
    /** La etiqueta, como se guardó (al renombrar, el nombre nuevo). */
    val etiqueta: String,
    val clave: String,
    /** Los movimientos que cambiaron. */
    val cambios: List<CambioEtiquetas>,
    /** Cuántos de los pedidos ya estaban como se pedía (ya la llevaban, o no la llevaban) y se quedaron igual. */
    val yaLaLlevaban: Int = 0,
    val operacion: Operacion = Operacion.PUESTA,
    /** Al renombrar, cómo se llamaba antes. */
    val anterior: String? = null,
) {
    /** Los movimientos que cambiaron. */
    val cambiados: List<IdMovimiento> get() = cambios.map { it.id }
}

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
        val pedidos = movimientos.distinct()
        val cambios = pedidos.mapNotNull { id ->
            val antes = etiquetasDe(vivas[id])
            if (Etiquetas.contiene(antes, forma)) null else CambioEtiquetas(id, antes, antes + forma)
        }
        guardar(cambios, vivas)
        Lote(forma, Etiquetas.clave(forma), cambios, yaLaLlevaban = pedidos.size - cambios.size)
    }

    /**
     * Les quita la etiqueta de [clave] a los [movimientos] que la llevan (los de unos resultados del buscador). Devuelve
     * el [Lote] para deshacerlo, o null si esa etiqueta no existe.
     */
    suspend fun quitarEnLote(movimientos: Collection<IdMovimiento>, clave: String): Lote? = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val forma = Anotaciones.de(vivas.values.map(::aNota)).forma(clave) ?: return@withTransaction null
        val pedidos = movimientos.distinct()
        val cambios = pedidos.mapNotNull { id ->
            val antes = etiquetasDe(vivas[id])
            val sin = Etiquetas.quitar(antes, clave)
            if (sin.size == antes.size) null else CambioEtiquetas(id, antes, sin)
        }
        guardar(cambios, vivas)
        Lote(forma, clave, cambios, yaLaLlevaban = pedidos.size - cambios.size, operacion = Operacion.QUITADA)
    }

    /**
     * Quita la etiqueta de [clave] de todos los movimientos que la llevan; los que se quedan sin nota ni etiquetas dejan
     * de tener fila. Devuelve el [Lote] para deshacerlo, o null si esa etiqueta no existe.
     */
    suspend fun borrarEtiqueta(clave: String): Lote? = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val forma = Anotaciones.de(vivas.values.map(::aNota)).forma(clave) ?: return@withTransaction null
        val cambios = vivas.mapNotNull { (id, previa) ->
            val antes = etiquetasDe(previa)
            val sin = Etiquetas.quitar(antes, clave)
            if (sin.size == antes.size) null else CambioEtiquetas(id, antes, sin)
        }
        guardar(cambios, vivas)
        Lote(forma, clave, cambios, operacion = Operacion.BORRADA)
    }

    /**
     * Deshace un [Lote]: cada movimiento que cambió vuelve a las etiquetas que tenía. Si después se cambiaron otra vez
     * (aquí o en el otro móvil), solo se deshace lo de aquel cambio y lo demás se queda (ver [Etiquetas.revertir]).
     */
    suspend fun deshacer(lote: Lote) = db.withTransaction {
        val vivas = vivasPorMovimiento()
        val filas = lote.cambios.mapNotNull { cambio ->
            val previa = vivas[cambio.id]
            val vueltas = Etiquetas.revertir(etiquetasDe(previa), cambio.antes, cambio.despues)
            fila(cambio.id.cuentaId, cambio.id.id, previa, previa?.note.orEmpty(), vueltas)
        }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
    }

    /**
     * Cambia el nombre de la etiqueta de [clave] por [nueva] en todos los movimientos que la llevan. Si [nueva] es otra
     * etiqueta que ya existía, las dos se juntan en una, escrita como [nueva] (ver [Etiquetas.renombrar]). Devuelve el
     * [Lote] para deshacerlo (también separa otra vez las que se juntaron), o null si [nueva] no vale o esa etiqueta
     * no existe.
     */
    suspend fun renombrar(clave: String, nueva: String): Lote? = db.withTransaction {
        val limpia = Etiquetas.limpiar(nueva) ?: return@withTransaction null
        val vivas = vivasPorMovimiento()
        val anterior = Anotaciones.de(vivas.values.map(::aNota)).forma(clave) ?: return@withTransaction null
        val cambios = vivas.mapNotNull { (id, previa) ->
            val antes = etiquetasDe(previa)
            val renombradas = Etiquetas.renombrar(antes, clave, limpia)
            if (renombradas == antes) null else CambioEtiquetas(id, antes, renombradas)
        }
        guardar(cambios, vivas)
        Lote(limpia, Etiquetas.clave(limpia), cambios, operacion = Operacion.RENOMBRADA, anterior = anterior)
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

    /** Guarda las etiquetas de después de cada cambio, con la nota que ya tenía cada movimiento. */
    private suspend fun guardar(cambios: List<CambioEtiquetas>, vivas: Map<IdMovimiento, NotaMovimientoE>) {
        val filas = cambios.mapNotNull { c -> vivas[c.id].let { previa -> fila(c.id.cuentaId, c.id.id, previa, previa?.note.orEmpty(), c.despues) } }
        if (filas.isNotEmpty()) dao.guardarVarias(filas)
    }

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
