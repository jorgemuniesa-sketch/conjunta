package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** Lo que se suele llevar gastado cada día del mes. Datos inventados: un gasto el día 1 y otro el 20 de cada mes. */
class RitmoHabitualTest {

    private val octubre = YearMonth.of(2026, 10)

    /** Los gastos de los cinco meses antes de octubre: el del día 1, distinto cada mes; el del 20, siempre 100 €. */
    private val movs = listOf(9 to 10_000L, 8 to 20_000L, 7 to 30_000L, 6 to 40_000L, 5 to 500_000L).flatMap { (mes, centimos) ->
        listOf(D.mov("2026-0$mes-01", -centimos, Categoria.SUPERMERCADO), D.mov("2026-0$mes-20", -10_000, Categoria.SUPERMERCADO))
    }

    @Test
    fun elMedioEsLaMedianaYLaFranjaNoCuentaElMesRaro() {
        val ritmo = Acumulado.habitual(movs, octubre, 5)!!
        assertEquals(31, ritmo.medio.size)
        // Día 1: 100, 200, 300, 400 y 5.000 €. Un mes con un gasto enorme no mueve ni el medio ni la franja.
        assertEquals(Dinero(30_000), ritmo.medio.first())
        assertEquals(Dinero(20_000), ritmo.bajo.first())
        assertEquals(Dinero(40_000), ritmo.alto.first())
        // Desde el 20, 100 € más cada mes.
        assertEquals(Dinero(30_000), ritmo.medio[18])
        assertEquals(Dinero(40_000), ritmo.medio[19])
        // Septiembre acaba el 30: el 31 cuenta lo del 30.
        assertEquals(ritmo.medio[29], ritmo.medio[30])
        assertTrue(ritmo.bajo.indices.all { ritmo.bajo[it] <= ritmo.medio[it] && ritmo.medio[it] <= ritmo.alto[it] })
    }

    @Test
    fun elUltimoDiaDeUnMesCortoSeComparaConLosMesesPreviosEnteros() {
        // La hipoteca llega el último día: el 31 en enero y diciembre, el 30 en noviembre.
        val hipoteca = listOf("2026-11-30", "2026-12-31", "2027-01-31").map { D.mov(it, -60_000, Categoria.VIVIENDA) }
        val compra = listOf("2026-11-05", "2026-12-05", "2027-01-05").map { D.mov(it, -10_000, Categoria.SUPERMERCADO) }
        val ritmo = Acumulado.habitual(hipoteca + compra, YearMonth.of(2027, 2), 3)!!
        assertEquals(28, ritmo.medio.size)
        assertEquals(Dinero(10_000), ritmo.medio[26])
        // El 28 de febrero, o febrero ya cerrado: los 700 € de cada mes entero, y no los 100 de su día 28.
        assertEquals(Dinero(70_000), ritmo.medio.last())
        assertEquals(Dinero(70_000), ritmo.bajo.last())
        assertEquals(Dinero(70_000), ritmo.alto.last())
        // Es la misma cifra con la que comparan los destacados ese día.
        assertEquals(Destacados.habitualHastaElDia(hipoteca + compra, YearMonth.of(2027, 2), 3, 31, null), ritmo.medio.last())
    }

    @Test
    fun conPocosMesesLaFranjaEsLaMenorYLaMayor() {
        val ritmo = Acumulado.habitual(movs, octubre, 2)!!
        assertEquals(Dinero(15_000), ritmo.medio.first())
        assertEquals(Dinero(10_000), ritmo.bajo.first())
        assertEquals(Dinero(20_000), ritmo.alto.first())
        assertNull(Acumulado.habitual(movs, octubre, 1))
    }
}
