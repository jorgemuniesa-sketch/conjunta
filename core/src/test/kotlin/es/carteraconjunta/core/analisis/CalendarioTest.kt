package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * El calendario de los próximos 60 días, con las cuentas de [Casa] y cifras echadas a mano. Hoy es sábado 3 de octubre
 * de 2026: el calendario va del 1 de octubre (lo llegado) al 2 de diciembre (lo previsto).
 */
class CalendarioTest {

    private val hoy = LocalDate.parse("2026-10-03")
    private val meses = Casa.DE_JUNIO_A_SEPTIEMBRE
    private fun d(texto: String) = LocalDate.parse(texto)

    private fun calendario(
        movs: List<Movimiento>,
        vista: Vista = Vista.TOTAL,
        cuentas: List<Cuenta> = Casa.CUENTAS,
        planes: List<Plan> = emptyList(),
        ocultos: Set<String> = emptySet(),
    ) = ProximosCargos.conCalendario(movs, cuentas, vista, hoy, planes, ocultos)

    /**
     * El alquiler de casa el día 5 (890 €), la nómina de Ana el 28 (2.240 €) y el traspaso de Ana a casa el día 1
     * (850 €, con concepto en las dos cuentas; el de octubre ya ha llegado).
     */
    private fun lasCuentasDeCadaMes(): List<Movimiento> {
        val traspasos = (meses + "2026-10").flatMap { mes ->
            val par = "par-$mes"
            listOf(
                Casa.mov(Casa.ANA, "$mes-01", -85_000, "TRASPASO A CASA", Categoria.TRASPASO, par),
                Casa.mov(Casa.CONJUNTA, "$mes-01", 85_000, "TRASPASO A CASA", Categoria.TRASPASO, par),
            )
        }
        return Casa.cadaMes(Casa.CONJUNTA, meses, 5, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.VIVIENDA) +
            Casa.cadaMes(Casa.ANA, meses, 28, 224_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA) +
            traspasos
    }

    @Test
    fun laPrevisionCruzaElFinDeMesConLasMismasSeriesQueLaDelMes() {
        val movs = lasCuentasDeCadaMes()
        val (mes, cal) = calendario(movs)

        assertEquals(d("2026-10-01"), cal.desde)
        assertEquals(d("2026-12-02"), cal.hasta)
        assertEquals(63, cal.dias.size)
        // El alquiler, en octubre y en noviembre; la nómina, igual; los traspasos de noviembre y diciembre, con sus dos patas.
        val previstos = cal.previstos
        assertEquals(listOf(d("2026-10-05"), d("2026-11-05")), previstos.filter { it.nombre.startsWith("RECIBO ALQUILER") }.map { it.fecha })
        assertEquals(listOf(d("2026-10-28"), d("2026-11-28")), previstos.filter { it.clase == ClasePrevisto.INGRESO }.map { it.fecha })
        val traspasos = previstos.filter { it.clase == ClasePrevisto.TRASPASO }
        assertEquals(4, traspasos.size)
        assertEquals(setOf(d("2026-11-01"), d("2026-12-01")), traspasos.map { it.fecha }.toSet())
        // Lo del mes es lo mismo que «Próximos cargos» calcula por su lado.
        assertEquals(ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy), mes)
        assertEquals(mes.saldoFinDeMes, cal.dia(d("2026-10-31"))!!.saldo)
    }

    @Test
    fun elSaldoDeCadaDiaSaleDelLeidoYUnTraspasoEntreVuestrasCuentasNoCambiaElTotal() {
        val (_, cal) = calendario(lasCuentasDeCadaMes())

        // 3.000 + 2.000 + 120 = 5.120 €. El 5, -890; el 28, +2.240; el 1 de noviembre, el traspaso no cambia nada.
        val total = cal.total!!
        assertEquals(Dinero(512_000), total.inicial)
        assertEquals(Dinero(512_000), cal.dia(hoy)!!.saldo)
        assertEquals(Dinero(423_000), cal.dia(d("2026-10-05"))!!.saldo)
        assertEquals(Dinero(647_000), cal.dia(d("2026-10-28"))!!.saldo)
        assertEquals(Dinero(647_000), cal.dia(d("2026-11-01"))!!.saldo)
        assertEquals(Dinero.CERO, cal.dia(d("2026-11-01"))!!.neto)
        assertEquals(Dinero(782_000), total.final)
        assertEquals(Dinero(423_000), total.minimo)
        assertEquals(d("2026-10-05"), total.diaMinimo)
        assertNull(total.primerDiaEnNegativo)

        // Cada cuenta, con su pata: Ana baja el 1 y casa sube.
        val noviembre = cal.dia(d("2026-11-01"))!!
        assertEquals(Dinero(339_000), noviembre.saldos.getValue("ana"))
        assertEquals(Dinero(296_000), noviembre.saldos.getValue("casa"))
        assertEquals(Dinero(12_000), noviembre.saldos.getValue("broker"))
        assertEquals(listOf("casa", "ana", "broker"), cal.cuentas.map { it.cuentaId })
        assertEquals(Dinero(478_000), cal.cuentas[1].tramo.final)
        assertTrue(noviembre.cambiaDeSitio)
        assertEquals(Dinero.CERO, noviembre.entra)
        assertEquals(Dinero.CERO, noviembre.sale)
    }

    @Test
    fun laProximaNominaYComoSeLlegaAElla() {
        val (_, cal) = calendario(lasCuentasDeCadaMes())

        assertEquals(d("2026-10-28"), cal.nomina!!.fecha)
        assertEquals("ana", cal.nomina!!.cuentaId)
        assertTrue(cal.nominaEnLaVista)
        val hasta = cal.hastaLaNomina!!
        assertEquals(d("2026-10-27"), hasta.hasta)
        assertEquals(Dinero(423_000), hasta.final)
        assertEquals(Dinero(423_000), hasta.minimo)
        assertEquals(d("2026-10-05"), hasta.diaMinimo)
        assertFalse(hasta.aproximado)
    }

    @Test
    fun laConjuntaNoCobraNominaYMiraLaDeCualquierCuenta() {
        val (_, cal) = calendario(lasCuentasDeCadaMes(), Vista.CONJUNTA)

        assertEquals(listOf("casa"), cal.cuentas.map { it.cuentaId })
        // Solo lo de casa: el alquiler y la pata del traspaso que entra.
        assertTrue(cal.previstos.all { it.cuentaId == "casa" })
        assertEquals(d("2026-10-28"), cal.nomina!!.fecha)
        assertFalse(cal.nominaEnLaVista)
        // 3.000 €; el 5, -890 (2.110); el 1 de noviembre, +850 (2.960); el 5, -890 (2.070); el 1 de diciembre, +850.
        val hasta = cal.hastaLaNomina!!
        assertEquals(Dinero(211_000), hasta.final)
        assertEquals(d("2026-10-05"), hasta.diaMinimo)
        assertEquals(Dinero(207_000), cal.total!!.minimo)
        assertEquals(d("2026-11-05"), cal.total!!.diaMinimo)
        assertEquals(Dinero(292_000), cal.total!!.final)
        // Lo llegado el 1 de octubre, en su día: el traspaso, que no es ingreso.
        val uno = cal.dia(d("2026-10-01"))!!
        assertEquals(1, uno.llegados.size)
        assertEquals(Dinero(85_000), uno.neto)
        assertEquals(Dinero.CERO, uno.entra)
        assertTrue(uno.cambiaDeSitio)
        assertNull(uno.saldo)
    }

    @Test
    fun siNoLlegaDiceElPrimerDiaEnNegativoAntesDeLaNomina() {
        val casa = Casa.cuenta("casa", Titular.CONJUNTA, 50_000)
        val cuentas = listOf(casa, Casa.ANA, Casa.BROKER)
        val movs = Casa.cadaMes(casa, meses, 5, -40_000, "RECIBO ALQUILER INVENTADO", Categoria.VIVIENDA) +
            Casa.cadaMes(casa, meses, 20, -30_000, "COLEGIO INVENTADO", Categoria.EDUCACION) +
            Casa.cadaMes(Casa.ANA, meses, 28, 224_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA)
        val (_, cal) = calendario(movs, Vista.CONJUNTA, cuentas)

        // 500 €; el 5, -400 (100); el 20, -300 (-200): ocho días antes de la nómina del 28.
        val hasta = cal.hastaLaNomina!!
        assertEquals(d("2026-10-20"), hasta.primerDiaEnNegativo)
        assertEquals(Dinero(-20_000), hasta.minimo)
        assertEquals(d("2026-10-20"), hasta.diaMinimo)
        assertEquals(listOf("casa"), cal.enNegativo.map { it.cuentaId })
        assertEquals(Dinero(-20_000), cal.dia(d("2026-10-20"))!!.saldo)
    }

    @Test
    fun losImportesQueVarianLosDeCadaAnoYLoQueNoEsUnRecibo() {
        val luz = listOf(6_000L, 7_500L, 9_000L, 7_000L).mapIndexed { i, c ->
            Casa.mov(Casa.CONJUNTA, "${meses[i]}-09", -c, "LUZ INVENTADA RECIBO", Categoria.SUMINISTROS)
        }
        val seguro = listOf("2024-11-15", "2025-11-14").map { Casa.mov(Casa.CONJUNTA, it, -30_000, "SEGURO HOGAR INVENTADO", Categoria.SEGUROS) }
        val nube = Casa.cadaMes(Casa.CONJUNTA, meses, 20, -199, "NUBE INVENTADA", Categoria.SUSCRIPCIONES)
        val movs = luz + seguro + nube
        val oculta = ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy).recibos.first { it.nombre == "NUBE INVENTADA" }

        val (mes, cal) = calendario(movs, ocultos = setOf(oculta.claveParaOcultar))

        // La luz varía: se espera la mediana de las tres últimas (75 €), aproximada, en octubre y en noviembre.
        val deLuz = cal.previstos.filter { it.nombre.startsWith("LUZ") }
        assertEquals(listOf(d("2026-10-09"), d("2026-11-09")), deLuz.map { it.fecha })
        assertTrue(deLuz.all { it.variable && it.importe == Dinero(7_500) })
        assertTrue(cal.dia(d("2026-10-09"))!!.aproximado)
        assertTrue(cal.total!!.aproximado)
        // El seguro de cada año llega en noviembre: fuera del mes, dentro del calendario.
        val anual = cal.previstos.single { it.nombre.startsWith("SEGURO") }
        assertEquals(d("2026-11-14"), anual.fecha)
        assertEquals(12, anual.cadaMeses)
        assertTrue(mes.cargos.none { it.nombre.startsWith("SEGURO") })
        // Lo que no es un recibo ni se espera ni mueve el saldo.
        assertTrue(cal.previstos.none { it.nombre == "NUBE INVENTADA" })
        assertEquals(Dinero(512_000 - 7_500 - 7_500 - 30_000), cal.total!!.final)
    }

    @Test
    fun losPlanesSalenCadaSemanaDeLaCuentaDeTradeRepublic() {
        val plan = Plan("plan-1", Persona.P2, "IE00INVENTADO", Dinero(5_000), DayOfWeek.MONDAY.value, d("2026-01-05"), null, OrigenPlan.MANUAL)
        val (mes, cal) = calendario(emptyList(), Vista.P2, planes = listOf(plan))

        // Los lunes del 5 de octubre al 30 de noviembre: nueve.
        val ejecuciones = cal.previstos.filter { it.clase == ClasePrevisto.INVERSION }
        assertEquals(9, ejecuciones.size)
        assertEquals(d("2026-11-30"), ejecuciones.last().fecha)
        assertTrue(ejecuciones.all { it.cuentaId == "broker" })
        assertEquals(4, mes.otros.size)
        // 120 €: el tercer lunes ya no llega (-30 €).
        assertEquals(d("2026-10-19"), cal.total!!.primerDiaEnNegativo)
        assertEquals(Dinero(12_000 - 45_000), cal.total!!.final)
        assertTrue(cal.conSeries)
        assertNull(cal.nomina)
    }

    @Test
    fun unaNominaConRetrasoCuentaHoyYLaProximaEsLaSiguiente() {
        // La nómina llega el día 1 y la de octubre aún no ha llegado: sigue pendiente unos días y cuenta desde hoy.
        val movs = Casa.cadaMes(Casa.ANA, meses, 1, 224_000, "NOMINA TALLERES INVENTADOS", Categoria.NOMINA)
        val (_, cal) = calendario(movs, Vista.P1)

        val deHoy = cal.dia(hoy)!!.previstos.single()
        assertTrue(deHoy.atrasado)
        assertEquals(Dinero(424_000), cal.dia(hoy)!!.saldo)
        assertEquals(d("2026-11-01"), cal.nomina!!.fecha)
        assertEquals(d("2026-10-31"), cal.hastaLaNomina!!.hasta)
    }

    @Test
    fun loDeUnDiaQueCaeEnFinDeSemanaSeQuedaEnEseDia() {
        // Como en «Próximos cargos», el día no se mueve: el margen de unos días ya cubre que el banco lo pase el lunes.
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 4, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val (_, cal) = calendario(movs, Vista.CONJUNTA)

        val primero = cal.previstos.first()
        assertEquals(d("2026-10-04"), primero.fecha)
        assertEquals(DayOfWeek.SUNDAY, primero.fecha.dayOfWeek)
    }

    @Test
    fun sinNadaQueSeRepitaElSaldoSeQuedaComoEsta() {
        val (_, cal) = calendario(emptyList(), Vista.CONJUNTA)

        assertFalse(cal.conSeries)
        assertTrue(cal.futuros.all { it.vacio })
        assertEquals(Dinero(300_000), cal.total!!.final)
        assertEquals(Dinero(300_000), cal.total!!.minimo)
        assertEquals(hoy, cal.total!!.diaMinimo)
        assertNull(cal.hastaLaNomina)
    }

    @Test
    fun sinSaldoLeidoNoHaySaldoPrevisto() {
        val sinSaldo = Casa.cuenta("casa", Titular.CONJUNTA, null)
        val movs = Casa.cadaMes(sinSaldo, meses, 5, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.VIVIENDA)
        val (_, cal) = calendario(movs, Vista.CONJUNTA, listOf(sinSaldo))

        assertNull(cal.total)
        assertTrue(cal.cuentas.isEmpty())
        assertNull(cal.dia(d("2026-10-05"))!!.saldo)
        assertEquals(Dinero(89_000), cal.dia(d("2026-10-05"))!!.sale)
    }

    @Test
    fun enLosUltimosDiasDelMesSeVeElComienzoDelQueViene() {
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 4, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.VIVIENDA) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 10, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 11, -1_099, "MUSICA INVENTADA", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 2, 150_000, "NOMINA INVENTADA", Categoria.NOMINA)
        fun el(dia: String) = ProximosCargos.conCalendario(movs, listOf(Casa.CONJUNTA), Vista.CONJUNTA, d(dia)).second.alEmpezarElMesQueViene

        // Hasta el día 10 de octubre, por día; lo del 11 ya se verá.
        assertEquals(listOf("2026-10-02", "2026-10-04", "2026-10-10").map(::d), el("2026-09-28").map { it.fecha })
        assertEquals(3, el("2026-09-21").size)
        // A mitad de mes aún no.
        assertTrue(el("2026-09-20").isEmpty())
    }
}
