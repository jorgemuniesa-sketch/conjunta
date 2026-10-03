package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.MathContext

/** Cifras inventadas y hechas a mano (las de las aportaciones, con la fórmula de la suma que se indica en cada una). */
class ProyeccionTest {

    private fun euros(texto: String) = Dinero.deEuros(texto)

    private fun cuenta(hoy: String, semanal: String, anos: Int, rentabilidad: String) =
        Proyeccion.calcular(euros(hoy), euros(semanal), anos, BigDecimal(rentabilidad))

    @Test
    fun hoyEsElAnoCeroYLoAportadoEsLoQueHay() {
        val puntos = cuenta("28659.03", "50", 5, "5")
        assertEquals(listOf(0, 1, 2, 3, 4, 5), puntos.map { it.anos })
        assertEquals(PuntoProyeccion(0, euros("28659.03"), euros("28659.03")), puntos.first())
        assertEquals(Dinero.CERO, puntos.first().rendimiento)
    }

    @Test
    fun conUnCeroPorCientoSoloEstaLoAportado() {
        // 10.000 € y 50 € a la semana: 52 × 50 = 2.600 € al año.
        val puntos = cuenta("10000", "50", 10, "0")
        assertEquals(euros("12600"), puntos[1].aportado)
        assertEquals(euros("12600"), puntos[1].valor)
        assertEquals(euros("36000"), puntos[10].aportado)
        assertEquals(euros("36000"), puntos[10].valor)
        assertEquals(Dinero.CERO, puntos[10].rendimiento)
    }

    @Test
    fun sinAportacionesEsInteresCompuesto() {
        // 1.000 € al 5 %: 1.050 €, 1.102,50 €. Al 3 %: 1.030 €, 1.060,90 €, 1.092,727 €.
        assertEquals(listOf("1000", "1050", "1102.50").map(::euros), cuenta("1000", "0", 2, "5").map { it.valor })
        assertEquals(listOf("1000", "1030", "1060.90", "1092.73").map(::euros), cuenta("1000", "0", 3, "3").map { it.valor })
        // Lo aportado no se mueve: no hay aportaciones.
        assertEquals(listOf("1000", "1000", "1000").map(::euros), cuenta("1000", "0", 2, "5").map { it.aportado })
        assertEquals(euros("102.50"), cuenta("1000", "0", 2, "5").last().rendimiento)
    }

    @Test
    fun laMitadDeUnCentimoSeRedondeaHaciaArribaComoElDinero() {
        // 100,10 € al 5 % son 105,105 €.
        assertEquals(euros("105.11"), cuenta("100.10", "0", 1, "5").last().valor)
    }

    @Test
    fun lasAportacionesDeUnAnoRindenSoloDesdeQueEntran() {
        // 50 € al final de cada semana al 5 % anual: 50 × 0,05 / (1,05^(1/52) − 1) = 50 × 53,264433… = 2.663,2217 €.
        val puntos = cuenta("0", "50", 2, "5")
        assertEquals(euros("2600"), puntos[1].aportado)
        assertEquals(euros("2663.22"), puntos[1].valor)
        // El segundo año: 2.663,2217 × 1,05 + 2.663,2217 = 5.459,6044 €.
        assertEquals(euros("5200"), puntos[2].aportado)
        assertEquals(euros("5459.60"), puntos[2].valor)
        assertEquals(euros("259.60"), puntos[2].rendimiento)
    }

    @Test
    fun loDeHoyYLasAportacionesCrecenJuntos() {
        // 10.000 × 1,05^10 = 16.288,9463 € más las aportaciones: 2.663,2217 × (1,05^10 − 1) / 0,05 = 33.497,7158 €.
        val puntos = cuenta("10000", "50", 10, "5")
        assertEquals(euros("44879.47"), puntos[9].valor)
        assertEquals(euros("49786.66"), puntos[10].valor)
        assertEquals(euros("36000"), puntos[10].aportado)
        assertEquals(euros("13786.66"), puntos[10].rendimiento)
    }

    @Test
    fun otrosPlazosYRentabilidades() {
        // 1.000 € y 25 € a la semana al 3 %: Σ = 0,03 / (1,03^(1/52) − 1) = 52,761159…
        val alTres = cuenta("1000", "25", 3, "3")
        assertEquals(euros("3738.53"), alTres[2].valor)
        assertEquals(euros("5169.71"), alTres[3].valor)
        assertEquals(euros("4900"), alTres[3].aportado)
        // 50 € a la semana durante 30 años al 7 %: Σ = 0,07 / (1,07^(1/52) − 1) = 53,764486…
        val alSiete = cuenta("0", "50", 30, "7")
        assertEquals(euros("78000"), alSiete[30].aportado)
        assertEquals(euros("253931.78"), alSiete[30].valor)
        // Cinco años de 50 € a la semana con cada supuesto que ofrece la app.
        assertEquals(
            listOf("13000", "14005.81", "14715.98", "15459.28").map(::euros),
            Proyeccion.RENTABILIDADES.map { Proyeccion.calcular(Dinero.CERO, euros("50"), 5, it).last().valor },
        )
    }

    @Test
    fun coincideConLaCuentaHechaSemanaASemana() {
        // Con un factor semanal exacto de 1,01 (un 67,77 % al año), la cuenta se puede hacer semana a semana sin raíces.
        val semanal = BigDecimal("1.01")
        val rentabilidad = semanal.pow(52).subtract(BigDecimal.ONE).multiply(BigDecimal(100))
        fun semanaASemana(hoy: String, aportacion: String, semanas: Int): Dinero {
            var valor = BigDecimal(hoy)
            repeat(semanas) { valor = valor.multiply(semanal).add(BigDecimal(aportacion)) }
            return Dinero.deEuros(valor)
        }
        assertEquals(euros("6776.89"), semanaASemana("0", "100", 52))
        assertEquals(semanaASemana("0", "100", 52), Proyeccion.calcular(Dinero.CERO, euros("100"), 1, rentabilidad).last().valor)
        assertEquals(euros("19553.72"), semanaASemana("500", "100", 104))
        assertEquals(semanaASemana("500", "100", 104), Proyeccion.calcular(euros("500"), euros("100"), 2, rentabilidad).last().valor)
    }

    @Test
    fun cincuentaYDosSemanasDanExactamenteElAno() {
        val anual = BigDecimal("1.05")
        val semanal = Proyeccion.factorSemanal(anual)
        val diferencia = semanal.pow(52, MathContext(60)).subtract(anual).abs()
        assertTrue("52 semanas dan $diferencia de más o de menos", diferencia < BigDecimal("1e-30"))
        assertEquals(0, BigDecimal(52).compareTo(Proyeccion.valorDeUnEuroSemanal(BigDecimal.ONE)))
    }

    @Test
    fun conUnaRentabilidadNegativaElValorQuedaPorDebajoDeLoAportado() {
        // Al −10 %: 1.000 € se quedan en 900 €, y 10 € a la semana en 10 × (−0,10) / (0,90^(1/52) − 1) = 494,04 €.
        assertEquals(euros("900"), cuenta("1000", "0", 1, "-10").last().valor)
        assertEquals(euros("494.04"), cuenta("0", "10", 1, "-10").last().valor)
        val dosAnos = cuenta("1000", "10", 2, "-10").last()
        assertEquals(euros("2040"), dosAnos.aportado)
        assertEquals(euros("1748.68"), dosAnos.valor)
        assertEquals(euros("-291.32"), dosAnos.rendimiento)
    }

    @Test
    fun noAdmiteDatosSinSentido() {
        assertThrows(IllegalArgumentException::class.java) { cuenta("-1", "0", 5, "5") }
        assertThrows(IllegalArgumentException::class.java) { cuenta("0", "-1", 5, "5") }
        assertThrows(IllegalArgumentException::class.java) { cuenta("0", "0", -1, "5") }
        assertThrows(IllegalArgumentException::class.java) { cuenta("0", "0", Proyeccion.MAXIMO_ANOS + 1, "5") }
        assertThrows(IllegalArgumentException::class.java) { cuenta("0", "0", 5, "-100") }
    }

    @Test
    fun loQueSeOfreceEnLaPantalla() {
        assertEquals(listOf(5, 10, 20, 30), Proyeccion.PLAZOS)
        assertEquals(listOf("0", "3", "5", "7").map(::BigDecimal), Proyeccion.RENTABILIDADES)
    }
}
