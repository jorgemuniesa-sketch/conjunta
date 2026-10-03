package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.pareja.DatosPareja.ANA_Y_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.CASA
import es.carteraconjunta.core.pareja.DatosPareja.CUENTAS
import es.carteraconjunta.core.pareja.DatosPareja.DE_ANA
import es.carteraconjunta.core.pareja.DatosPareja.DE_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.mov
import es.carteraconjunta.core.pareja.DatosPareja.traspaso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ResumenParejaTest {

    private val octubre = YearMonth.of(2026, 10)

    /**
     * Ana traspasa 850 € cada mes desde su cuenta; Luis manda 800 € desde un banco que la app no ve. En agosto nadie
     * puso nada, en diciembre de 2025 solo Ana y en octubre hay además una entrada que no se sabe de quién es.
     */
    private val movimientos: List<Movimiento> = buildList {
        addAll(traspaso("dic", DE_ANA, CASA, "2025-12-01", 85_000))
        listOf("2026-01", "2026-02", "2026-03", "2026-04", "2026-05", "2026-06", "2026-07", "2026-09", "2026-10").forEach { mes ->
            addAll(traspaso(mes, DE_ANA, CASA, "$mes-01", 85_000, "TRASPASO A CUENTA DE CASA"))
            add(mov("luis-$mes", CASA, "$mes-02", 80_000, "TRANSFERENCIA DE LUIS GASTOS DE CASA"))
        }
        add(mov("nadie", CASA, "2026-10-03", 30_000, "TRANSFERENCIA RECIBIDA"))
        // Lo que no es aportación.
        add(mov("interes", CASA, "2026-10-01", 250, "INTERESES", categoria = Categoria.INTERESES))
        add(mov("abono", CASA, "2026-09-20", 1_999, "DEVOLUCION AMAZON", categoria = Categoria.COMPRAS))
        // Gastos de la conjunta, y lo que no cuenta como gasto: un traspaso de vuelta y una inversión.
        add(mov("alquiler", CASA, "2026-10-03", -89_000, "ALQUILER", categoria = Categoria.HOGAR))
        add(mov("super", CASA, "2026-10-04", -6_540, "MERCADONA", categoria = Categoria.SUPERMERCADO))
        add(mov("super-sept", CASA, "2026-09-12", -12_000, "MERCADONA", categoria = Categoria.SUPERMERCADO))
        addAll(traspaso("vuelta", CASA, DE_LUIS, "2026-10-05", 10_000))
        add(mov("fondo", CASA, "2026-10-06", -20_000, "PLAN DE INVERSION", categoria = Categoria.INVERSION))
        // Un gasto de una cuenta personal no es de la conjunta.
        add(mov("cena", DE_ANA, "2026-10-04", -4_000, "RESTAURANTE", categoria = Categoria.RESTAURANTES))
    }

    private fun resumen(
        movimientos: List<Movimiento> = this.movimientos,
        reglas: ReglasPareja = ANA_Y_LUIS,
        reparto: Reparto = Reparto.A_PARTES_IGUALES,
        mes: YearMonth = octubre,
    ) = ResumenPareja.calcular(movimientos, CUENTAS, reglas, reparto, mes)

    // ---- Periodos ----

    @Test
    fun losMesesDeCadaPeriodo() {
        assertEquals(listOf(octubre), Periodo.ESTE_MES.meses(octubre))
        assertEquals((1..10).map { YearMonth.of(2026, it) }, Periodo.ESTE_ANO.meses(octubre))
        assertEquals(listOf(YearMonth.of(2026, 1)), Periodo.ESTE_ANO.meses(YearMonth.of(2026, 1)))
        val doce = Periodo.DOCE_MESES.meses(octubre)
        assertEquals(12, doce.size)
        assertEquals(YearMonth.of(2025, 11), doce.first())
        assertEquals(octubre, doce.last())
    }

    @Test
    fun elGraficoDelMesLlevaTambienLosCincoAnteriores() {
        assertEquals((5..10).map { YearMonth.of(2026, it) }, Periodo.ESTE_MES.mesesDelGrafico(octubre))
        assertEquals(Periodo.ESTE_ANO.meses(octubre), Periodo.ESTE_ANO.mesesDelGrafico(octubre))
        assertEquals(Periodo.DOCE_MESES.meses(octubre), Periodo.DOCE_MESES.mesesDelGrafico(octubre))
        // En febrero, el gráfico del mes llega al año anterior.
        assertEquals(YearMonth.of(2025, 9), Periodo.ESTE_MES.mesesDelGrafico(YearMonth.of(2026, 2)).first())
    }

    @Test
    fun laVentanaQueSeLeeCubreLosTresPeriodosConMargenParaLosTraspasos() {
        assertEquals(LocalDate.parse("2025-10-29") to LocalDate.parse("2026-11-03"), ResumenPareja.ventana(octubre))
        // En diciembre el año natural y los doce meses empiezan a la vez.
        assertEquals(LocalDate.parse("2025-12-29") to LocalDate.parse("2027-01-03"), ResumenPareja.ventana(YearMonth.of(2026, 12)))
    }

    // ---- Cifras ----

    @Test
    fun elMesEnCurso() {
        val r = resumen()
        val mes = r.de(Periodo.ESTE_MES)
        assertTrue(r.hayConjunta)
        assertTrue(r.hayAportaciones)
        assertEquals(Dinero(85_000), mes.de(Persona.P1))
        assertEquals(Dinero(80_000), mes.de(Persona.P2))
        assertEquals(Dinero(30_000), mes.sinIdentificar)
        assertEquals(Dinero(165_000), mes.identificado)
        assertEquals(Dinero(195_000), mes.total)
        // Alquiler y supermercado; el traspaso de vuelta y la inversión no son gastos, ni lo de la cuenta de Ana.
        assertEquals(Dinero(95_540), mes.gastos)
        assertEquals(Dinero(99_460), mes.diferencia)
        // Las aportaciones del mes, de la más reciente a la más antigua; los intereses, aparte.
        assertEquals(listOf("nadie", "luis-2026-10", "2026-10-entra"), mes.aportaciones.map { it.movimiento.id })
        assertEquals(listOf("nadie"), mes.pendientes.map { it.movimiento.id })
        assertEquals(listOf("luis-2026-10", "2026-10-entra"), mes.identificadas.map { it.movimiento.id })
        assertEquals(listOf("interes"), mes.aparte.map { it.movimiento.id })
    }

    @Test
    fun loSinIdentificarNoCuentaEnElEquilibrio() {
        val e = resumen().de(Periodo.ESTE_MES).equilibrio
        assertEquals(Persona.P1, e.delante)
        assertEquals(Dinero(5_000), e.deMas)
        assertEquals(Dinero(5_000), e.falta)
        // Al asignarla a Luis, es él quien ha puesto de más.
        val asignada = ANA_Y_LUIS.copy(asignaciones = mapOf(ClaveMovimiento(CASA.id, "nadie") to AsignacionManual.P2))
        val despues = resumen(reglas = asignada).de(Periodo.ESTE_MES)
        assertEquals(Dinero.CERO, despues.sinIdentificar)
        assertEquals(Dinero(110_000), despues.de(Persona.P2))
        assertEquals(Persona.P2, despues.equilibrio.delante)
        assertEquals(Dinero(25_000), despues.equilibrio.falta)
    }

    @Test
    fun elAnoNaturalYLosDoceMesesNoSonLoMismo() {
        val r = resumen()
        val ano = r.de(Periodo.ESTE_ANO)
        val doce = r.de(Periodo.DOCE_MESES)
        // Nueve meses con aportaciones de los dos en 2026.
        assertEquals(Dinero(9 * 85_000L), ano.de(Persona.P1))
        assertEquals(Dinero(9 * 80_000L), ano.de(Persona.P2))
        assertEquals(Dinero(9 * 5_000L), ano.equilibrio.deMas)
        // Los doce meses llegan a diciembre de 2025, cuando solo puso Ana.
        assertEquals(Dinero(10 * 85_000L), doce.de(Persona.P1))
        assertEquals(Dinero(9 * 80_000L), doce.de(Persona.P2))
        assertEquals(Dinero(130_000), doce.equilibrio.deMas)
        assertEquals(ano.gastos, doce.gastos)
        assertEquals(Dinero(95_540 + 12_000), ano.gastos)
        assertEquals(listOf("interes", "abono"), ano.aparte.map { it.movimiento.id })
        assertEquals(19, ano.aportaciones.size)
        assertEquals(20, doce.aportaciones.size)
        assertEquals("dic-entra", doce.aportaciones.last().movimiento.id)
    }

    @Test
    fun unMesSinAportacionesVaACero() {
        val r = resumen()
        val agosto = r.porMes.first { it.mes == YearMonth.of(2026, 8) }
        assertEquals(CifrasMes.vacio(YearMonth.of(2026, 8)), agosto)
        // Y un mes en curso en el que aún no ha puesto nadie.
        val noviembre = resumen(mes = YearMonth.of(2026, 11))
        val mes = noviembre.de(Periodo.ESTE_MES)
        assertEquals(Dinero.CERO, mes.total)
        assertEquals(Dinero.CERO, mes.gastos)
        assertTrue(mes.equilibrio.aLaPar)
        assertEquals(emptyList<Aportacion>(), mes.aportaciones)
        assertTrue(noviembre.hayAportaciones)
    }

    @Test
    fun elGraficoLlevaUnMesPorBarraEnOrdenYCerosDondeNoHayNada() {
        val r = resumen()
        val delMes = r.grafico(Periodo.ESTE_MES)
        assertEquals((5..10).map { YearMonth.of(2026, it) }, delMes.map { it.mes })
        assertEquals(listOf(85_000L, 85_000L, 85_000L, 0L, 85_000L, 85_000L), delMes.map { it.de(Persona.P1).centimos })
        assertEquals(listOf(80_000L, 80_000L, 80_000L, 0L, 80_000L, 80_000L), delMes.map { it.de(Persona.P2).centimos })
        assertEquals(Dinero(30_000), delMes.last().sinIdentificar)
        assertEquals(Dinero(12_000), delMes[4].gastos)

        val doce = r.grafico(Periodo.DOCE_MESES)
        assertEquals(12, doce.size)
        assertEquals(Dinero.CERO, doce[0].de(Persona.P1))
        assertEquals(Dinero(85_000), doce[1].de(Persona.P1))
        assertEquals(Dinero.CERO, doce[1].de(Persona.P2))
        assertEquals(10, r.grafico(Periodo.ESTE_ANO).size)
        // Los meses de la ventana van una sola vez y en orden.
        assertEquals(r.porMes.map { it.mes }.distinct().sorted(), r.porMes.map { it.mes })
    }

    @Test
    fun conRepartoSetentaTreinta() {
        val r = resumen(reparto = Reparto(70))
        assertEquals(Reparto(70), r.reparto)
        val e = r.de(Periodo.ESTE_MES).equilibrio
        // Con 800 € de Luis a Ana le tocaban 1.866,67 €: le faltan 1.016,67 €. A Luis, con 850 € de Ana, le tocaban 364,29 €.
        assertEquals(Persona.P2, e.delante)
        assertEquals(Dinero(43_571), e.deMas)
        assertEquals(Dinero(101_667), e.falta)
        assertEquals(Reparto(70), e.reparto)
    }

    // ---- Sin cuenta conjunta, sin movimientos ----

    @Test
    fun sinCuentaConjuntaNoHayNadaQueContar() {
        val soloPersonales = listOf(DE_ANA, DE_LUIS)
        val r = ResumenPareja.calcular(movimientos, soloPersonales, ANA_Y_LUIS, Reparto.A_PARTES_IGUALES, octubre)
        assertFalse(r.hayConjunta)
        assertFalse(r.hayAportaciones)
        Periodo.entries.forEach { periodo ->
            val c = r.de(periodo)
            assertEquals(Dinero.CERO, c.total)
            assertEquals(Dinero.CERO, c.gastos)
            assertTrue(c.equilibrio.aLaPar)
            assertEquals(emptyList<Aportacion>(), c.aportaciones)
            assertEquals(emptyList<EntradaAparte>(), c.aparte)
        }
    }

    @Test
    fun conCuentaConjuntaYSinMovimientos() {
        val r = resumen(movimientos = emptyList())
        assertTrue(r.hayConjunta)
        assertFalse(r.hayAportaciones)
        assertEquals(Dinero.CERO, r.de(Periodo.DOCE_MESES).total)
        assertEquals(12, r.grafico(Periodo.DOCE_MESES).size)
    }

    @Test
    fun loDeFueraDeLaVentanaNoCuentaEnNingunPeriodo() {
        val viejo = mov("viejo", CASA, "2025-10-31", 99_000, "TRANSFERENCIA DE LUIS")
        val r = resumen(movimientos = movimientos + viejo)
        assertEquals(resumen().de(Periodo.DOCE_MESES).aportado, r.de(Periodo.DOCE_MESES).aportado)
    }
}
