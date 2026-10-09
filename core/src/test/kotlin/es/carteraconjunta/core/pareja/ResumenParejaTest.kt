package es.carteraconjunta.core.pareja

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.pareja.DatosPareja.ANA_Y_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.CASA
import es.carteraconjunta.core.pareja.DatosPareja.CUENTAS
import es.carteraconjunta.core.pareja.DatosPareja.DE_ANA
import es.carteraconjunta.core.pareja.DatosPareja.DE_LUIS
import es.carteraconjunta.core.pareja.DatosPareja.cuenta
import es.carteraconjunta.core.pareja.DatosPareja.mov
import es.carteraconjunta.core.pareja.DatosPareja.traspaso
import es.carteraconjunta.core.suma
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
        // Lo que entra sin ser una aportación.
        add(mov("interes", CASA, "2026-10-01", 250, "INTERESES", categoria = Categoria.INTERESES))
        add(mov("abono", CASA, "2026-09-20", 1_999, "DEVOLUCION AMAZON", categoria = Categoria.COMPRAS))
        // Gastos de la conjunta, y lo que sale sin ser un gasto: un traspaso de vuelta a Luis y una inversión.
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
        mes: YearMonth = octubre,
        cuentas: List<Cuenta> = CUENTAS,
    ) = ResumenPareja.calcular(movimientos, cuentas, reglas, mes)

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
        assertEquals(LocalDate.parse("2025-10-27") to LocalDate.parse("2026-11-05"), ResumenPareja.ventana(octubre))
        // En diciembre el año natural y los doce meses empiezan a la vez.
        assertEquals(LocalDate.parse("2025-12-27") to LocalDate.parse("2027-01-05"), ResumenPareja.ventana(YearMonth.of(2026, 12)))
    }

    // ---- Lo que entra, sale y queda ----

    @Test
    fun elMesEnCursoLoQueEntraLoQueSaleYLoQueQueda() {
        val r = resumen()
        val mes = r.de(Periodo.ESTE_MES)
        assertTrue(r.hayConjunta)
        assertTrue(r.hayAportaciones)
        assertTrue(r.hayMovimiento)
        // De dónde viene: lo de cada uno, lo que no se sabe de quién es y los intereses.
        assertEquals(Dinero(85_000), mes.de(Persona.P1))
        assertEquals(Dinero(80_000), mes.de(Persona.P2))
        assertEquals(Dinero(30_000), mes.sinIdentificar)
        assertEquals(Dinero(165_000), mes.identificado)
        assertEquals(Dinero(195_000), mes.totalAportado)
        assertEquals(Dinero(250), mes.otrasEntradas)
        assertEquals(Dinero(195_250), mes.entra)
        // Alquiler y supermercado; el traspaso de vuelta y la inversión no son gastos, ni lo de la cuenta de Ana.
        assertEquals(Dinero(95_540), mes.gastos)
        assertEquals(Dinero(99_710), mes.queda)
        assertEquals(Dinero(30_000), mes.aOtrasCuentas)
        // Las aportaciones del mes, de la más reciente a la más antigua; los intereses, aparte.
        assertEquals(listOf("nadie", "luis-2026-10", "2026-10-entra"), mes.aportaciones.map { it.movimiento.id })
        assertEquals(listOf("nadie"), mes.pendientes.map { it.movimiento.id })
        assertEquals(listOf("luis-2026-10", "2026-10-entra"), mes.identificadas.map { it.movimiento.id })
        assertEquals(listOf("interes"), mes.aparte.map { it.movimiento.id })
    }

    @Test
    fun loQueQuedaMenosLoQueSaleAOtrasCuentasEsLoQueHaCambiadoElSaldoDeLaConjunta() {
        val mes = resumen().de(Periodo.ESTE_MES)
        val movidoEnCasa = movimientos.filter { it.cuentaId == CASA.id && YearMonth.from(it.fecha) == octubre }.map { it.importe }.suma()
        assertEquals(Dinero(69_710), movidoEnCasa)
        assertEquals(movidoEnCasa, mes.queda - mes.aOtrasCuentas)
    }

    @Test
    fun lasDemasEntradasSonLasQueNoPoneNingunoYLasDeOtraConjuntaNoEntran() {
        val ahorro = cuenta("ahorro-casa", Titular.CONJUNTA)
        val dia = "2026-10-08"
        val extra = buildList {
            add(mov("bizum-amigo", CASA, dia, 2_500, "BIZUM DE PEDRO CENA", categoria = Categoria.BIZUM))
            // Dinero que pasa de una cuenta conjunta a otra: ni entra ni sale de la conjunta.
            addAll(traspaso("entre", ahorro, CASA, dia, 50_000))
        }
        val reglas = ANA_Y_LUIS.copy(asignaciones = mapOf(ClaveMovimiento(CASA.id, "bizum-amigo") to AsignacionManual.NO_ES))
        val antes = resumen().de(Periodo.ESTE_MES)
        val mes = resumen(movimientos + extra, reglas, cuentas = CUENTAS + ahorro).de(Periodo.ESTE_MES)
        // El Bizum de un amigo, apartado a mano, entra en la conjunta pero no lo pone nadie de los dos.
        assertEquals(antes.otrasEntradas + Dinero(2_500), mes.otrasEntradas)
        assertEquals(antes.totalAportado, mes.totalAportado)
        assertEquals(antes.entra + Dinero(2_500), mes.entra)
        assertEquals(antes.aOtrasCuentas, mes.aOtrasCuentas)
        assertEquals(antes.gastos, mes.gastos)
        assertEquals(
            listOf("bizum-amigo" to MotivoAparte.MANUAL, "entre-entra" to MotivoAparte.ENTRE_CONJUNTAS, "interes" to MotivoAparte.INTERESES),
            mes.aparte.map { it.movimiento.id to it.motivo },
        )
    }

    @Test
    fun losGastosVanPorCategoriaDeMayorAMenor() {
        val mes = resumen().de(Periodo.ESTE_MES)
        assertEquals(listOf(Categoria.HOGAR to Dinero(89_000), Categoria.SUPERMERCADO to Dinero(6_540)), mes.gastosPorCategoria.toList())
        assertEquals(mes.gastos, mes.gastosPorCategoria.values.suma())
        // En el año, el supermercado suma los dos meses.
        val ano = resumen().de(Periodo.ESTE_ANO)
        assertEquals(listOf(Categoria.HOGAR to Dinero(89_000), Categoria.SUPERMERCADO to Dinero(18_540)), ano.gastosPorCategoria.toList())
        // A igualdad, en el orden de las categorías.
        val iguales = listOf(
            mov("seguro", CASA, "2026-10-10", -5_000, "SEGURO", categoria = Categoria.SEGUROS),
            mov("luz", CASA, "2026-10-10", -5_000, "LUZ", categoria = Categoria.TELEFONO),
        )
        val conIguales = resumen(movimientos + iguales).de(Periodo.ESTE_MES).gastosPorCategoria.keys.toList()
        assertEquals(listOf(Categoria.HOGAR, Categoria.SUPERMERCADO, Categoria.TELEFONO, Categoria.SEGUROS), conIguales)
    }

    @Test
    fun decirDeQuienEsUnaEntradaCambiaDeDondeVieneYNoLoQueEntra() {
        val antes = resumen().de(Periodo.ESTE_MES)
        val asignada = ANA_Y_LUIS.copy(asignaciones = mapOf(ClaveMovimiento(CASA.id, "nadie") to AsignacionManual.P2))
        val despues = resumen(reglas = asignada).de(Periodo.ESTE_MES)
        assertEquals(Dinero.CERO, despues.sinIdentificar)
        assertEquals(Dinero(110_000), despues.de(Persona.P2))
        assertEquals(antes.entra, despues.entra)
        assertEquals(antes.queda, despues.queda)
    }

    @Test
    fun elAnoNaturalYLosDoceMesesNoSonLoMismo() {
        val r = resumen()
        val ano = r.de(Periodo.ESTE_ANO)
        val doce = r.de(Periodo.DOCE_MESES)
        // Nueve meses con aportaciones de los dos en 2026.
        assertEquals(Dinero(9 * 85_000L), ano.de(Persona.P1))
        assertEquals(Dinero(9 * 80_000L), ano.de(Persona.P2))
        assertEquals(Dinero(250 + 1_999), ano.otrasEntradas)
        assertEquals(Dinero(9 * 165_000L + 30_000 + 2_249), ano.entra)
        assertEquals(Dinero(95_540 + 12_000), ano.gastos)
        assertEquals(ano.entra - ano.gastos, ano.queda)
        // Los doce meses llegan a diciembre de 2025, cuando solo puso Ana.
        assertEquals(Dinero(10 * 85_000L), doce.de(Persona.P1))
        assertEquals(Dinero(9 * 80_000L), doce.de(Persona.P2))
        assertEquals(ano.gastos, doce.gastos)
        assertEquals(ano.entra + Dinero(85_000), doce.entra)
        assertEquals(listOf("interes", "abono"), ano.aparte.map { it.movimiento.id })
        assertEquals(19, ano.aportaciones.size)
        assertEquals(20, doce.aportaciones.size)
        assertEquals("dic-entra", doce.aportaciones.last().movimiento.id)
    }

    @Test
    fun unMesSinNadaVaACero() {
        val r = resumen()
        val agosto = r.porMes.first { it.mes == YearMonth.of(2026, 8) }
        assertEquals(CifrasMes.vacio(YearMonth.of(2026, 8)), agosto)
        // Y un mes en curso en el que aún no ha entrado ni salido nada.
        val noviembre = resumen(mes = YearMonth.of(2026, 11))
        val mes = noviembre.de(Periodo.ESTE_MES)
        assertEquals(Dinero.CERO, mes.entra)
        assertEquals(Dinero.CERO, mes.gastos)
        assertEquals(Dinero.CERO, mes.queda)
        assertFalse(mes.conMovimiento)
        assertEquals(emptyList<Aportacion>(), mes.aportaciones)
        assertTrue(noviembre.hayAportaciones)
    }

    @Test
    fun elGraficoLlevaUnMesPorBarraEnOrdenYCerosDondeNoHayNada() {
        val r = resumen()
        val delMes = r.grafico(Periodo.ESTE_MES)
        assertEquals((5..10).map { YearMonth.of(2026, it) }, delMes.map { it.mes })
        assertEquals(listOf(165_000L, 165_000L, 165_000L, 0L, 166_999L, 195_250L), delMes.map { it.entra.centimos })
        assertEquals(listOf(0L, 0L, 0L, 0L, 12_000L, 95_540L), delMes.map { it.gastos.centimos })
        assertEquals(Dinero(30_000), delMes.last().sinIdentificar)

        val doce = r.grafico(Periodo.DOCE_MESES)
        assertEquals(12, doce.size)
        assertEquals(Dinero.CERO, doce[0].entra)
        assertEquals(Dinero(85_000), doce[1].de(Persona.P1))
        assertEquals(Dinero.CERO, doce[1].de(Persona.P2))
        assertEquals(10, r.grafico(Periodo.ESTE_ANO).size)
        // Los meses de la ventana van una sola vez y en orden.
        assertEquals(r.porMes.map { it.mes }.distinct().sorted(), r.porMes.map { it.mes })
    }

    // ---- Sin cuenta conjunta, sin movimientos ----

    @Test
    fun sinCuentaConjuntaNoHayNadaQueContar() {
        val r = resumen(cuentas = listOf(DE_ANA, DE_LUIS))
        assertFalse(r.hayConjunta)
        assertFalse(r.hayAportaciones)
        assertFalse(r.hayMovimiento)
        Periodo.entries.forEach { periodo ->
            val c = r.de(periodo)
            assertEquals(Dinero.CERO, c.entra)
            assertEquals(Dinero.CERO, c.gastos)
            assertEquals(Dinero.CERO, c.aOtrasCuentas)
            assertEquals(emptyList<Aportacion>(), c.aportaciones)
            assertEquals(emptyList<EntradaAparte>(), c.aparte)
        }
    }

    @Test
    fun conCuentaConjuntaYSinMovimientos() {
        val r = resumen(movimientos = emptyList())
        assertTrue(r.hayConjunta)
        assertFalse(r.hayAportaciones)
        assertFalse(r.hayMovimiento)
        assertEquals(Dinero.CERO, r.de(Periodo.DOCE_MESES).entra)
        assertEquals(12, r.grafico(Periodo.DOCE_MESES).size)
    }

    @Test
    fun conGastosYSinAportacionesHayMovimiento() {
        val soloGastos = listOf(mov("alquiler", CASA, "2026-10-03", -89_000, "ALQUILER", categoria = Categoria.HOGAR))
        val r = resumen(movimientos = soloGastos)
        assertFalse(r.hayAportaciones)
        assertTrue(r.hayMovimiento)
        assertEquals(Dinero(-89_000), r.de(Periodo.ESTE_MES).queda)
    }

    @Test
    fun loDeFueraDeLaVentanaNoCuentaEnNingunPeriodo() {
        val viejo = mov("viejo", CASA, "2025-10-31", 99_000, "TRANSFERENCIA DE LUIS")
        val r = resumen(movimientos = movimientos + viejo)
        assertEquals(resumen().de(Periodo.DOCE_MESES), r.de(Periodo.DOCE_MESES))
    }
}
