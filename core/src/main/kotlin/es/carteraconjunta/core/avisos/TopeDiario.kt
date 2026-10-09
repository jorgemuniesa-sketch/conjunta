package es.carteraconjunta.core.avisos

/**
 * Cómo salen los avisos de una revisión: [sueltos], cada uno en su notificación, del más importante al menos; [juntos],
 * los que ya no caben hoy, en una sola notificación de «Y N avisos más».
 */
data class Reparto(val sueltos: List<AvisoInteligente>, val juntos: List<AvisoInteligente>) {
    val todos: List<AvisoInteligente> get() = sueltos + juntos

    /** Lo que queda dicho tras publicarlo: la clave de cada aviso y las que deja dichas. */
    val claves: Set<String> get() = todos.flatMapTo(LinkedHashSet()) { listOf(it.clave) + it.tambien }

    val vacio: Boolean get() = sueltos.isEmpty() && juntos.isEmpty()
}

/**
 * Sin agobiar: como mucho [MAXIMO] avisos inteligentes sueltos al día en cada móvil; los demás de ese día se juntan en
 * uno. Ningún aviso se da dos veces.
 */
object TopeDiario {

    const val MAXIMO = 3

    /**
     * Reparte [avisos] sin los ya dichos ([yaDichas]) ni los que deja dichos otro de la misma revisión, sabiendo que hoy
     * ya han salido [enviadosHoy] sueltos.
     */
    fun repartir(avisos: List<AvisoInteligente>, yaDichas: Set<String>, enviadosHoy: Int, maximo: Int = MAXIMO): Reparto {
        val dichasPorOtros = avisos.flatMapTo(HashSet()) { it.tambien }
        val nuevos = avisos.asSequence()
            .filter { it.clave !in yaDichas && it.clave !in dichasPorOtros }
            .distinctBy { it.clave }
            .sortedWith(AvisosInteligentes.ORDEN)
            .toList()
        val libres = (maximo - enviadosHoy).coerceAtLeast(0)
        return Reparto(nuevos.take(libres), nuevos.drop(libres))
    }
}
