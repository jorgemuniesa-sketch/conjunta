package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Cuentas, comercios e importes inventados para las pruebas de «Próximos cargos» y de los destacados. */
internal object Casa {
    val CONJUNTA = cuenta("casa", Titular.CONJUNTA, 300_000)
    val ANA = cuenta("ana", Titular.P1, 200_000)
    val BROKER = cuenta("broker", Titular.P2, 12_000, banco = "Trade Republic")
    val CUENTAS = listOf(CONJUNTA, ANA, BROKER)

    fun cuenta(id: String, titular: Titular, saldo: Long?, banco: String = "Banco Inventado", fechaSaldo: String? = null) = Cuenta(
        id, banco, "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, saldo?.let(::Dinero),
        fechaSaldo?.let(LocalDate::parse), null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private var n = 0

    fun mov(cuenta: Cuenta, fecha: String, centimos: Long, texto: String, categoria: Categoria? = null, par: String? = null) = Movimiento(
        cuenta.id, "p${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, categoria, null, par,
    )

    /** Un movimiento igual el día [dia] de cada uno de los [meses] (`"2026-06"`…). */
    fun cadaMes(cuenta: Cuenta, meses: List<String>, dia: Int, centimos: Long, texto: String, categoria: Categoria? = null): List<Movimiento> =
        meses.map { mov(cuenta, "$it-${dia.toString().padStart(2, '0')}", centimos, texto, categoria) }

    val DE_JUNIO_A_SEPTIEMBRE = listOf("2026-06", "2026-07", "2026-08", "2026-09")
}

class ProximosCargosTest {

    private val hoy = LocalDate.parse("2026-10-03")
    private val meses = Casa.DE_JUNIO_A_SEPTIEMBRE

    private fun prever(
        movs: List<Movimiento>,
        vista: Vista = Vista.TOTAL,
        dia: LocalDate = hoy,
        cuentas: List<Cuenta> = Casa.CUENTAS,
        planes: List<Plan> = emptyList(),
    ) = ProximosCargos.calcular(movs, cuentas, vista, dia, planes)

    @Test
    fun losCargosFijosQueNoHanLlegadoSalenConSuDiaSuImporteYSuCuenta() {
        val movs = Casa.cadaMes(Casa.ANA, meses, 4, -1_399, "STREAMFLIX.COM 0915", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 21, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES) +
            // Este se cobra el día 2 y el de octubre ya ha llegado: no falta.
            Casa.cadaMes(Casa.ANA, meses + "2026-10", 2, -199, "NUBE INVENTADA", Categoria.SUSCRIPCIONES)
        val p = prever(movs)

        assertEquals(listOf("STREAMFLIX.COM 0915", "CANAL INVENTADO PLUS"), p.cargos.map { it.nombre })
        val primero = p.cargos.first()
        assertEquals(LocalDate.parse("2026-10-04"), primero.fecha)
        assertEquals(Dinero(1_399), primero.importe)
        assertEquals("ana", primero.cuentaId)
        assertEquals(Categoria.SUSCRIPCIONES, primero.categoria)
        assertFalse(primero.variable)
        assertFalse(primero.atrasado)
        assertEquals(1, primero.cadaMeses)
        assertEquals(LocalDate.parse("2026-10-21"), p.cargos.last().fecha)
        assertEquals(Dinero(2_298), p.totalCargos)
        assertFalse(p.aproximado)
        assertTrue(p.hayPrevistos)
        // Lo que ya ha llegado este mes queda apuntado, con lo que solía costar.
        val llegado = p.llegados.single()
        assertEquals("NUBE INVENTADA", llegado.serie.nombre)
        assertEquals(Dinero(199), llegado.importe)
        assertEquals(Dinero(199), llegado.habitual)
    }

    @Test
    fun todoLoQueVeRecurrentesEstaEntreLasSeries() {
        val movs = Casa.cadaMes(Casa.ANA, meses, 4, -1_399, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.ANA, meses, 17, -999, "STREAMFLIX.COM", Categoria.SUSCRIPCIONES) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val recurrentes = Recurrentes.detectar(Analisis.gastos(movs, Casa.CUENTAS, Vista.TOTAL), hoy)
        val series = prever(movs).series
        assertEquals(3, recurrentes.size)
        assertEquals(
            recurrentes.map { Triple(it.cuentaId, it.clave, it.importe) }.toSet(),
            series.map { Triple(it.cuentaId, it.clave, it.habitual) }.toSet(),
        )
        // Dos suscripciones del mismo comercio son dos series, cada una con su día.
        assertEquals(listOf(4, 17), prever(movs).cargos.filter { it.clave == "streamflix" }.map { it.fecha.dayOfMonth })
    }

    @Test
    fun unReciboDeImporteVariableSeEsperaPorLaMedianaDeLosTresUltimos() {
        val luz = listOf(6_000L, 9_800L, 7_200L, 5_400L, 8_000L).mapIndexed { i, c ->
            Casa.mov(Casa.CONJUNTA, "2026-0${5 + i}-09", -c, "ELECTRICA INVENTADA RECIBO LUZ", Categoria.HOGAR)
        }
        // Recurrentes no lo ve: los importes se apartan más de un 10 %.
        assertTrue(Recurrentes.detectar(luz, hoy).isEmpty())
        val cargo = prever(luz).cargos.single()
        assertEquals(LocalDate.parse("2026-10-09"), cargo.fecha)
        assertEquals(Dinero(7_200), cargo.importe)
        assertTrue(cargo.variable)
        assertTrue(prever(luz).aproximado)

        // Con solo tres cobros de importes dispares aún no se da por cosa de cada mes.
        assertTrue(prever(luz.takeLast(3)).cargos.isEmpty())
    }

    @Test
    fun unasComprasQuePorAzarDistanUnMesNoSonUnRecibo() {
        // Cada 34 días: los huecos son los de algo mensual, pero el día del mes no para de moverse.
        val viajes = listOf("2026-04-02" to 1_240L, "2026-05-06" to 890L, "2026-06-09" to 1_510L, "2026-07-13" to 1_020L, "2026-08-16" to 1_330L, "2026-09-19" to 940L)
            .map { (fecha, c) -> Casa.mov(Casa.ANA, fecha, -c, "TAXI INVENTADO", Categoria.TRANSPORTE) }
        assertTrue(prever(viajes).series.isEmpty())
        // Ni aunque sea siempre a primeros de mes: con el importe bailando, un taxi al mes no es un recibo.
        val puntual = listOf("2026-04-01", "2026-05-02", "2026-06-01", "2026-07-03", "2026-08-01", "2026-09-02").mapIndexed { i, fecha ->
            Casa.mov(Casa.ANA, fecha, -1_000L - 300 * i, "TAXI INVENTADO", Categoria.TRANSPORTE)
        }
        assertTrue(prever(puntual).series.isEmpty())
        // Fuera del gasto de cada día sí, con seis cobros; a un recibo de la casa le bastan cuatro.
        fun de(categoria: Categoria?, cuantos: Int) = prever(puntual.takeLast(cuantos).map { it.copy(categoria = categoria) }).series.size
        assertEquals(1, de(Categoria.OTROS_GASTOS, 6))
        assertEquals(0, de(Categoria.OTROS_GASTOS, 5))
        assertEquals(1, de(null, 6))
        assertEquals(1, de(Categoria.HOGAR, 4))
        assertEquals(0, de(Categoria.HOGAR, 3))
        // Con el importe fijo es de los de Recurrentes, sea de lo que sea.
        assertEquals(1, prever(puntual.takeLast(3).map { it.copy(importe = Dinero(-1_500)) }).series.size)
    }

    @Test
    fun unReciboDeCadaTresMesesSeEsperaElMesQueToca() {
        val agua = listOf("2026-01-19", "2026-04-20", "2026-07-19").map { Casa.mov(Casa.CONJUNTA, it, -4_700, "RECIBO AGUA INVENTADA", Categoria.HOGAR) }
        val cargo = prever(agua).cargos.single()
        assertEquals(LocalDate.parse("2026-10-19"), cargo.fecha)
        assertEquals(3, cargo.cadaMeses)
        assertEquals(Dinero(4_700), cargo.importe)
        // En septiembre no toca: el siguiente es el de octubre.
        assertTrue(prever(agua, dia = LocalDate.parse("2026-09-03")).cargos.isEmpty())
        // Y cada dos meses, igual.
        val gas = listOf("2026-04-15", "2026-06-15", "2026-08-14").map { Casa.mov(Casa.CONJUNTA, it, -5_100, "GAS INVENTADO", Categoria.HOGAR) }
        assertEquals(listOf(LocalDate.parse("2026-10-15") to 2), prever(gas).cargos.map { it.fecha to it.cadaMeses })
        // Tres compras que distan dos meses, fuera de las categorías de recibos, aún no son una serie.
        assertTrue(prever(gas.map { it.copy(categoria = Categoria.COMPRAS) }).series.isEmpty())
    }

    @Test
    fun unCargoQueSeRetrasaSiguePendienteUnaSemanaYLuegoSeDaPorPerdido() {
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 2, -2_785, "SEGURO INVENTADO HOGAR", Categoria.SEGUROS)
        val tarde = prever(movs, dia = LocalDate.parse("2026-10-05")).cargos.single()
        assertEquals(LocalDate.parse("2026-10-02"), tarde.fecha)
        assertTrue(tarde.atrasado)
        // Sigue contando para el saldo: puede llegar en cualquier momento.
        assertEquals(Dinero(300_000 - 2_785), prever(movs, dia = LocalDate.parse("2026-10-05")).saldos.first { it.cuentaId == "casa" }.finDeMes)
        assertEquals(1, prever(movs, dia = LocalDate.parse("2026-10-09")).cargos.size)
        // A los ocho días ya no se espera este mes; el siguiente es el de noviembre.
        assertTrue(prever(movs, dia = LocalDate.parse("2026-10-10")).cargos.isEmpty())
    }

    @Test
    fun siElComercioCobraOtroImporteElCargoFijoSeDaPorLlegado() {
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.mov(Casa.CONJUNTA, "2026-10-02", -4_500, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val p = prever(movs)
        assertTrue(p.cargos.isEmpty())
        val llegado = p.llegados.single()
        assertEquals(Dinero(4_500), llegado.importe)
        assertEquals(Dinero(3_600), llegado.habitual)
        assertEquals(LocalDate.parse("2026-10-02"), llegado.fecha)

        // Una compra suelta del mismo comercio a mitad de ciclo no es el recibo.
        val conCompra = Casa.cadaMes(Casa.CONJUNTA, meses, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.mov(Casa.CONJUNTA, "2026-09-20", -12_000, "TELEFONO INVENTADO", Categoria.TELEFONO)
        assertEquals(1, prever(conCompra).cargos.size)
    }

    @Test
    fun laNominaQueFaltaEsUnIngresoYLaPagaExtraNoLaInfla() {
        val nominas = listOf(224_000L, 224_000L, 422_000L, 224_000L, 224_000L, 224_000L).mapIndexed { i, c ->
            Casa.mov(Casa.ANA, "2026-0${4 + i}-28", c, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA)
        }
        val p = prever(nominas)
        assertTrue(p.cargos.isEmpty())
        val nomina = p.ingresos.single()
        assertEquals(ClasePrevisto.INGRESO, nomina.clase)
        assertEquals(LocalDate.parse("2026-10-28"), nomina.fecha)
        assertEquals(Dinero(224_000), nomina.importe)
        assertTrue(nomina.entra)
        assertEquals(Dinero(224_000), p.totalIngresos)
        assertEquals(Dinero(200_000 + 224_000), p.saldos.first { it.cuentaId == "ana" }.finDeMes)
        assertFalse(nomina.variable)
        // Si la última es la de la paga extra, se espera la mediana de las tres últimas, que es la de un mes normal.
        val enJulio = prever(nominas.take(3) + Casa.mov(Casa.ANA, "2026-03-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA), dia = LocalDate.parse("2026-07-03"))
        assertEquals(Dinero(224_000), enJulio.ingresos.single().importe)
        assertTrue(enJulio.ingresos.single().variable)
        // Cuando ya ha llegado la de este mes, no falta.
        assertTrue(prever(nominas + Casa.mov(Casa.ANA, "2026-10-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA), dia = LocalDate.parse("2026-10-29")).ingresos.isEmpty())
    }

    @Test
    fun elSaldoPrevistoRestaLosCargosSumaLosIngresosYDiceCuandoQuedaEnNegativo() {
        val cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, 10_000), Casa.ANA)
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 5, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.HOGAR) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 9, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 12, 90_000, "TRANSFERENCIA DE BENITO", Categoria.OTROS_INGRESOS)
        val p = prever(movs, Vista.CONJUNTA, cuentas = cuentas)
        val casa = p.saldos.single()
        assertEquals(Dinero(10_000), casa.hoy)
        assertEquals(Dinero(10_000 - 89_000 - 3_600 + 90_000), casa.finDeMes)
        assertEquals(Dinero(10_000 - 89_000 - 3_600), casa.minimo)
        assertEquals(LocalDate.parse("2026-10-09"), casa.diaMinimo)
        assertEquals(LocalDate.parse("2026-10-05"), casa.primerDiaEnNegativo)
        assertFalse(casa.yaEnNegativo)
        assertEquals(listOf(casa), p.enNegativo)
        assertEquals(Dinero(10_000), p.saldoHoy)
        assertEquals(Dinero(7_400), p.saldoFinDeMes)

        // Con saldo de sobra no hay aviso, y el mínimo es el del peor día.
        val holgada = prever(movs, Vista.CONJUNTA, cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, 100_000))).saldos.single()
        assertNull(holgada.primerDiaEnNegativo)
        assertEquals(Dinero(7_400), holgada.minimo)
    }

    @Test
    fun elSaldoSeMiraAlAcabarElDiaYUnaCuentaYaEnNegativoLoDice() {
        // El mismo día 5 entra el ingreso y sale el recibo: el día acaba en positivo y no hay aviso.
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 5, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.HOGAR) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 5, 90_000, "TRANSFERENCIA DE BENITO", Categoria.OTROS_INGRESOS)
        val justa = prever(movs, Vista.CONJUNTA, cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, 10_000)))
        assertTrue(justa.enNegativo.isEmpty())
        assertEquals(Dinero(11_000), justa.saldoFinDeMes)

        val enRojo = prever(emptyList(), Vista.CONJUNTA, cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, -2_500)))
        assertFalse(enRojo.hayPrevistos)
        assertTrue(enRojo.hayQueContar)
        val roja = enRojo.saldos.single()
        assertTrue(roja.yaEnNegativo)
        assertEquals(hoy, roja.primerDiaEnNegativo)
        assertEquals(Dinero(-2_500), roja.minimo)

        // Una cuenta sin saldo leído no tiene previsión, pero sus cargos sí se listan.
        val sinSaldo = prever(movs, Vista.CONJUNTA, cuentas = listOf(Casa.cuenta("casa", Titular.CONJUNTA, null)))
        assertTrue(sinSaldo.saldos.isEmpty())
        assertNull(sinSaldo.saldoFinDeMes)
        assertEquals(1, sinSaldo.cargos.size)
    }

    @Test
    fun unTraspasoEntraEnLaConjuntaYNoMueveElTotal() {
        val movs = meses.flatMap { mes ->
            listOf(
                Casa.mov(Casa.ANA, "$mes-05", -85_000, "TRASPASO A CUENTA DE CASA", Categoria.TRASPASO, par = "par-$mes"),
                Casa.mov(Casa.CONJUNTA, "$mes-05", 85_000, "TRASPASO DE ANA", Categoria.TRASPASO, par = "par-$mes"),
            )
        }
        val conjunta = prever(movs, Vista.CONJUNTA)
        assertTrue(conjunta.cargos.isEmpty() && conjunta.ingresos.isEmpty())
        val entrada = conjunta.otros.single()
        assertEquals(ClasePrevisto.TRASPASO, entrada.clase)
        assertTrue(entrada.entra)
        assertEquals(LocalDate.parse("2026-10-05"), entrada.fecha)
        assertEquals(Dinero(85_000), conjunta.netoOtros)
        assertEquals(Dinero(385_000), conjunta.saldoFinDeMes)

        val ana = prever(movs, Vista.P1)
        assertEquals(Dinero(-85_000), ana.netoOtros)
        assertEquals(Dinero(115_000), ana.saldoFinDeMes)

        assertTrue(conjunta.hayQueContar && ana.hayQueContar)

        // En el total están las dos patas: cada cuenta se mueve, la suma no, y no hay nada que contar.
        val total = prever(movs, Vista.TOTAL)
        assertEquals(2, total.otros.size)
        assertEquals(Dinero.CERO, total.netoOtros)
        assertTrue(total.hayPrevistos)
        assertFalse(total.hayQueContar)
        // Salvo que el traspaso deje en negativo la cuenta de la que sale.
        val justa = prever(movs, Vista.TOTAL, cuentas = listOf(Casa.CONJUNTA, Casa.cuenta("ana", Titular.P1, 50_000)))
        assertTrue(justa.hayQueContar)
        assertEquals(listOf("ana"), justa.enNegativo.map { it.cuentaId })
        assertEquals(total.saldoHoy, total.saldoFinDeMes)
        assertEquals(Dinero(385_000), total.saldos.first { it.cuentaId == "casa" }.finDeMes)
    }

    @Test
    fun laPataDeUnTraspasoQueLlegaSinConceptoSePoneSola() {
        // La entrada en Trade Republic no trae texto ni importe fijo que la delate; la salida, sí.
        val movs = listOf(30_000L, 25_000L, 40_000L, 30_000L).flatMapIndexed { i, c ->
            val mes = meses[i]
            listOf(
                Casa.mov(Casa.CONJUNTA, "$mes-06", -c, "TRANSFERENCIA A BROKER", Categoria.TRASPASO, par = "b-$mes"),
                Casa.mov(Casa.BROKER, "$mes-06", c, "", Categoria.TRASPASO, par = "b-$mes"),
            )
        }
        val total = prever(movs, Vista.TOTAL)
        assertEquals(listOf("casa" to false, "broker" to true).toSet(), total.otros.map { it.cuentaId to it.entra }.toSet())
        assertEquals(Dinero.CERO, total.netoOtros)
        // En la vista de la conjunta solo está su pata.
        assertEquals(listOf("casa"), prever(movs, Vista.CONJUNTA).otros.map { it.cuentaId })
    }

    @Test
    fun sinConceptoSoloFormanSerieLosDelMismoImporteExacto() {
        val fijo = Casa.cadaMes(Casa.BROKER, meses, 6, 25_000, "", Categoria.OTROS_INGRESOS)
        val ingreso = prever(fijo).ingresos.single()
        assertEquals("", ingreso.nombre)
        assertEquals(Dinero(25_000), ingreso.importe)
        assertEquals(LocalDate.parse("2026-10-06"), ingreso.fecha)

        val dispares = listOf(1_250L, 3_100L, 990L, 2_480L, 1_730L).mapIndexed { i, c -> Casa.mov(Casa.BROKER, "2026-0${5 + i}-06", -c, "") }
        assertTrue(prever(dispares).cargos.isEmpty())
    }

    @Test
    fun lasEjecucionesDeUnPlanQueFaltanSalenDeLaCuentaDeTradeRepublicDeSuPersona() {
        // El 3 de octubre de 2026 es sábado: quedan los lunes 5, 12, 19 y 26.
        val plan = Plan("plan-1", Persona.P2, "IE00INVENTADO", Dinero(5_000), 1, LocalDate.parse("2026-01-05"), null, OrigenPlan.MANUAL)
        val p = prever(emptyList(), planes = listOf(plan))
        assertTrue(p.cargos.isEmpty())
        assertEquals(listOf(5, 12, 19, 26), p.otros.map { it.fecha.dayOfMonth })
        assertTrue(p.otros.all { it.clase == ClasePrevisto.INVERSION && it.cuentaId == "broker" && !it.entra })
        assertEquals(Dinero(-20_000), p.netoOtros)
        // 120 € de efectivo no dan para cuatro ejecuciones de 50 €: la tercera lo deja en negativo.
        val broker = p.saldos.first { it.cuentaId == "broker" }
        assertEquals(Dinero(-8_000), broker.finDeMes)
        assertEquals(LocalDate.parse("2026-10-19"), broker.primerDiaEnNegativo)

        // La del lunes ya apuntada (el mismo día o al siguiente) no falta; sin apuntar, sigue pendiente unos días.
        val martes = LocalDate.parse("2026-10-06")
        val hecha = Casa.mov(Casa.BROKER, "2026-10-06", -5_000, "", Categoria.INVERSION)
        assertEquals(listOf(12, 19, 26), prever(listOf(hecha), dia = martes, planes = listOf(plan)).otros.map { it.fecha.dayOfMonth })
        val sinApuntar = prever(emptyList(), dia = martes, planes = listOf(plan)).otros
        assertEquals(listOf(5, 12, 19, 26), sinApuntar.map { it.fecha.dayOfMonth })
        assertTrue(sinApuntar.first().atrasado)

        // Un plan de otra persona, o uno ya terminado, no cuenta; tampoco en una vista sin esa cuenta.
        assertTrue(prever(emptyList(), planes = listOf(plan.copy(persona = Persona.P1))).otros.isEmpty())
        assertTrue(prever(emptyList(), planes = listOf(plan.copy(fin = LocalDate.parse("2026-09-30")))).otros.isEmpty())
        assertTrue(prever(emptyList(), Vista.CONJUNTA, planes = listOf(plan)).otros.isEmpty())
    }

    @Test
    fun unPlanSinDiaFijoCuentaUnaEjecucionPorSemana() {
        val plan = Plan("plan-2", Persona.P2, null, Dinero(2_500), Plan.CUALQUIER_DIA, LocalDate.parse("2026-01-05"), null, OrigenPlan.DETECTADO)
        // Sábado 3: la de esta semana no ha salido (cuenta desde hoy) y quedan las de los lunes 5, 12, 19 y 26.
        assertEquals(listOf(3, 5, 12, 19, 26), prever(emptyList(), planes = listOf(plan)).otros.map { it.fecha.dayOfMonth })
        val deEstaSemana = Casa.mov(Casa.BROKER, "2026-10-01", -2_500, "", Categoria.INVERSION)
        assertEquals(listOf(5, 12, 19, 26), prever(listOf(deEstaSemana), planes = listOf(plan)).otros.map { it.fecha.dayOfMonth })
    }

    @Test
    fun conElMesRecienEmpezadoFaltaTodoIncluidoLoDeHoy() {
        val uno = LocalDate.parse("2026-10-01")
        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 1, -89_000, "RECIBO ALQUILER INVENTADO", Categoria.HOGAR) +
            Casa.cadaMes(Casa.CONJUNTA, meses, 28, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val p = prever(movs, dia = uno)
        assertEquals(listOf(1, 28), p.cargos.map { it.fecha.dayOfMonth })
        assertFalse(p.cargos.first().atrasado)
        assertEquals(YearMonth.of(2026, 10), p.mes)
    }

    @Test
    fun sinHistoricoOSinCuentasEnLaVistaNoHayNadaPrevisto() {
        val dosMeses = Casa.cadaMes(Casa.CONJUNTA, listOf("2026-08", "2026-09"), 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val sinHistorico = prever(dosMeses)
        assertFalse(sinHistorico.hayPrevistos)
        assertFalse(sinHistorico.hayQueContar)
        assertTrue(sinHistorico.series.isEmpty())
        // Los saldos sí están: son los de hoy.
        assertEquals(sinHistorico.saldoHoy, sinHistorico.saldoFinDeMes)

        val movs = Casa.cadaMes(Casa.CONJUNTA, meses, 5, -3_600, "TELEFONO INVENTADO", Categoria.TELEFONO)
        val sinCuentas = prever(movs, Vista.P2, cuentas = listOf(Casa.CONJUNTA, Casa.ANA))
        assertFalse(sinCuentas.hayPrevistos)
        assertTrue(sinCuentas.saldos.isEmpty())
        assertNull(sinCuentas.saldoHoy)
        assertNull(sinCuentas.saldoFinDeMes)
        // Y lo de la cuenta conjunta no se cuela en la vista de una persona.
        assertTrue(prever(movs, Vista.P1).cargos.isEmpty())
        assertEquals(1, prever(movs, Vista.CONJUNTA).cargos.size)
    }

    @Test
    fun unaCuentaSinLeerDesdeHaceDiasCuentaLoQueSeEsperabaDesdeSuSaldo() {
        // El saldo es del 28 de septiembre y hoy es 12 de octubre: el recibo del día 2 no se ha visto, pero ese
        // saldo tampoco lo lleva descontado.
        val vieja = Casa.cuenta("casa", Titular.CONJUNTA, 300_000, fechaSaldo = "2026-09-28")
        val movs = Casa.cadaMes(vieja, meses, 2, -2_785, "SEGURO INVENTADO HOGAR", Categoria.SEGUROS)
        val p = prever(movs, Vista.CONJUNTA, dia = LocalDate.parse("2026-10-12"), cuentas = listOf(vieja))
        val cargo = p.cargos.single()
        assertEquals(LocalDate.parse("2026-10-02"), cargo.fecha)
        assertTrue(cargo.atrasado)
        assertEquals(Dinero(300_000 - 2_785), p.saldoFinDeMes)
    }

    @Test
    fun elDiaEsperadoEsElHabitualEnElMesQueToca() {
        fun f(texto: String) = LocalDate.parse(texto)
        assertEquals(f("2026-10-09"), ProximosCargos.esperado(f("2026-09-09"), 1, 9))
        // Uno que suele llegar el 30 y se retrasó al 2 no mueve el siguiente a noviembre.
        assertEquals(f("2026-10-30"), ProximosCargos.esperado(f("2026-10-02"), 1, 30))
        // Uno del día 1 que se adelantó al 30 no se espera otra vez al día siguiente.
        assertEquals(f("2026-11-01"), ProximosCargos.esperado(f("2026-09-30"), 1, 1))
        // Un día 31 cae en el último día de los meses más cortos.
        assertEquals(f("2027-02-28"), ProximosCargos.esperado(f("2027-01-31"), 1, 31))
        assertEquals(f("2026-10-19"), ProximosCargos.esperado(f("2026-07-21"), 3, 19))
    }

    @Test
    fun unaSerieEsNuevaSoloSiAntesNoHabiaNadaDeEseComercio() {
        // De la cuenta de Ana hay movimientos desde junio: si el canal se hubiera cobrado antes de agosto, se vería.
        val desdeJunio = Casa.mov(Casa.ANA, "2026-06-28", 224_000, "NOMINA EMPRESA INVENTADA SL", Categoria.NOMINA)
        val nueva = Casa.cadaMes(Casa.ANA, listOf("2026-08", "2026-09", "2026-10"), 2, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        assertTrue(prever(nueva + desdeJunio).series.single().nueva)
        // Sin datos de antes de la serie no se puede decir que sea nueva: puede que el banco no diera más.
        assertFalse(prever(nueva).series.single().nueva)
        assertFalse(prever(nueva + desdeJunio.copy(fecha = LocalDate.parse("2026-07-15"))).series.single().nueva)
        // Con cuatro cobros ya no es noticia.
        val vieja = Casa.cadaMes(Casa.ANA, meses + "2026-10", 2, -899, "CANAL INVENTADO PLUS", Categoria.SUSCRIPCIONES)
        assertFalse(prever(vieja).series.single().nueva)
        // Un cambio de precio hace una serie de tres cobros, pero el comercio ya estaba.
        val subida = Casa.cadaMes(Casa.ANA, listOf("2026-04", "2026-05", "2026-06", "2026-07"), 2, -599, "CANAL INVENTADO PLUS") + nueva
        assertTrue(prever(subida).series.none { it.nueva })
    }

    @Test
    fun medianaDeImportes() {
        assertEquals(Dinero(7_200), ProximosCargos.mediana(listOf(Dinero(8_000), Dinero(5_400), Dinero(7_200))))
        assertEquals(Dinero(6_301), ProximosCargos.mediana(listOf(Dinero(7_201), Dinero(5_400))))
        assertEquals(Dinero(100), ProximosCargos.mediana(listOf(Dinero(100))))
    }

    @Test
    fun elConceptoSeLeeSinReferenciasNiMayusculasDeBanco() {
        assertEquals("Mercadona Avda. Goya", Concepto.legible("COMPRA TARJ. 1234 MERCADONA AVDA. GOYA"))
        assertEquals("Nomina Talleres del Ebro", Concepto.legible("NOMINA TALLERES DEL EBRO SL"))
        assertEquals("Canalinventado.com", Concepto.legible("CANALINVENTADO.COM 0915"))
        assertEquals("Alquiler Vivienda", Concepto.legible("  RECIBO   ALQUILER VIVIENDA "))
        assertEquals("Repsol E.S. Via Hispanidad", Concepto.legible("REPSOL E.S. VIA HISPANIDAD"))
        assertEquals("Digi", Concepto.legible("DIGI SPAIN TELECOM"))
        assertEquals("Talleres Inventados", Concepto.legible("RECIBO TALLERES INVENTADOS S L"))
        // Lo que ponen una notificación o el CSV de Trade Republic: de un pago con tarjeta, el comercio.
        assertEquals("Netflix", Concepto.legible("Pago con tarjeta · NETFLIX.COM"))
        assertEquals("Gimnasio Inventado", Concepto.legible("Pago con tarjeta · GIMNASIO INVENTADO 12"))
        assertEquals("Transferencia enviada · Marta Inventada", Concepto.legible("Transferencia enviada · Marta Inventada"))
        assertEquals("Transferencia de Luis Gastos de Casa", Concepto.legible("TRANSFERENCIA DE LUIS GASTOS DE CASA"))
        // Lo que ya viene bien escrito no se toca, y una palabra de arranque sola se queda.
        assertEquals("Musica Inventada AB", Concepto.legible("Musica Inventada AB"))
        assertEquals("Recibo", Concepto.legible("RECIBO"))
        assertEquals("DGT Tasas", Concepto.legible("DGT TASAS 2026"))
        assertEquals("", Concepto.legible("  1234 "))
    }
}
