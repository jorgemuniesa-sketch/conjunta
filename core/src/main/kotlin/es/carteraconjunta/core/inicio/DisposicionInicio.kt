package es.carteraconjunta.core.inicio

/** Las tarjetas de la pestaña Inicio, en su orden de fábrica. El [id] es lo que se guarda: no se cambia. */
enum class TarjetaInicio(val id: String) {
    PATRIMONIO("patrimonio"),
    MERCADO("mercado"),
    DESTACADOS("destacados"),
    ESTE_MES("este_mes"),
    PROXIMOS("proximos"),
    CUENTAS("cuentas"),
    CONJUNTA("conjunta"),
    OBJETIVOS("objetivos"),
    EVOLUCION("evolucion"),
    REPARTO("reparto"),
    GANANCIA("ganancia"),
    DETALLE("detalle"),
}

/**
 * Qué tarjetas salen en Inicio y en qué orden. Es un gusto de cada persona: se guarda en su móvil y no viaja al otro.
 *
 * [orden] lleva siempre todas las tarjetas, una vez cada una; las de [ocultas] no se pintan pero conservan su sitio,
 * para que al volver a mostrarlas salgan donde estaban.
 */
data class DisposicionInicio(val orden: List<TarjetaInicio>, val ocultas: Set<TarjetaInicio>) {

    init {
        require(orden.size == TarjetaInicio.entries.size && orden.toSet().size == orden.size) {
            "El orden tiene que llevar cada tarjeta una vez"
        }
    }

    /** Las que se pintan, en su orden. */
    val visibles: List<TarjetaInicio> get() = orden.filter { it !in ocultas }

    fun estaVisible(tarjeta: TarjetaInicio): Boolean = tarjeta !in ocultas

    fun mostrar(tarjeta: TarjetaInicio, visible: Boolean): DisposicionInicio =
        copy(ocultas = if (visible) ocultas - tarjeta else ocultas + tarjeta)

    fun puedeSubir(tarjeta: TarjetaInicio): Boolean = orden.indexOf(tarjeta) > 0

    fun puedeBajar(tarjeta: TarjetaInicio): Boolean = orden.indexOf(tarjeta) < orden.lastIndex

    /** Un puesto más arriba; si ya es la primera, no cambia nada. */
    fun subir(tarjeta: TarjetaInicio): DisposicionInicio = mover(tarjeta, -1)

    /** Un puesto más abajo; si ya es la última, no cambia nada. */
    fun bajar(tarjeta: TarjetaInicio): DisposicionInicio = mover(tarjeta, 1)

    private fun mover(tarjeta: TarjetaInicio, pasos: Int): DisposicionInicio {
        val desde = orden.indexOf(tarjeta)
        val hasta = desde + pasos
        if (hasta !in orden.indices) return this
        val nuevo = orden.toMutableList()
        nuevo[desde] = orden[hasta]
        nuevo[hasta] = tarjeta
        return copy(orden = nuevo)
    }

    /** Los ids en orden, separados por comas; una tarjeta oculta lleva un guion delante: `patrimonio,-este_mes,…`. */
    fun aTexto(): String = orden.joinToString(",") { (if (it in ocultas) "-" else "") + it.id }

    companion object {
        val POR_DEFECTO = DisposicionInicio(TarjetaInicio.entries, emptySet())

        /**
         * Lo guardado con [aTexto]. Nunca falla: un id que ya no existe se salta, uno repetido cuenta la primera vez y
         * una tarjeta que no estaba (la app la añadió después) entra visible detrás de la que la precede de fábrica.
         */
        fun deTexto(texto: String?): DisposicionInicio {
            if (texto.isNullOrBlank()) return POR_DEFECTO
            val porId = TarjetaInicio.entries.associateBy { it.id }
            val orden = ArrayList<TarjetaInicio>()
            val ocultas = HashSet<TarjetaInicio>()
            for (trozo in texto.split(',')) {
                val limpio = trozo.trim()
                val tarjeta = porId[limpio.removePrefix("-")] ?: continue
                if (tarjeta in orden) continue
                orden += tarjeta
                if (limpio.startsWith("-")) ocultas += tarjeta
            }
            for (tarjeta in TarjetaInicio.entries) {
                if (tarjeta in orden) continue
                val anterior = TarjetaInicio.entries.getOrNull(tarjeta.ordinal - 1)
                // La anterior de fábrica ya está: o venía en el texto o se acaba de colocar en una vuelta previa.
                orden.add(if (anterior == null) 0 else orden.indexOf(anterior) + 1, tarjeta)
            }
            return DisposicionInicio(orden, ocultas)
        }
    }
}
