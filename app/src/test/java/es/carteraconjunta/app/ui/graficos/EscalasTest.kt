package es.carteraconjunta.app.ui.graficos

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.TotalesMes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class EscalasTest {

    @Test
    fun `el paso es redondo y nunca baja de un euro`() {
        assertEquals(100L, Escalas.pasoRedondo(1))
        assertEquals(100L, Escalas.pasoRedondo(100))
        assertEquals(200L, Escalas.pasoRedondo(101))
        assertEquals(500L, Escalas.pasoRedondo(350))
        assertEquals(2_500L, Escalas.pasoRedondo(2_100))
        assertEquals(100_000L, Escalas.pasoRedondo(100_000))
        assertEquals(500_000L, Escalas.pasoRedondo(260_000))
    }

    @Test
    fun `la escala contiene todos los valores con marcas redondas`() {
        val e = Escalas.de(listOf(4_312_345L, 4_604_642L), objetivo = 3)
        assertTrue(e.minimo <= 4_312_345L && e.maximo >= 4_604_642L)
        val paso = e.marcas[1] - e.marcas[0]
        assertTrue(e.marcas.zipWithNext().all { (a, b) -> b - a == paso })
        assertTrue(e.marcas.all { it % paso == 0L })
        assertEquals(e.minimo, e.marcas.first())
        assertEquals(e.maximo, e.marcas.last())
    }

    @Test
    fun `el lector de pantalla pasa al menos un dia en cada ajuste y no se sale`() {
        // Con un año, una vigésima parte; con pocos días, un ajuste de medio día es el de al lado.
        assertEquals(346, Escalas.diaAjustado(345.8f, desde = 364, ultimo = 364))
        assertEquals(2, Escalas.diaAjustado(2.85f, desde = 3, ultimo = 3))
        assertEquals(1, Escalas.diaAjustado(0.15f, desde = 0, ultimo = 3))
        assertNull(Escalas.diaAjustado(3.2f, desde = 3, ultimo = 3))
        assertNull(Escalas.diaAjustado(1f, desde = 0, ultimo = 0))
    }

    @Test
    fun `desde cero incluye el cero y la fraccion va de abajo arriba`() {
        val e = Escalas.de(listOf(1_000L, 250_000L), desdeCero = true)
        assertEquals(0L, e.minimo)
        assertEquals(0f, e.fraccion(0), 0f)
        assertEquals(1f, e.fraccion(e.maximo), 0f)
    }

    @Test
    fun `valores iguales o lista vacia no dividen por cero`() {
        val iguales = Escalas.de(listOf(5_000L, 5_000L))
        assertTrue(iguales.maximo > iguales.minimo)
        assertEquals(0.5f, Escala(7, 7, listOf(7)).fraccion(7), 0f)
        assertEquals(listOf(0L, 100L), Escalas.de(emptyList()).marcas)
    }

    @Test
    fun `negativos con escala desde cero`() {
        val e = Escalas.de(listOf(-30_000L, 80_000L), desdeCero = true)
        assertTrue(e.minimo <= -30_000L && 0L in e.marcas)
    }

    @Test
    fun `posiciones proporcionales a los dias y el punto mas cercano`() {
        val d = LocalDate.of(2026, 1, 1)
        val pos = Escalas.posiciones(listOf(d, d.plusDays(1), d.plusDays(4)))
        assertEquals(listOf(0f, 0.25f, 1f), pos)
        assertEquals(listOf(0.5f), Escalas.posiciones(listOf(d)))
        assertEquals(1, Escalas.masCercano(pos, 0.3f))
        assertEquals(2, Escalas.masCercano(pos, 0.9f))
        assertEquals(0, Escalas.masCercano(pos, 0f))
    }

    @Test
    fun `barras divergentes entre menos uno y uno`() {
        assertEquals(listOf(1f, -0.5f, 0f), Escalas.divergentes(listOf(200L, -100L, 0L)))
        assertEquals(listOf(0f, 0f), Escalas.divergentes(listOf(0L, 0L)))
        assertEquals(emptyList<Float>(), Escalas.divergentes(emptyList()))
    }

    @Test
    fun `el periodo recorta por fecha`() {
        val hoy = LocalDate.of(2026, 10, 2)
        val fechas = listOf(hoy.minusYears(2), hoy.minusMonths(6), hoy.minusMonths(2), hoy.minusDays(10), hoy)
        assertEquals(2, Periodo.MES.recortar(fechas, hoy) { it }.size)
        assertEquals(3, Periodo.TRIMESTRE.recortar(fechas, hoy) { it }.size)
        assertEquals(4, Periodo.ANO.recortar(fechas, hoy) { it }.size)
        assertEquals(5, Periodo.TODO.recortar(fechas, hoy) { it }.size)
    }

    @Test
    fun `variacion con porcentaje y sin base`() {
        val v = Variacion.de(Dinero(10_000), Dinero(11_550))
        assertEquals(Dinero(1_550), v.importe)
        assertEquals(BigDecimal("15.50"), v.porcentaje)
        assertEquals(BigDecimal("-50.00"), Variacion.de(Dinero(-2_000), Dinero(-3_000)).porcentaje)
        assertNull(Variacion.de(Dinero.CERO, Dinero(500)).porcentaje)
    }

    @Test
    fun `los porcentajes del reparto suman cien exactos`() {
        val p = Reparto.porciones(
            listOf(Parte("a", "A", Dinero(1)), Parte("b", "B", Dinero(1)), Parte("c", "C", Dinero(1))),
            "Otros",
        )
        assertEquals(BigDecimal("100.0"), p.fold(BigDecimal.ZERO) { acc, x -> acc + x.porcentaje })
        assertEquals(listOf("33.4", "33.3", "33.3"), p.map { it.porcentaje.toPlainString() })
        assertEquals(1f, p.map { it.fraccion }.sum(), 0.0001f)
    }

    @Test
    fun `el reparto ordena, une claves, quita lo no positivo y agrupa en otros`() {
        val partes = listOf(
            Parte("a", "A", Dinero(500)), Parte("b", "B", Dinero(300)), Parte("a", "A", Dinero(500)),
            Parte("c", "C", Dinero(100)), Parte("d", "D", Dinero(50)), Parte("e", "E", Dinero(50)),
            Parte("f", "F", Dinero(0)), Parte("g", "G", Dinero(-20)),
        )
        val p = Reparto.porciones(partes, "Otros", maximo = 3)
        assertEquals(listOf("a", "b", Reparto.OTROS), p.map { it.clave })
        assertEquals(listOf(Dinero(1_000), Dinero(300), Dinero(200)), p.map { it.importe })
        assertEquals(BigDecimal("100.0"), p.fold(BigDecimal.ZERO) { acc, x -> acc + x.porcentaje })
        assertEquals(emptyList<Porcion>(), Reparto.porciones(listOf(Parte("x", "X", Dinero.CERO)), "Otros"))
    }

    @Test
    fun `ultimos meses en orden y alineados con ceros`() {
        val hasta = YearMonth.of(2026, 2)
        val meses = Meses.ultimos(hasta, 4)
        assertEquals(listOf(YearMonth.of(2025, 11), YearMonth.of(2025, 12), YearMonth.of(2026, 1), hasta), meses)
        val enero = TotalesMes(YearMonth.of(2026, 1), Dinero(100), Dinero(50), Dinero.CERO, emptyMap(), emptyMap())
        val alineados = Meses.alinear(listOf(enero), meses)
        assertEquals(meses, alineados.map { it.mes })
        assertEquals(listOf(Dinero.CERO, Dinero.CERO, Dinero(100), Dinero.CERO), alineados.map { it.ingresos })
    }

    @Test
    fun `media redondeada y tasa de ahorro`() {
        assertEquals(Dinero(2), Meses.media(listOf(Dinero(1), Dinero(2))))
        assertEquals(Dinero(-2), Meses.media(listOf(Dinero(-1), Dinero(-2))))
        assertEquals(Dinero.CERO, Meses.media(emptyList()))
        assertEquals(BigDecimal("25.0"), Meses.tasaAhorro(Dinero(200_000), Dinero(50_000)))
        assertEquals(BigDecimal("-12.5"), Meses.tasaAhorro(Dinero(80_000), Dinero(-10_000)))
        assertNull(Meses.tasaAhorro(Dinero.CERO, Dinero(-500)))
    }

    @Test
    fun `con un mes de cada dos, los vecinos del elegido no se escriben`() {
        // Doce meses con salto 2 (se escriben feb, abr, jun, ago, oct y dic) y julio elegido: jun y ago se callan.
        assertTrue(pegadoAlElegido(5, seleccion = 6, salto = 2))
        assertTrue(pegadoAlElegido(7, seleccion = 6, salto = 2))
        assertFalse(pegadoAlElegido(3, seleccion = 6, salto = 2))
        assertFalse(pegadoAlElegido(5, seleccion = 6, salto = 1))
        assertFalse(pegadoAlElegido(5, seleccion = null, salto = 2))
    }
}
