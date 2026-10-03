package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona

/**
 * El reparto acordado de lo que se pone en la cuenta conjunta: el tanto por ciento que le toca a la persona 1; el
 * resto es de la persona 2. Va de [PASO] en [PASO], de [MINIMO] a [MAXIMO]; de fábrica, a partes iguales.
 */
data class Reparto(val porcentajeP1: Int) {

    init {
        require(esValido(porcentajeP1)) { "Reparto fuera de rango: $porcentajeP1" }
    }

    /** El tanto por ciento que le toca a [persona]. */
    fun de(persona: Persona): Int = if (persona == Persona.P1) porcentajeP1 else 100 - porcentajeP1

    val aPartesIguales: Boolean get() = porcentajeP1 == 50

    /** Un paso más para [persona] y uno menos para la otra; null si ya está en el tope. */
    fun mas(persona: Persona): Reparto? {
        val nuevo = if (persona == Persona.P1) porcentajeP1 + PASO else porcentajeP1 - PASO
        return if (esValido(nuevo)) Reparto(nuevo) else null
    }

    companion object {
        const val PASO = 10
        const val MINIMO = 10
        const val MAXIMO = 90

        val A_PARTES_IGUALES = Reparto(50)

        fun esValido(porcentajeP1: Int): Boolean = porcentajeP1 in MINIMO..MAXIMO && porcentajeP1 % PASO == 0

        /** El reparto guardado, o a partes iguales si no hay ninguno o no vale. */
        fun deGuardado(porcentajeP1: Int?): Reparto =
            if (porcentajeP1 != null && esValido(porcentajeP1)) Reparto(porcentajeP1) else A_PARTES_IGUALES
    }
}

/**
 * Cómo van las dos personas respecto al reparto acordado, con lo que ha puesto cada una en un periodo. Solo cuentan las
 * aportaciones identificadas.
 *
 * La referencia es lo que ha puesto la otra persona: con un reparto 70/30, por cada 70 € de una a la otra le tocan 30 €.
 * A partes iguales, [deMas] y [falta] son la misma cifra: la diferencia entre lo que ha puesto cada una.
 */
data class Equilibrio(
    val reparto: Reparto,
    /** Quien ha puesto más de lo que le toca; null si van a la par. */
    val delante: Persona?,
    /** Lo que [delante] ha puesto por encima de lo que le tocaba por lo que ha puesto la otra persona. */
    val deMas: Dinero,
    /** Lo que tendría que poner la otra persona en la cuenta conjunta para estar a la par. */
    val falta: Dinero,
) {
    val aLaPar: Boolean get() = delante == null

    /** A quien le falta [falta]; null si van a la par. */
    val detras: Persona? get() = delante?.otra

    /** Lo que le sobra (en positivo) o le falta (en negativo) a [persona] para estar a la par. */
    fun de(persona: Persona): Dinero = when (delante) {
        null -> Dinero.CERO
        persona -> deMas
        else -> -falta
    }

    companion object {

        /**
         * Van a la par si las aportaciones guardan exactamente la proporción del reparto, o si lo que sobra a una o lo
         * que falta a la otra no llega a un céntimo al redondear.
         */
        fun calcular(aportado: Map<Persona, Dinero>, reparto: Reparto): Equilibrio {
            val p1 = (aportado[Persona.P1] ?: Dinero.CERO).centimos.coerceAtLeast(0)
            val p2 = (aportado[Persona.P2] ?: Dinero.CERO).centimos.coerceAtLeast(0)
            val r1 = reparto.de(Persona.P1).toLong()
            val r2 = reparto.de(Persona.P2).toLong()
            // p1 / p2 frente a r1 / r2, sin dividir: el signo dice quién va por delante.
            val cruce = Math.multiplyExact(p1, r2) - Math.multiplyExact(p2, r1)
            if (cruce == 0L) return aLaPar(reparto)

            val delante = if (cruce > 0) Persona.P1 else Persona.P2
            val (suyo, deLaOtra) = if (delante == Persona.P1) p1 to p2 else p2 to p1
            val (suParte, parteDeLaOtra) = if (delante == Persona.P1) r1 to r2 else r2 to r1
            val deMas = suyo - proporcion(deLaOtra, suParte, parteDeLaOtra)
            val falta = proporcion(suyo, parteDeLaOtra, suParte) - deLaOtra
            if (deMas <= 0 || falta <= 0) return aLaPar(reparto)
            return Equilibrio(reparto, delante, Dinero(deMas), Dinero(falta))
        }

        private fun aLaPar(reparto: Reparto) = Equilibrio(reparto, null, Dinero.CERO, Dinero.CERO)

        /** `centimos × por / entre`, redondeado al céntimo con la mitad hacia arriba. Todo en enteros. */
        private fun proporcion(centimos: Long, por: Long, entre: Long): Long =
            (Math.multiplyExact(Math.multiplyExact(centimos, por), 2L) + entre) / (2 * entre)
    }
}
