package es.carteraconjunta.core.etiquetas

import es.carteraconjunta.core.modelo.Movimiento

/** Un movimiento, por su cuenta y su identificador: el identificador de un movimiento solo es único dentro de su cuenta. */
data class IdMovimiento(val cuentaId: String, val id: String) {
    companion object {
        fun de(m: Movimiento) = IdMovimiento(m.cuentaId, m.id)
    }
}

/**
 * Una fila viva de `movement_notes`, ya leída: la nota y las etiquetas que alguien puso a un movimiento.
 * [actualizadoEn] es cuándo se escribió por última vez; con ella se ordenan las etiquetas por uso reciente.
 */
data class NotaMovimiento(
    val cuentaId: String,
    val movimientoId: String,
    val nota: String,
    val etiquetas: List<String>,
    val actualizadoEn: Long,
)

/** Lo que alguien ha escrito de un movimiento, como se enseña: su nota (vacía si no hay) y sus etiquetas. */
data class Anotacion(val nota: String, val etiquetas: List<String>) {
    val vacia: Boolean get() = nota.isBlank() && etiquetas.isEmpty()
}

/**
 * Una de las etiquetas que hay: cómo se escribe ([etiqueta]), su [clave], en cuántos movimientos está y cuándo se
 * escribió por última vez una nota que la lleva.
 */
data class EtiquetaUsada(val etiqueta: String, val clave: String, val movimientos: Int, val ultimoUso: Long)

/**
 * Las notas y las etiquetas de todos los movimientos, y las etiquetas que hay (de la más usada últimamente a la que
 * menos). Una misma etiqueta escrita de dos formas (`Lisboa` y `lisboa`, cada una desde un móvil antes de pasarse los
 * cambios) se enseña siempre de una sola: la que llevan más movimientos; a igualdad, la que se escribió antes y, si
 * aún empatan, la primera en orden alfabético. Así los dos móviles la enseñan igual.
 */
class Anotaciones private constructor(
    private val porMovimiento: Map<IdMovimiento, Anotacion>,
    /** Las etiquetas que hay, una por clave, de la usada más recientemente a la que menos. */
    val etiquetas: List<EtiquetaUsada>,
) {
    private val porClave: Map<String, EtiquetaUsada> = etiquetas.associateBy { it.clave }

    /** Cuántos movimientos tienen nota o etiquetas. */
    val cantidad: Int get() = porMovimiento.size

    fun de(m: Movimiento): Anotacion? = porMovimiento[IdMovimiento.de(m)]

    fun de(id: IdMovimiento): Anotacion? = porMovimiento[id]

    /** Si [m] lleva la etiqueta de [clave]. */
    fun tiene(m: Movimiento, clave: String): Boolean = de(m)?.etiquetas?.any { Etiquetas.clave(it) == clave } == true

    /** Cómo se escribe la etiqueta de [clave], si ya existe. */
    fun forma(clave: String): String? = porClave[clave]?.etiqueta

    /** La etiqueta de [clave], si existe. */
    fun etiqueta(clave: String): EtiquetaUsada? = porClave[clave]

    /**
     * Cómo se guarda [escrita] al ponérsela a un movimiento: si ya existe (sin contar mayúsculas ni tildes), como se
     * escribió entonces; si no, limpia. Null si no vale.
     */
    fun comoSeGuarda(escrita: String): String? {
        val limpia = Etiquetas.limpiar(escrita) ?: return null
        return forma(Etiquetas.clave(limpia)) ?: limpia
    }

    /**
     * Las etiquetas que se proponen al escribir [escrito] en un movimiento que ya lleva [puestas]: sin las que ya
     * tiene, primero las que empiezan por lo escrito y después las que lo llevan dentro, y dentro de cada grupo de la
     * usada más recientemente a la que menos. Sin nada escrito, las usadas más recientemente. Como mucho [limite].
     */
    fun sugerencias(escrito: String, puestas: Collection<String> = emptyList(), limite: Int = SUGERENCIAS): List<EtiquetaUsada> {
        val excluidas = puestas.mapTo(HashSet(), Etiquetas::clave)
        val libres = etiquetas.filter { it.clave !in excluidas }
        val buscada = Etiquetas.clave(escrito)
        if (buscada.isEmpty()) return libres.take(limite)
        val empiezan = libres.filter { it.clave.startsWith(buscada) }
        val llevan = libres.filter { !it.clave.startsWith(buscada) && it.clave.contains(buscada) }
        return (empiezan + llevan).take(limite)
    }

    companion object {
        /** Cuántas etiquetas se proponen, como mucho, al poner una. */
        const val SUGERENCIAS = 8

        /** Sin notas ni etiquetas. */
        val NINGUNA = Anotaciones(emptyMap(), emptyList())

        /** Las anotaciones de estas notas. Una nota sin texto ni etiquetas no cuenta. */
        fun de(notas: Collection<NotaMovimiento>): Anotaciones {
            val llenas = notas.map { it.copy(nota = it.nota.trim(), etiquetas = Etiquetas.limpias(it.etiquetas)) }
                .filter { it.nota.isNotEmpty() || it.etiquetas.isNotEmpty() }
            if (llenas.isEmpty()) return NINGUNA

            // Cada forma de escribir cada etiqueta: en cuántas notas está y cuándo se escribió la primera y la última.
            class Uso(var notas: Int = 0, var primera: Long = Long.MAX_VALUE, var ultima: Long = Long.MIN_VALUE)
            val formas = LinkedHashMap<String, LinkedHashMap<String, Uso>>()
            for (nota in llenas) {
                for (etiqueta in nota.etiquetas) {
                    val uso = formas.getOrPut(Etiquetas.clave(etiqueta)) { LinkedHashMap() }.getOrPut(etiqueta) { Uso() }
                    uso.notas += 1
                    uso.primera = minOf(uso.primera, nota.actualizadoEn)
                    uso.ultima = maxOf(uso.ultima, nota.actualizadoEn)
                }
            }
            val usadas = formas.map { (clave, deLaClave) ->
                val elegida = deLaClave.entries.sortedWith(
                    compareByDescending<Map.Entry<String, Uso>> { it.value.notas }.thenBy { it.value.primera }.thenBy { it.key },
                ).first().key
                EtiquetaUsada(
                    etiqueta = elegida,
                    clave = clave,
                    movimientos = deLaClave.values.sumOf { it.notas },
                    ultimoUso = deLaClave.values.maxOf { it.ultima },
                )
            }.sortedWith(compareByDescending<EtiquetaUsada> { it.ultimoUso }.thenByDescending { it.movimientos }.thenBy { it.clave })

            val forma = usadas.associate { it.clave to it.etiqueta }
            val porMovimiento = llenas.associate { nota ->
                IdMovimiento(nota.cuentaId, nota.movimientoId) to
                    Anotacion(nota.nota, nota.etiquetas.map { forma[Etiquetas.clave(it)] ?: it })
            }
            return Anotaciones(porMovimiento, usadas)
        }
    }
}
