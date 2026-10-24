package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Casa
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * El ahorro del mes antes de cobrar: con la previsión de «Próximos cargos», la misma de esa tarjeta. Cuentas e importes
 * inventados.
 */
class AhorroPrevistoTest {

    private val hoy = LocalDate.parse("2026-10-23")
    private val octubre = YearMonth.of(2026, 10)
    private val meses = Casa.DE_JUNIO_A_SEPTIEMBRE

    /** La nómina de Ana llega el 28 de cada mes; el seguro, el 26. */
    private val historia: List<Movimiento> =
        Casa.cadaMes(Casa.ANA, meses, 28, 224_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA) +
            Casa.cadaMes(Casa.ANA, meses, 26, -4_500, "SEGUROS INVENTADOS", Categoria.SEGUROS)

    /** Lo que va de octubre: algo de ingresos y bastante gasto. Sale más de lo que entra. */
    private val octubreHastaHoy = listOf(
        Casa.mov(Casa.ANA, "2026-10-05", 105_289, "VENTA INVENTADA DE SEGUNDA MANO", Categoria.OTROS_INGRESOS),
        Casa.mov(Casa.ANA, "2026-10-10", -248_567, "SUPERMERCADO INVENTADO", Categoria.SUPERMERCADO),
    )

    private fun previsto(movs: List<Movimiento>, vista: Vista = Vista.P1): AhorroPrevisto? {
        val totales = Totales.delMes(movs, Casa.CUENTAS, vista, octubre)
        return AhorroPrevisto.de(totales, ProximosCargos.calcular(movs, Casa.CUENTAS, vista, hoy))
    }

    @Test
    fun antesDeCobrarCuentaConLaNominaQueFaltaYConLosRecibosQueFaltan() {
        val movs = historia + octubreHastaHoy
        val ahorro = previsto(movs)
        assertNotNull(ahorro)
        ahorro!!
        // −1.432,78 € de lo que va de mes, +2.240,00 € de la nómina del 28 y −45,00 € del seguro del 26.
        assertEquals(Dinero(-143_278), ahorro.ahorro)
        assertEquals(Dinero(-143_278 + 224_000 - 4_500), ahorro.previsto)
        assertEquals(LocalDate.parse("2026-10-28"), ahorro.unico?.fecha)
        assertTrue(ahorro.soloNominas)
        assertEquals(1, ahorro.cargos.size)
        // Es negativo hoy, pero el mes acaba en positivo: no es para pintarlo en rojo.
        assertTrue(ahorro.antesDeCobrar)
    }

    @Test
    fun laCifraEsLaDeProximosCargosAlCentimo() {
        val movs = historia + octubreHastaHoy
        val prevision = ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.P1, hoy)
        val totales = Totales.delMes(movs, Casa.CUENTAS, Vista.P1, octubre)
        val ahorro = AhorroPrevisto.de(totales, prevision)!!
        assertEquals(totales.ahorro + prevision.totalIngresos - prevision.totalCargos, ahorro.previsto)
        assertEquals(prevision.ingresos, ahorro.ingresos)
        assertEquals(prevision.cargos, ahorro.cargos)
    }

    @Test
    fun siAunConLaNominaSaleMasDeLoQueEntraSiEsMotivoDeRojo() {
        val caro = Casa.mov(Casa.ANA, "2026-10-15", -300_000, "MUEBLES INVENTADOS", Categoria.HOGAR)
        val ahorro = previsto(historia + octubreHastaHoy + caro)!!
        assertTrue(ahorro.previsto.esNegativo)
        assertFalse(ahorro.antesDeCobrar)
    }

    @Test
    fun conLaNominaYaCobradaNoHayPrevisionQueContar() {
        // Ya ha llegado la de octubre: el ahorro de hoy dice cómo va el mes.
        val cobrada = Casa.mov(Casa.ANA, "2026-10-22", 224_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA)
        assertNull(previsto(historia + octubreHastaHoy + cobrada))
    }

    @Test
    fun sinNadaQueVayaAEntrarNoHayPrevision() {
        // La conjunta se llena con traspasos, que no son ingresos: no se le prevé ningún ingreso.
        assertNull(previsto(historia + octubreHastaHoy, Vista.CONJUNTA))
    }

    @Test
    fun unaPrevisionDeOtroMesNoSeMezcla() {
        val movs = historia + octubreHastaHoy
        val totalesDeSeptiembre = Totales.delMes(movs, Casa.CUENTAS, Vista.P1, YearMonth.of(2026, 9))
        assertNull(AhorroPrevisto.de(totalesDeSeptiembre, ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.P1, hoy)))
        assertNull(AhorroPrevisto.de(totalesDeSeptiembre, null))
    }
}
