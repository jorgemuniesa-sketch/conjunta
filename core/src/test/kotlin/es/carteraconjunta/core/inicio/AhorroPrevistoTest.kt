package es.carteraconjunta.core.inicio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Analisis
import es.carteraconjunta.core.analisis.Casa
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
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

    /** La previsión del mes como la arma Inicio: la de «Próximos cargos» con la previsión de gasto del análisis. */
    private fun prevision(movs: List<Movimiento>, vista: Vista = Vista.P1) =
        ProximosCargos.calcular(movs, Casa.CUENTAS, vista, hoy)
            .copy(gastoPrevisto = Analisis.calcular(movs, Casa.CUENTAS, vista, octubre, hoy).acumulado.proyeccion?.estimada)

    private fun previsto(movs: List<Movimiento>, vista: Vista = Vista.P1): AhorroPrevisto? =
        AhorroPrevisto.de(Totales.delMes(movs, Casa.CUENTAS, vista, octubre), prevision(movs, vista))

    @Test
    fun antesDeCobrarCuentaConLaNominaQueFaltaYConLosRecibosQueFaltan() {
        val movs = historia + octubreHastaHoy
        val ahorro = previsto(movs)
        assertNotNull(ahorro)
        ahorro!!
        // −1.432,78 € de lo que va de mes, +2.240,00 € de la nómina del 28 y −45,00 € del seguro del 26: la previsión de
        // gasto solo añadiría 11,61 € (los 45 € de media por los 8 días que faltan), menos que el seguro que falta.
        assertEquals(Dinero(-143_278), ahorro.ahorro)
        assertEquals(Dinero(4_500), ahorro.gastoQueFalta)
        assertEquals(Dinero(-143_278 + 224_000 - 4_500), ahorro.previsto)
        assertEquals(LocalDate.parse("2026-10-28"), ahorro.unico?.fecha)
        assertTrue(ahorro.soloNominas)
        // Es negativo hoy, pero el mes acaba en positivo: no es para pintarlo en rojo.
        assertTrue(ahorro.antesDeCobrar)
    }

    @Test
    fun elDiaDeLaNominaSoloSiLlegaEsteMes() {
        val ahorro = previsto(historia + octubreHastaHoy)!!
        assertEquals(28, ahorro.diaDelUnico)
        // La nómina del 30 de septiembre que llega con retraso a primeros de octubre: «la nómina que falta», no «del 30».
        val atrasada = ahorro.unico!!.copy(fecha = LocalDate.parse("2026-09-30"), atrasado = true)
        assertNull(ahorro.copy(ingresos = listOf(atrasada)).diaDelUnico)
        // Con dos ingresos no hay uno que nombrar.
        assertNull(ahorro.copy(ingresos = listOf(ahorro.unico!!, ahorro.unico!!)).diaDelUnico)
    }

    @Test
    fun cuadraConLaPrevisionDeGastoDelPresupuestoSinContarDosVecesLosRecibos() {
        // Con 1.000 € de súper cada mes, la previsión de gasto añade 269,68 € por los 8 días que faltan (1.045 € de media),
        // más que el seguro que falta: ese seguro ya va dentro y no se resta otra vez.
        val conSuper = historia + Casa.cadaMes(Casa.ANA, meses, 12, -100_000, "SUPERMERCADO INVENTADO", Categoria.SUPERMERCADO)
        val movs = conSuper + octubreHastaHoy
        val totales = Totales.delMes(movs, Casa.CUENTAS, Vista.P1, octubre)
        val prevision = prevision(movs)
        val ahorro = AhorroPrevisto.de(totales, prevision)!!
        val analisis = Analisis.calcular(movs, Casa.CUENTAS, Vista.P1, octubre, hoy)
        val presupuesto = Presupuestos.progreso(
            listOf(Presupuesto("total", Vista.P1, null, Dinero(300_000), YearMonth.of(2026, 1))), analisis.resumen, Vista.P1, hoy,
        ).single()
        // La tarjeta cuadra consigo misma: lo que entra en el mes menos la «Previsión a fin de mes» del presupuesto.
        assertEquals(Dinero(26_968), ahorro.gastoQueFalta)
        assertEquals(totales.ingresos + prevision.totalIngresos - presupuesto.proyeccion, ahorro.previsto)
        assertEquals(prevision.ingresos, ahorro.ingresos)
    }

    @Test
    fun sinPrevisionDeGastoRestaLosRecibosQueFaltan() {
        val movs = historia + octubreHastaHoy
        val sinGasto = ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.P1, hoy)
        val ahorro = AhorroPrevisto.de(Totales.delMes(movs, Casa.CUENTAS, Vista.P1, octubre), sinGasto)!!
        assertEquals(sinGasto.totalCargos, ahorro.gastoQueFalta)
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
        assertNull(AhorroPrevisto.de(totalesDeSeptiembre, prevision(movs)))
        assertNull(AhorroPrevisto.de(totalesDeSeptiembre, null))
    }
}
