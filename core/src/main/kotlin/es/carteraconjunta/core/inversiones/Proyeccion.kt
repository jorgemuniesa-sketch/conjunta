package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** La cuenta al cabo de [anos] años: lo puesto hasta entonces y lo que valdría con la rentabilidad supuesta. */
data class PuntoProyeccion(
    val anos: Int,
    /** Lo que vale hoy la cartera más las aportaciones hechas hasta ese año: lo que habría sin ganar ni perder nada. */
    val aportado: Dinero,
    /** Lo que valdría si cada año rindiera lo supuesto. */
    val valor: Dinero,
) {
    /** Lo que pondría la rentabilidad supuesta: valor menos aportado. */
    val rendimiento: Dinero get() = valor - aportado
}

/**
 * «¿Y si sigo así?»: una cuenta, no una previsión (ver *Proyección* en docs/PLAN.md). Con lo que vale hoy la cartera y
 * una aportación fija cada semana, cuánto habría dentro de unos años si todos los años rindieran lo mismo. Nadie sabe
 * lo que rendirá el mercado: la rentabilidad es un supuesto que elige quien mira.
 *
 * - El año tiene [SEMANAS_POR_ANO] semanas y la aportación entra al final de cada una: la primera, dentro de una semana.
 * - La rentabilidad anual es efectiva: lo que hay al empezar un año vale al acabarlo `× (1 + r)`. El factor de una
 *   semana es su raíz 52.ª, de modo que 52 semanas seguidas dan exactamente el año.
 * - Las 52 aportaciones de un año valen al acabarlo `aportación × Σ factor^k` (k de 0 a 51), que es
 *   `aportación × r / (factor − 1)`; con un 0 %, 52 aportaciones justas.
 * - Así, de un año al siguiente: `valor × (1 + r) + aportación × Σ`. Lo que hay hoy crece con multiplicaciones exactas;
 *   solo la suma de las aportaciones usa la raíz, con 40 cifras. Todo con `BigDecimal`, nunca `Double`.
 * - Cada año se redondea a céntimos (HALF_UP, como [Dinero.deEuros]) para enseñarlo; la cuenta sigue sin redondear.
 */
object Proyeccion {

    const val SEMANAS_POR_ANO = 52

    /** Los plazos que se ofrecen, en años. */
    val PLAZOS: List<Int> = listOf(5, 10, 20, 30)

    /** Las rentabilidades anuales supuestas que se ofrecen, en tanto por ciento. */
    val RENTABILIDADES: List<BigDecimal> = listOf(BigDecimal.ZERO, BigDecimal(3), BigDecimal(5), BigDecimal(7))

    /** Más allá no tiene sentido hacer la cuenta. */
    const val MAXIMO_ANOS = 60

    private val PRECISION = MathContext(40, RoundingMode.HALF_EVEN)
    private val CIEN = BigDecimal(100)
    private val SEMANAS = BigDecimal(SEMANAS_POR_ANO)
    private val TOLERANCIA = BigDecimal.ONE.movePointLeft(36)
    private const val VUELTAS = 200

    /**
     * Un punto por año, de hoy (año 0, donde lo aportado y el valor son [valorHoy]) hasta [anos].
     * [rentabilidadAnual] va en tanto por ciento (5 es un 5 % al año) y puede ser negativa, pero mayor que −100.
     */
    fun calcular(valorHoy: Dinero, aportacionSemanal: Dinero, anos: Int, rentabilidadAnual: BigDecimal): List<PuntoProyeccion> {
        require(valorHoy.centimos >= 0) { "El valor de hoy no puede ser negativo" }
        require(aportacionSemanal.centimos >= 0) { "La aportación no puede ser negativa" }
        require(anos in 0..MAXIMO_ANOS) { "Plazo fuera de rango: $anos" }
        require(rentabilidadAnual > CIEN.negate() && rentabilidadAnual <= CIEN) { "Rentabilidad fuera de rango" }

        val factorAnual = BigDecimal.ONE + rentabilidadAnual.divide(CIEN)
        val aportacion = aportacionSemanal.aEuros()
        val aportacionesDelAno = aportacion.multiply(valorDeUnEuroSemanal(factorAnual), PRECISION)
        val aportadoAlAno = aportacion.multiply(SEMANAS)

        // Lo de hoy y lo que se va aportando crecen por separado: lo primero, con multiplicaciones exactas.
        var deHoy = valorHoy.aEuros()
        var deAportaciones = BigDecimal.ZERO
        var aportado = valorHoy.aEuros()
        val puntos = ArrayList<PuntoProyeccion>(anos + 1)
        puntos += PuntoProyeccion(0, valorHoy, valorHoy)
        for (ano in 1..anos) {
            deHoy = deHoy.multiply(factorAnual)
            deAportaciones = deAportaciones.multiply(factorAnual, PRECISION).add(aportacionesDelAno, PRECISION)
            aportado += aportadoAlAno
            puntos += PuntoProyeccion(ano, Dinero.deEuros(aportado), Dinero.deEuros(deHoy + deAportaciones))
        }
        return puntos
    }

    /**
     * Lo que vale al acabar un año un euro aportado al final de cada una de sus 52 semanas: `Σ factor^k`, k de 0 a 51.
     * Con rentabilidad cero son 52 euros justos.
     */
    internal fun valorDeUnEuroSemanal(factorAnual: BigDecimal): BigDecimal {
        if (factorAnual.compareTo(BigDecimal.ONE) == 0) return SEMANAS
        val semanal = factorSemanal(factorAnual)
        return factorAnual.subtract(BigDecimal.ONE).divide(semanal.subtract(BigDecimal.ONE), PRECISION)
    }

    /**
     * La raíz 52.ª de [factorAnual], por el método de Newton. Se empieza por encima de la raíz (ahí la función es
     * convexa y creciente), así que cada vuelta baja hacia ella sin pasarse.
     */
    internal fun factorSemanal(factorAnual: BigDecimal): BigDecimal {
        var x = if (factorAnual > BigDecimal.ONE) {
            BigDecimal.ONE + factorAnual.subtract(BigDecimal.ONE).divide(SEMANAS, PRECISION)
        } else {
            BigDecimal.ONE
        }
        repeat(VUELTAS) {
            val potencia = x.pow(SEMANAS_POR_ANO - 1, PRECISION)
            val paso = potencia.multiply(x, PRECISION).subtract(factorAnual)
                .divide(SEMANAS.multiply(potencia, PRECISION), PRECISION)
            x = x.subtract(paso, PRECISION)
            if (paso.abs() < TOLERANCIA) return x
        }
        return x
    }
}
