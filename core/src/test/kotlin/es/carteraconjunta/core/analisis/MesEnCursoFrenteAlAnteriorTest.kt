package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Un mes empezado se compara con el anterior «a estas alturas», como el widget «Este mes», y no con el mes entero.
 * Datos inventados: diciembre gastó 37 € hasta el día 2 y 2.400 € en total; enero lleva 45 € el día 2.
 */
class MesEnCursoFrenteAlAnteriorTest {

    private val enero = YearMonth.of(2027, 1)
    private val movs = listOf(
        D.mov("2026-12-01", -3_700, Categoria.SUPERMERCADO),
        D.mov("2026-12-15", -236_300, Categoria.HOGAR),
        D.mov("2027-01-02", -4_500, Categoria.SUPERMERCADO),
    )

    private fun analisis(hoy: String) = Analisis.calcular(movs, D.CUENTAS, Vista.TOTAL, enero, LocalDate.parse(hoy))

    @Test
    fun elDosDeEneroNoSeGastaUn98PorCientoMenos() {
        val a = analisis("2027-01-02")
        // Lo que se enseña hoy: el mes entero de diciembre contra dos días de enero.
        assertEquals(BigDecimal("-98.1"), a.resumen.gastosVsAnterior.porcentaje)

        assertTrue(a.enCurso)
        assertEquals(Dinero(3_700), a.gastosFrenteAlAnterior.referencia)
        assertEquals(BigDecimal("21.6"), a.gastosFrenteAlAnterior.porcentaje)
    }

    @Test
    fun elUltimoDiaYUnMesCerradoSeComparanEnteros() {
        for (hoy in listOf("2027-01-31", "2027-02-01")) {
            val a = analisis(hoy)
            assertFalse(hoy, a.enCurso)
            assertEquals(hoy, a.resumen.gastosVsAnterior, a.gastosFrenteAlAnterior)
            assertEquals(hoy, Dinero(240_000), a.gastosFrenteAlAnterior.referencia)
        }
    }
}
