package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** El resumen del año con las reglas de *Totales*. Datos inventados. */
class ResumenAnualTest {

    private val hoy = LocalDate.parse("2026-10-03")

    private fun mes(m: Int, ano: Int = 2026) = YearMonth.of(ano, m)

    @Test
    fun sumaElAnoSinTraspasosYConLaInversionAparte() {
        val movs = listOf(
            D.mov("2026-01-28", 200_000, Categoria.NOMINA),
            D.mov("2026-01-10", -50_000, Categoria.SUPERMERCADO),
            D.mov("2026-02-28", 200_000, Categoria.NOMINA),
            D.mov("2026-02-10", -30_000, Categoria.SUPERMERCADO),
            D.mov("2026-02-11", -20_000, Categoria.RESTAURANTES),
            // Ni los traspasos ni la inversión son gastos; la inversión se enseña aparte.
            D.mov("2026-02-12", -100_000, Categoria.TRASPASO),
            D.mov("2026-02-12", 100_000, Categoria.TRASPASO),
            D.mov("2026-02-13", -40_000, Categoria.INVERSION),
            // Sin categoría todavía: cuenta como otros gastos.
            D.mov("2026-03-01", -1_000, null),
            // De otros años: no entran.
            D.mov("2025-12-31", -99_000, Categoria.COMPRAS),
            D.mov("2027-01-01", -99_000, Categoria.COMPRAS),
        )
        val r = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2026, hoy)

        assertEquals(2026, r.ano)
        assertEquals(Dinero(400_000), r.ingresos)
        assertEquals(Dinero(101_000), r.gastos)
        assertEquals(Dinero(40_000), r.invertido)
        assertEquals(Dinero(299_000), r.ahorro)
        assertEquals(BigDecimal("74.8"), r.tasaAhorro)
        assertTrue(r.hayDatos)
        // Los doce meses, de enero a diciembre, con los vacíos a cero.
        assertEquals((1..12).map { mes(it) }, r.meses.map { it.mes })
        assertEquals(Dinero(50_000), r.meses[0].gastos)
        assertEquals(Dinero(50_000), r.meses[1].gastos)
        assertEquals(Dinero(40_000), r.meses[1].invertido)
        assertEquals(Dinero.CERO, r.meses[11].gastos)
    }

    @Test
    fun lasCategoriasVanDeMayorAMenorConSuParte() {
        val movs = listOf(
            D.mov("2026-01-10", -30_000, Categoria.SUPERMERCADO),
            D.mov("2026-05-10", -30_000, Categoria.SUPERMERCADO),
            D.mov("2026-03-10", -90_000, Categoria.HOGAR),
            D.mov("2026-04-10", -30_000, Categoria.RESTAURANTES),
            D.mov("2026-04-11", -20_000, Categoria.INVERSION),
            D.mov("2026-04-12", 500_000, Categoria.NOMINA),
        )
        val r = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2026, hoy)

        assertEquals(listOf(Categoria.HOGAR, Categoria.SUPERMERCADO, Categoria.RESTAURANTES), r.categorias.map { it.categoria })
        assertEquals(listOf(Dinero(90_000), Dinero(60_000), Dinero(30_000)), r.categorias.map { it.gasto })
        assertEquals(listOf(BigDecimal("50.0"), BigDecimal("33.3"), BigDecimal("16.7")), r.categorias.map { it.peso })
    }

    @Test
    fun respetaLaVista() {
        val movs = listOf(
            D.mov("2026-02-10", -30_000, Categoria.SUPERMERCADO, cuenta = D.CONJUNTA),
            D.mov("2026-02-11", -20_000, Categoria.RESTAURANTES, cuenta = D.P1),
            D.mov("2026-02-28", 200_000, Categoria.NOMINA, cuenta = D.P1),
        )
        val conjunta = ResumenAnual.calcular(movs, D.CUENTAS, Vista.CONJUNTA, 2026, hoy)
        assertEquals(Dinero(30_000), conjunta.gastos)
        assertEquals(Dinero.CERO, conjunta.ingresos)
        assertNull(conjunta.tasaAhorro)
        val deP1 = ResumenAnual.calcular(movs, D.CUENTAS, Vista.P1, 2026, hoy)
        assertEquals(Dinero(20_000), deP1.gastos)
        assertEquals(Dinero(200_000), deP1.ingresos)
        val deP2 = ResumenAnual.calcular(movs, D.CUENTAS, Vista.P2, 2026, hoy)
        assertFalse(deP2.hayDatos)
        assertEquals(emptyList<YearMonth>(), deP2.mesesContados)
        assertNull(deP2.mediaGastos)
        assertNull(deP2.mediaAhorro)
        assertEquals(Vista.P2, deP2.vista)
    }

    @Test
    fun lasMediasDelAnoEnCursoSoloCuentanLosMesesCerrados() {
        val movs = listOf(
            D.mov("2026-07-03", -60_000, Categoria.HOGAR),
            D.mov("2026-07-28", 150_000, Categoria.NOMINA),
            D.mov("2026-08-10", -90_000, Categoria.HOGAR),
            D.mov("2026-08-28", 150_000, Categoria.NOMINA),
            D.mov("2026-09-10", -30_000, Categoria.HOGAR),
            D.mov("2026-09-28", 210_000, Categoria.NOMINA),
            // Octubre va por el día 3: suma en el año, pero no baja la media ni es el mes de menos gasto.
            D.mov("2026-10-02", -1_000, Categoria.SUPERMERCADO),
        )
        val r = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2026, hoy)

        // Los meses anteriores al primer movimiento no cuentan como meses sin gastos.
        assertEquals(listOf(mes(7), mes(8), mes(9)), r.mesesContados)
        assertEquals(Dinero(181_000), r.gastos)
        assertEquals(Dinero(60_000), r.mediaGastos)
        assertEquals(Dinero(170_000), r.mediaIngresos)
        assertEquals(Dinero(110_000), r.mediaAhorro)
        assertEquals(mes(8), r.mesMasGasto?.mes)
        assertEquals(Dinero(90_000), r.mesMasGasto?.gastos)
        assertEquals(mes(9), r.mesMenosGasto?.mes)
    }

    @Test
    fun enUnAnoPasadoCuentanTodosSusMesesDesdeElPrimeroConDatos() {
        val movs = listOf(
            D.mov("2024-11-04", -10_000, Categoria.HOGAR),
            D.mov("2025-03-10", -120_000, Categoria.HOGAR),
            D.mov("2025-06-10", -60_000, Categoria.HOGAR),
        )
        val r = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2025, hoy)
        // Hay datos desde 2024: los doce meses de 2025 cuentan, también los que no tienen gastos.
        assertEquals((1..12).map { mes(it, 2025) }, r.mesesContados)
        assertEquals(Dinero(15_000), r.mediaGastos)
        assertEquals(mes(3, 2025), r.mesMasGasto?.mes)
        // Con varios meses a cero, el de menos gasto es el primero de ellos.
        assertEquals(mes(1, 2025), r.mesMenosGasto?.mes)

        val primerAno = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2024, hoy)
        assertEquals(listOf(mes(11, 2024), mes(12, 2024)), primerAno.mesesContados)
        assertEquals(Dinero(5_000), primerAno.mediaGastos)
    }

    @Test
    fun elPrimerMesSePuedeDarDesdeFueraCuandoSoloSeLeenLosMovimientosDelAno() {
        val delAno = listOf(D.mov("2026-03-02", -90_000, Categoria.HOGAR))
        val soloConLoLeido = ResumenAnual.calcular(delAno, D.CUENTAS, Vista.TOTAL, 2026, hoy)
        assertEquals((3..9).map { mes(it) }, soloConLoLeido.mesesContados)
        // Si el primer movimiento llega a mitad de mes, ese mes está a medias: se empieza en el siguiente.
        val aMedias = ResumenAnual.calcular(listOf(D.mov("2026-03-18", -90_000, Categoria.HOGAR)), D.CUENTAS, Vista.TOTAL, 2026, hoy)
        assertEquals((4..9).map { mes(it) }, aMedias.mesesContados)
        val conHistoria = ResumenAnual.calcular(delAno, D.CUENTAS, Vista.TOTAL, 2026, hoy, primerMes = mes(5, 2025))
        assertEquals((1..9).map { mes(it) }, conHistoria.mesesContados)
        assertEquals(Dinero(10_000), conHistoria.mediaGastos)
    }

    @Test
    fun siAunNoHayNingunMesCerradoCuentaElMesEnCurso() {
        val movs = listOf(
            D.mov("2026-10-01", -30_000, Categoria.HOGAR),
            D.mov("2026-10-02", 100_000, Categoria.NOMINA),
        )
        val r = ResumenAnual.calcular(movs, D.CUENTAS, Vista.TOTAL, 2026, hoy)
        assertEquals(listOf(mes(10)), r.mesesContados)
        assertEquals(Dinero(30_000), r.mediaGastos)
        // Con un solo mes no hay mes de más ni de menos gasto.
        assertNull(r.mesMasGasto)
        assertNull(r.mesMenosGasto)
    }

    @Test
    fun elMesDeMenosGastoNoRepiteElDeMasNiSaleSinGastos() {
        val iguales = ResumenAnual.calcular(
            listOf(D.mov("2026-08-03", -30_000, Categoria.HOGAR), D.mov("2026-09-10", -30_000, Categoria.HOGAR)),
            D.CUENTAS, Vista.TOTAL, 2026, hoy,
        )
        // A igual gasto, el primero es el de más y el siguiente el de menos: nunca el mismo mes dos veces.
        assertEquals(mes(8), iguales.mesMasGasto?.mes)
        assertEquals(mes(9), iguales.mesMenosGasto?.mes)

        val sinGastos = ResumenAnual.calcular(
            listOf(D.mov("2026-08-28", 100_000, Categoria.NOMINA), D.mov("2026-09-28", 100_000, Categoria.NOMINA)),
            D.CUENTAS, Vista.TOTAL, 2026, hoy,
        )
        assertNull(sinGastos.mesMasGasto)
        assertNull(sinGastos.mesMenosGasto)
    }

    @Test
    fun losMesesContados() {
        val octubre = mes(10)
        assertEquals((1..9).map { mes(it) }, ResumenAnual.mesesContados(2026, octubre, mes(4, 2024)))
        assertEquals((6..9).map { mes(it) }, ResumenAnual.mesesContados(2026, octubre, mes(6)))
        assertEquals(listOf(octubre), ResumenAnual.mesesContados(2026, octubre, octubre))
        // Los datos empiezan a mitad del mes en curso: el primer mes completo sería el siguiente, y cuenta el mes en curso.
        assertEquals(listOf(octubre), ResumenAnual.mesesContados(2026, octubre, mes(11)))
        assertEquals(listOf(mes(1)), ResumenAnual.mesesContados(2026, mes(1), mes(4, 2024)))
        assertEquals((1..11).map { mes(it) }, ResumenAnual.mesesContados(2026, mes(12), mes(4, 2024)))
        assertEquals((4..12).map { mes(it, 2024) }, ResumenAnual.mesesContados(2024, octubre, mes(4, 2024)))
        // Sin movimientos, antes de los primeros o en un año que no ha llegado.
        assertEquals(emptyList<YearMonth>(), ResumenAnual.mesesContados(2026, octubre, null))
        assertEquals(emptyList<YearMonth>(), ResumenAnual.mesesContados(2023, octubre, mes(4, 2024)))
        assertEquals(emptyList<YearMonth>(), ResumenAnual.mesesContados(2027, octubre, mes(4, 2024)))
    }

    @Test
    fun losAnosQueSePuedenElegir() {
        assertEquals(listOf(2026, 2025, 2024), ResumenAnual.anos(LocalDate.parse("2024-11-10"), hoy))
        assertEquals(listOf(2026), ResumenAnual.anos(LocalDate.parse("2026-02-01"), hoy))
        assertEquals(listOf(2026), ResumenAnual.anos(null, hoy))
        // Un movimiento con una fecha posterior a hoy no inventa años.
        assertEquals(listOf(2026), ResumenAnual.anos(LocalDate.parse("2031-01-01"), hoy))
    }
}
