package es.carteraconjunta.core.pantallas

/**
 * Una pieza de una pantalla que cada persona puede mover y, si es [ocultable], ocultar. El [id] es lo que se guarda:
 * no se cambia nunca, o lo guardado dejaría de reconocerla. Lo que hace falta para no perderse (un título, la vuelta
 * atrás, el selector de vista) no es una sección: no se mueve ni se oculta.
 */
interface SeccionPantalla {
    val id: String

    /** false en lo que no tiene sentido quitar (lo que la app pide resolver ahí): se mueve, pero se ve siempre. */
    val ocultable: Boolean get() = true

    /**
     * false en lo que la app trae oculto: está en su sitio y se enseña desde el editor, pero de fábrica no se pinta (Inicio
     * viene corto y cada persona añade lo que quiera). Una sección que no es [ocultable] se ve siempre.
     */
    val visibleDeFabrica: Boolean get() = true
}

/**
 * Qué secciones salen en una pantalla y en qué orden. Es un gusto de cada persona: se guarda en su móvil y no viaja al
 * otro. [fabrica] es el orden con el que viene la app; de fábrica se ven todas menos las que no son
 * [SeccionPantalla.visibleDeFabrica] ([ocultasDeFabrica]).
 *
 * [orden] lleva siempre todas las secciones de [fabrica], una vez cada una; las de [ocultas] no se pintan pero conservan
 * su sitio, para que al volver a mostrarlas salgan donde estaban. Una sección que no es [SeccionPantalla.ocultable] no
 * está nunca en [ocultas].
 */
data class Disposicion<S : SeccionPantalla>(val fabrica: List<S>, val orden: List<S>, val ocultas: Set<S>) {

    init {
        require(fabrica.isNotEmpty() && fabrica.toSet().size == fabrica.size) { "Las secciones de fábrica van una vez cada una" }
        require(orden.size == fabrica.size && orden.toSet() == fabrica.toSet()) { "El orden tiene que llevar cada sección una vez" }
        require(ocultas.all { it.ocultable && it in fabrica }) { "Solo se ocultan secciones de la pantalla que se pueden ocultar" }
    }

    /** Las que se pintan, en su orden. */
    val visibles: List<S> get() = orden.filter { it !in ocultas }

    /** Las que la app trae ocultas. */
    val ocultasDeFabrica: Set<S> get() = ocultasDeFabrica(fabrica)

    /** Si está como viene la app: en su orden y a la vista lo que viene a la vista. */
    val esDeFabrica: Boolean get() = orden == fabrica && ocultas == ocultasDeFabrica

    fun estaVisible(seccion: S): Boolean = seccion !in ocultas

    /** Muestra u oculta [seccion]. Una que no se puede ocultar se queda como está. */
    fun mostrar(seccion: S, visible: Boolean): Disposicion<S> = when {
        visible -> copy(ocultas = ocultas - seccion)
        !seccion.ocultable -> this
        else -> copy(ocultas = ocultas + seccion)
    }

    fun puedeSubir(seccion: S): Boolean = orden.indexOf(seccion) > 0

    fun puedeBajar(seccion: S): Boolean = orden.indexOf(seccion).let { it >= 0 && it < orden.lastIndex }

    /** Un puesto más arriba; si ya es la primera, no cambia nada. */
    fun subir(seccion: S): Disposicion<S> = mover(seccion, -1)

    /** Un puesto más abajo; si ya es la última, no cambia nada. */
    fun bajar(seccion: S): Disposicion<S> = mover(seccion, 1)

    /** Como viene la app. */
    fun deFabrica(): Disposicion<S> = deFabrica(fabrica)

    private fun mover(seccion: S, pasos: Int): Disposicion<S> {
        val desde = orden.indexOf(seccion)
        val hasta = desde + pasos
        if (desde < 0 || hasta !in orden.indices) return this
        val nuevo = orden.toMutableList()
        nuevo[desde] = orden[hasta]
        nuevo[hasta] = seccion
        return copy(orden = nuevo)
    }

    /** Los ids en orden, separados por comas; una sección oculta lleva un guion delante: `resumen,-coste,…`. */
    fun aTexto(): String = orden.joinToString(",") { (if (it in ocultas) "-" else "") + it.id }

    companion object {
        fun <S : SeccionPantalla> deFabrica(fabrica: List<S>): Disposicion<S> = Disposicion(fabrica, fabrica, ocultasDeFabrica(fabrica))

        private fun <S : SeccionPantalla> ocultasDeFabrica(fabrica: List<S>): Set<S> =
            fabrica.filter { !it.visibleDeFabrica && it.ocultable }.toSet()

        /**
         * Lo guardado con [aTexto]. Nunca falla: un id que ya no existe se salta, uno repetido cuenta la primera vez, el
         * guion de una sección que ya no se puede ocultar no cuenta, y una sección que no estaba (la app la añadió
         * después) entra detrás de la que la precede de fábrica, a la vista u oculta como venga de fábrica. Sin nada
         * guardado, como viene la app: lo guardado no se toca aunque la app cambie lo que trae a la vista.
         */
        fun <S : SeccionPantalla> deTexto(fabrica: List<S>, texto: String?): Disposicion<S> {
            if (texto.isNullOrBlank()) return deFabrica(fabrica)
            val porId = fabrica.associateBy { it.id }
            val orden = ArrayList<S>()
            val ocultas = HashSet<S>()
            for (trozo in texto.split(',')) {
                val limpio = trozo.trim()
                val seccion = porId[limpio.removePrefix("-")] ?: continue
                if (seccion in orden) continue
                orden += seccion
                if (limpio.startsWith("-") && seccion.ocultable) ocultas += seccion
            }
            fabrica.forEachIndexed { i, seccion ->
                if (seccion in orden) return@forEachIndexed
                // La anterior de fábrica ya está: o venía en el texto o se acaba de colocar en una vuelta previa.
                orden.add(if (i == 0) 0 else orden.indexOf(fabrica[i - 1]) + 1, seccion)
                if (!seccion.visibleDeFabrica && seccion.ocultable) ocultas += seccion
            }
            return Disposicion(fabrica, orden, ocultas)
        }
    }
}
