package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.inicio.AhorroPrevisto
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Una devolución que entra como ingreso (la de un seguro pagado otro mes) es extraordinaria (decidido por el dueño el 25
 * de octubre de 2026): cuenta en las cifras de su mes, pero no sube las medias de ingresos ni se espera en el ahorro
 * previsto de los meses siguientes. Datos inventados (ver [Casa]).
 */
class DevolucionesExtraordinariasTest {

    private val hoy = LocalDate.parse("2026-10-10")
    private val octubre = YearMonth.of(2026, 10)
    private val septiembre = YearMonth.of(2026, 9)

    /** Nómina de 2.000 € el 28 de junio a septiembre; el seguro de 3.383 € en julio y su devolución en septiembre. */
    private val movs = run {
        val nominas = Casa.cadaMes(Casa.CONJUNTA, Casa.DE_JUNIO_A_SEPTIEMBRE, 28, 200_000, "NOMINA EMPRESA INVENTADA", Categoria.NOMINA)
        val seguro = Casa.mov(Casa.CONJUNTA, "2026-07-15", -338_300, "SEGURO HOGAR INVENTADO", Categoria.SEGUROS)
        val devolucion = Casa.mov(
            Casa.CONJUNTA, "2026-09-12", 338_300, "DEVOLUCION SEGURO HOGAR INVENTADO", Categoria.SEGUROS, Devoluciones.parId(seguro),
        )
        nominas + seguro + devolucion + Casa.mov(Casa.CONJUNTA, "2026-10-03", -12_000, "SUPER INVENTADO", Categoria.SUPERMERCADO)
    }

    @Test
    fun laCifraDelMesEnQueEntraNoCambia() {
        val sep = Totales.delMes(movs, Casa.CUENTAS, Vista.TOTAL, septiembre)
        assertEquals(Dinero(538_300), sep.ingresos)
        assertEquals(Dinero(338_300), sep.ingresosPorCategoria[Categoria.SEGUROS])
        assertEquals(Dinero(338_300), sep.ingresosDevueltos)
        assertEquals(Dinero(200_000), sep.ingresosSinDevoluciones)
        assertEquals(Dinero(538_300), sep.ahorro)
    }

    @Test
    fun noSubeLaMediaDeIngresosDeLosMesesSiguientes() {
        val resumen = Analisis.resumen(movs, Casa.CUENTAS, Vista.TOTAL, octubre)
        // Julio, agosto y septiembre (junio empieza a medias).
        assertEquals(3, resumen.mesesMedia)
        // Tres nóminas de 2.000 €: la devolución de septiembre no sube la media.
        assertEquals(Dinero(200_000), resumen.mediaIngresos)
        // Ni la comparación con el mes anterior, que sin ella también es una nómina.
        assertEquals(Dinero(200_000), resumen.ingresosVsAnterior.referencia)

        val ano = ResumenAnual.calcular(movs, Casa.CUENTAS, Vista.TOTAL, 2026, hoy)
        assertEquals(Dinero(1_138_300), ano.ingresos)
        assertEquals(Dinero(200_000), ano.mediaIngresos)
    }

    @Test
    fun elAhorroPrevistoNoCuentaConElla() {
        val prevision = ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy)
        // Solo la nómina se espera; la devolución del seguro no vuelve a entrar.
        assertEquals(listOf(Categoria.NOMINA), prevision.ingresos.map { it.categoria })
        assertEquals(Dinero(200_000), prevision.totalIngresos)
        val esteMes = Totales.delMes(movs, Casa.CUENTAS, Vista.TOTAL, octubre)
        val ahorro = checkNotNull(AhorroPrevisto.de(esteMes, prevision))
        assertEquals(esteMes.ahorro + Dinero(200_000) - ahorro.gastoQueFalta, ahorro.previsto)
        assertTrue(ahorro.previsto < Dinero(200_000))
    }
}
