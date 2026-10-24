package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.banco.EntradasYSalidas
import es.carteraconjunta.core.categorias.Categorizador
import es.carteraconjunta.core.categorias.Devoluciones
import es.carteraconjunta.core.categorias.ReglasIniciales
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.colchon.Colchones
import es.carteraconjunta.core.inversiones.ComprasAutomaticas
import es.carteraconjunta.core.inversiones.HistoricoPrecios
import es.carteraconjunta.core.inversiones.Mercado
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.inversiones.Tir
import es.carteraconjunta.core.inversiones.Valoracion
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.ReglaCategoria
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.pareja.Periodo
import es.carteraconjunta.core.pareja.ResumenConjunta
import es.carteraconjunta.core.patrimonio.DatosPatrimonio
import es.carteraconjunta.core.patrimonio.Patrimonio
import es.carteraconjunta.core.presupuestos.DiaADia
import es.carteraconjunta.core.presupuestos.Presupuesto
import es.carteraconjunta.core.presupuestos.Presupuestos
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/**
 * Un mes como el de una pareja de verdad (Ana y Luis, inventados), con lo que la app hace sola: la Ibercaja conjunta con
 * las nóminas, una «Transferencia Interna» de 1.000 € a cada Trade Republic y otra de 400 € a la hipoteca (fuera de la
 * app, con una palabra clave vuestra que lleva ese texto a vivienda), recibos, Bizum que salen y que entran (más de lo que
 * salió) y la devolución de una compra del mes anterior; en Trade Republic, dos planes de 30 € de los viernes que se
 * ejecutan a la vez (unos con el concepto de la notificación, otros sin texto y uno apuntado el lunes), pagos con tarjeta
 * con su notificación (uno de 30 € el lunes siguiente al plan), una devolución del mismo mes, una venta de valores y
 * dinero que llega de una cuenta que no está en la app el mismo día que sale el de la hipoteca. Cada cifra se calcula a
 * mano y se comprueba en todas las pantallas y vistas: Inicio y Movimientos, de dónde sale cada cifra, el análisis, el
 * resumen del año, el buscador, los presupuestos, el gasto del día a día, el colchón, la cuenta conjunta, el extracto de
 * cada cuenta, la cartera y el patrimonio.
 *
 * Con las mejoras de octubre, el mismo mes con un regalo a una cuenta de fuera que la palabra vuestra llevaría a vivienda
 * (reglas por cuenta), compras supuestas, «Es un Bizum», un redondeo y un Saveback: las cifras siguen cuadrando.
 */
class MesDeLaParejaTest {

    private fun cuenta(id: String, titular: Titular, banco: String, iban: String, saldo: Long) = Cuenta(
        id, banco, "ES", "Cuenta $id", iban, "EUR", titular, Persona.P1, null, Dinero(saldo), HOY, null,
        EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private val conjunta = cuenta("ibercaja", Titular.CONJUNTA, "Ibercaja Banco", "1111", 1_250_000)
    private val trAna = cuenta("tr-ana", Titular.P1, "Trade Republic", "2222", 310_000)
    private val trLuis = cuenta("tr-luis", Titular.P2, "Trade Republic", "3333", 190_000)
    private val cuentas = listOf(conjunta, trAna, trLuis)

    // La cuenta de la hipoteca no está en la app: Ibercaja da su IBAN (inventado) como cuenta de destino.
    private val hipoteca = "ES00 2085 0000 0000 0000 9999"
    private val aTrAna = "DE00 1001 0000 0000 0000 2222"
    private val aTrLuis = "DE00 1001 0000 0000 0000 3333"

    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "iShares Core S&P 500 UCITS ETF USD (Acc)", Indice.SP500, BigDecimal("0.07"))
    private val world = Fondo("IE00B4L5Y983", "EUNL", "iShares Core MSCI World UCITS ETF USD (Acc)", Indice.WORLD, BigDecimal("0.20"))
    private val fondos = listOf(sp500, world)

    private val inicioPlanes = LocalDate.parse("2026-06-01")
    private val planes = listOf(
        Plan("ana-sp500", Persona.P1, sp500.isin, Dinero(3_000), 5, inicioPlanes, null, OrigenPlan.MANUAL),
        Plan("ana-world", Persona.P1, world.isin, Dinero(3_000), 5, inicioPlanes, null, OrigenPlan.MANUAL),
        Plan("luis-world", Persona.P2, world.isin, Dinero(5_000), 1, inicioPlanes, null, OrigenPlan.MANUAL),
    )

    /** Lo que tenía Ana el 1 de julio, antes del primer movimiento leído. Luis no apuntó nada: cuentan todas sus compras. */
    private val partida = listOf(
        Participaciones(Persona.P1, sp500.isin, BigDecimal("3"), BigDecimal("500"), LocalDate.parse("2026-07-01"), OrigenParticipaciones.MANUAL),
        Participaciones(Persona.P1, world.isin, BigDecimal("10"), BigDecimal("90"), LocalDate.parse("2026-07-01"), OrigenParticipaciones.MANUAL),
    )

    /** Cierres de Xetra de cada día laborable: 600 € el S&P 500 y 100 € el MSCI World. */
    private val precios = HistoricoPrecios(
        generateSequence(LocalDate.parse("2026-06-01")) { it.plusDays(1) }.takeWhile { !it.isAfter(HOY) }
            .filter { it.dayOfWeek.value <= 5 }
            .flatMap { dia -> listOf(Precio(sp500.isin, dia, BigDecimal("600"), FuentePrecio.EODHD), Precio(world.isin, dia, BigDecimal("100"), FuentePrecio.EODHD)) }
            .toList(),
    )

    /** Ibercaja llama «Transferencia Interna» a todo: la palabra que la lleva a vivienda es vuestra. */
    private val reglas = ReglasIniciales.reglas +
        ReglaCategoria("vuestra-interna", "transferencia interna", Categoria.VIVIENDA, ReglasIniciales.prioridadDe(Categoria.VIVIENDA))

    private var n = 0
    private fun mov(c: Cuenta, fecha: String, centimos: Long, texto: String = "", otra: String? = null) = Movimiento(
        c.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, null, OrigenMovimiento.BANCO, null, null, null,
        cuentaOtraParte = otra,
    )

    /** Las dos ejecuciones de los planes de Ana de un viernes, apuntadas el día [apunte]. */
    private fun planesAna(apunte: String, conConcepto: Boolean = false) = listOf(
        mov(trAna, apunte, -3_000, if (conConcepto) "Plan de inversión · IE00B4L5Y983 iShares Core MSCI World UCITS ETF, 0,3 participaciones a 100 €" else ""),
        mov(trAna, apunte, -3_000, if (conConcepto) "Plan de inversión · IE00B5BMR087 iShares Core S&P 500 UCITS ETF, 0,05 participaciones a 600 €" else ""),
    )

    private val crudos: List<Movimiento> = buildList {
        // Julio: el banco da los movimientos desde el día 20 (90 días antes de conectar): julio no es un mes completo.
        add(mov(conjunta, "2026-07-20", -5_000, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        addAll(planesAna("2026-07-24"))
        add(mov(trLuis, "2026-07-27", -5_000))
        // Agosto.
        add(mov(conjunta, "2026-08-03", 210_000, "ABONO NOMINA EMPRESA INVENTADA SL"))
        add(mov(conjunta, "2026-08-03", 185_000, "ABONO NOMINA OTRA EMPRESA INVENTADA SA"))
        add(mov(conjunta, "2026-08-03", -100_000, "Transferencia Interna", otra = aTrAna))
        add(mov(conjunta, "2026-08-03", -100_000, "Transferencia Interna", otra = aTrLuis))
        add(mov(trAna, "2026-08-03", 100_000))
        add(mov(trLuis, "2026-08-04", 100_000))
        add(mov(conjunta, "2026-08-05", -40_000, "Transferencia Interna", otra = hipoteca))
        add(mov(conjunta, "2026-08-10", -12_000, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        add(mov(conjunta, "2026-08-20", -5_995, "COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"))
        for (viernes in listOf("2026-08-07", "2026-08-14", "2026-08-21", "2026-08-28")) addAll(planesAna(viernes))
        for (lunes in listOf("2026-08-03", "2026-08-10", "2026-08-17", "2026-08-24", "2026-08-31")) add(mov(trLuis, lunes, -5_000))
        // Septiembre, el mes que se mira.
        add(mov(conjunta, "2026-09-01", 210_000, "ABONO NOMINA EMPRESA INVENTADA SL"))
        add(mov(conjunta, "2026-09-01", 185_000, "ABONO NOMINA OTRA EMPRESA INVENTADA SA"))
        add(mov(conjunta, "2026-09-02", -100_000, "Transferencia Interna", otra = aTrAna))
        add(mov(conjunta, "2026-09-02", -100_000, "Transferencia Interna", otra = aTrLuis))
        add(mov(trAna, "2026-09-02", 100_000))
        add(mov(trLuis, "2026-09-03", 100_000))
        add(mov(conjunta, "2026-09-04", -40_000, "Transferencia Interna", otra = hipoteca))
        // Luis se pasa 400 € desde una cuenta suya que no está en la app: es un ingreso, y no la otra pata de la hipoteca.
        add(mov(trLuis, "2026-09-04", 40_000))
        add(mov(conjunta, "2026-09-07", -8_745, "COMPRA TARJ. 5402XXXXXXXX1234 MERCADONA ZARAGOZA"))
        add(mov(conjunta, "2026-09-09", -6_420, "RECIBO IBERDROLA CLIENTES SAU"))
        add(mov(conjunta, "2026-09-12", -3_000, "BIZUM ENVIADO A PEDRO CENA"))
        add(mov(conjunta, "2026-09-13", 4_500, "BIZUM RECIBIDO DE PEDRO CENA"))
        add(mov(conjunta, "2026-09-15", 5_995, "DEVOLUCION COMPRA TARJ. 5402XXXXXXXX1234 ZARA ZARAGOZA"))
        add(mov(conjunta, "2026-09-18", -4_590, "RECIBO MOVISTAR"))
        add(mov(conjunta, "2026-09-20", 2_500, "BIZUM RECIBIDO DE MARTA LOTERIA"))
        addAll(planesAna("2026-09-04", conConcepto = true))
        addAll(planesAna("2026-09-11"))
        addAll(planesAna("2026-09-21"))
        addAll(planesAna("2026-09-25"))
        add(mov(trAna, "2026-09-03", -4_995, "Pago con tarjeta · ZALANDO"))
        add(mov(trAna, "2026-09-08", -2_340, "Pago con tarjeta · MERCADONA"))
        add(mov(trAna, "2026-09-10", -1_250, "Pago con tarjeta · BAR LA ESQUINA"))
        add(mov(trAna, "2026-09-14", -3_000, "Pago con tarjeta · CINES YELMO"))
        add(mov(trAna, "2026-09-16", 109_900, "Venta de valores · IE00B5BMR087 iShares Core S&P 500 UCITS ETF, 2 participaciones a 550 €"))
        add(mov(trAna, "2026-09-17", 4_995, "Devolución · ZALANDO"))
        for (lunes in listOf("2026-09-07", "2026-09-14", "2026-09-21", "2026-09-28")) add(mov(trLuis, lunes, -5_000))
        add(mov(trLuis, "2026-09-11", -1_500, "Pago con tarjeta · MCDONALDS"))
        // Un pago con tarjeta sin notificación: sin texto y de otro importe, es un gasto aunque caiga cerca del plan.
        add(mov(trLuis, "2026-09-24", -6_000))
    }

    private val movs = Categorizador.aplicar(crudos, cuentas, planes, reglas)
    private val septiembre = YearMonth.of(2026, 9)

    private fun de(c: Cuenta, fecha: String, centimos: Long) =
        movs.filter { it.cuentaId == c.id && it.fecha == LocalDate.parse(fecha) && it.importe.centimos == centimos }

    @Test
    fun cadaMovimientoVaDondeToca() {
        // Las transferencias a cada Trade Republic son traspasos, emparejadas con la entrada de su cuenta.
        for (fecha in listOf("2026-08-03", "2026-09-02")) {
            val salidas = de(conjunta, fecha, -100_000)
            assertTrue(salidas.all { it.categoria == Categoria.TRASPASO })
            val aAna = salidas.single { it.cuentaOtraParte == aTrAna }
            assertEquals(aAna.parId, movs.single { it.cuentaId == trAna.id && it.importe.centimos == 100_000L && YearMonth.from(it.fecha) == YearMonth.from(aAna.fecha) }.parId)
        }
        // La de la hipoteca, a vivienda por vuestra palabra; los 400 € que entran en Trade Republic, otros ingresos.
        assertTrue(de(conjunta, "2026-09-04", -40_000).single().categoria == Categoria.VIVIENDA)
        assertEquals(Categoria.OTROS_INGRESOS, de(trLuis, "2026-09-04", 40_000).single().categoria)
        // Bizum: todo a Bizum; los que entran son devoluciones.
        assertTrue(movs.filter { it.descripcion.startsWith("BIZUM") }.all { it.categoria == Categoria.BIZUM })
        assertTrue(movs.filter { it.descripcion.startsWith("BIZUM RECIBIDO") }.all(Devoluciones::esDevolucion))
        // La devolución de Zara devuelve la compra de agosto; la de Zalando, la de septiembre.
        assertEquals(Categoria.ROPA, de(conjunta, "2026-09-15", 5_995).single().categoria)
        assertEquals(Categoria.ROPA, de(trAna, "2026-09-17", 4_995).single().categoria)
        // Las ocho ejecuciones de septiembre de Ana y las cuatro de Luis son inversión; el cine de 30 € y el pago sin texto
        // de 60 €, no.
        assertEquals(8, movs.count { it.cuentaId == trAna.id && YearMonth.from(it.fecha) == septiembre && it.importe.centimos == -3_000L && it.categoria == Categoria.INVERSION })
        assertEquals(Categoria.OCIO, de(trAna, "2026-09-14", -3_000).single().categoria)
        assertEquals(4, movs.count { it.cuentaId == trLuis.id && YearMonth.from(it.fecha) == septiembre && it.importe.centimos == -5_000L && it.categoria == Categoria.INVERSION })
        assertEquals(Categoria.OTROS_GASTOS, de(trLuis, "2026-09-24", -6_000).single().categoria)
        // La venta vuelve de la cartera.
        assertEquals(Categoria.INVERSION, de(trAna, "2026-09-16", 109_900).single().categoria)
    }

    @Test
    fun lasCifrasDeSeptiembreEnCadaVista() {
        val conj = Totales.delMes(movs, cuentas, Vista.CONJUNTA, septiembre)
        // Nóminas 3.950 € y los 59,95 € de Zara devueltos sin compra de ropa en el mes.
        assertEquals(Dinero(395_000 + 5_995), conj.ingresos)
        assertEquals(Dinero(5_995), conj.ingresosPorCategoria[Categoria.ROPA])
        // Hipoteca 400 + súper 87,45 + luz 64,20 + teléfono 45,90 = 597,55; el Bizum (30 € que salen y 70 € que entran) deja
        // Bizum a cero y los 40 € que sobran restan del total.
        assertEquals(Dinero(59_755), conj.gastosDeCategorias)
        assertEquals(Dinero(4_000), conj.bizumSinGasto)
        assertEquals(Dinero(55_755), conj.gastos)
        assertNull(conj.gastosPorCategoria[Categoria.BIZUM])
        assertEquals(Dinero.CERO, conj.invertido)

        val ana = Totales.delMes(movs, cuentas, Vista.P1, septiembre)
        // Súper 23,40 + bar 12,50 + cine 30; Zalando devuelto. La venta no es un ingreso.
        assertEquals(Dinero(6_590), ana.gastos)
        assertEquals(Dinero.CERO, ana.ingresos)
        assertEquals(Dinero(24_000), ana.invertido)

        val luis = Totales.delMes(movs, cuentas, Vista.P2, septiembre)
        assertEquals(Dinero(7_500), luis.gastos)
        assertEquals(Dinero(40_000), luis.ingresos)
        assertEquals(Dinero(20_000), luis.invertido)

        val total = Totales.delMes(movs, cuentas, Vista.TOTAL, septiembre)
        assertEquals(conj.gastos + ana.gastos + luis.gastos, total.gastos)
        assertEquals(Dinero(69_845), total.gastos)
        assertEquals(Dinero(395_000 + 5_995 + 40_000), total.ingresos)
        assertEquals(Dinero(5_995), total.ingresosPorCategoria[Categoria.ROPA])
        assertNull(total.gastosPorCategoria[Categoria.ROPA])
        assertEquals(Dinero(44_000), total.invertido)
        assertEquals(Dinero(395_000 + 5_995 + 40_000 - 69_845), total.ahorro)

        // De dónde sale cada cifra: la venta va aparte, en lo que vuelve de la cartera, y los traspasos, en lo que no cuenta.
        val d = Desglose.delMes(movs, cuentas, Vista.TOTAL, septiembre)
        assertEquals(Dinero(109_900), d.vuelto)
        assertEquals(Dinero(200_000), d.traspasosEntran)
        assertEquals(Dinero(200_000), d.traspasosSalen)
        assertEquals(Dinero(5_995), d.devueltoComoIngreso)
        assertEquals(listOf(trAna.id to Dinero(24_000), trLuis.id to Dinero(20_000)), d.invertidoPorCuenta().map { it.clave to it.importe })
    }

    @Test
    fun todasLasPantallasDanLoMismo() {
        val hoy = HOY
        for (vista in Vista.entries) {
            val donde = "$vista"
            val t = Totales.delMes(movs, cuentas, vista, septiembre)
            val d = Desglose.delMes(movs, cuentas, vista, septiembre)
            assertEquals(donde, t, d.totales)
            assertEquals(donde, t.gastos, d.gastosSinDevoluciones - d.devueltoDeGastos)
            assertEquals(donde, t.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)
            assertEquals(donde, t.invertido, d.invertidoPorCuenta().map { it.importe }.suma())

            val a = Analisis.calcular(movs, cuentas, vista, septiembre, hoy)
            assertEquals(donde, t, a.resumen.totales)
            // Julio empieza el día 20: la media es la de agosto solo.
            assertEquals(donde, 1, a.resumen.mesesMedia)
            assertEquals(donde, Totales.delMes(movs, cuentas, vista, YearMonth.of(2026, 8)).gastos, a.resumen.mediaGastos)
            assertEquals(donde, t.gastos, a.acumulado.actual.last())
            assertEquals(donde, t.gastos, a.acumulado.proyeccion!!.estimada)

            val ano = ResumenAnual.calcular(movs, cuentas, vista, 2026, hoy)
            assertEquals(donde, t, ano.meses[8])
            assertEquals(donde, listOf(YearMonth.of(2026, 8), septiembre), ResumenAnual.mesesContados(2026, YearMonth.from(hoy), Analisis.primerMes(Totales.deLaVista(movs, cuentas, vista))))

            val buscado = Totales.sumar(Totales.deLaVista(movs, cuentas, vista).filter { YearMonth.from(it.fecha) == septiembre })
            assertEquals(donde, listOf(t.ingresos, t.gastos, t.invertido), listOf(buscado.ingresos, buscado.gastos, buscado.invertido))

            assertEquals(donde, t.gastos, Colchones.mesDeGasto(movs, cuentas, vista, septiembre, emptySet()).gastos)
            assertEquals(donde, listOf(YearMonth.of(2026, 8), septiembre), Colchones.mesesQueCuentan(movs, cuentas, vista, hoy))
            assertEquals(donde, t.gastos, DiaADia.calcular(movs, cuentas, vista, septiembre, hoy, emptyList(), emptySet(), emptyList()).gastado)
            val limites = listOf(Presupuesto("total", vista, null, Dinero(100_000), YearMonth.of(2026, 1)))
            assertEquals(donde, t.gastos, Presupuestos.progreso(limites, a.resumen, vista, hoy).single().gastado)
        }
    }

    @Test
    fun unaCuentaConectadaDespuesNoDejaContarLosMesesDeAntesEnSusVistas() {
        // Luis conecta el 15 de septiembre otra cuenta suya: en su vista y en el total, agosto y septiembre ya no están
        // completos (les falta lo de esa cuenta) y no hay meses previos con los que comparar; en la conjunta, sí.
        val ahorro = cuenta("ahorro-luis", Titular.P2, "Banco Inventado", "4444", 50_000)
        val conAhorro = cuentas + ahorro
        val todos = movs + mov(ahorro, "2026-09-15", -2_000, "COMPRA TARJ. 5402XXXXXXXX9999 MERCADONA ZARAGOZA")
        val primeras = todos.groupBy { it.cuentaId }.mapValues { (_, l) -> l.minOf { it.fecha } }
        for (vista in listOf(Vista.P2, Vista.TOTAL)) {
            assertEquals("$vista", YearMonth.of(2026, 10), Analisis.primerMes(todos, conAhorro, vista, primeras))
            assertEquals("$vista", 0, Analisis.calcular(todos, conAhorro, vista, septiembre, HOY, primeras).resumen.mesesMedia)
            assertTrue("$vista", Colchones.mesesQueCuentan(todos, conAhorro, vista, HOY, primeras).isEmpty())
        }
        assertEquals(YearMonth.of(2026, 8), Analisis.primerMes(todos, conAhorro, Vista.CONJUNTA, primeras))
        assertEquals(listOf(YearMonth.of(2026, 8), septiembre), Colchones.mesesQueCuentan(todos, conAhorro, Vista.CONJUNTA, HOY, primeras))
    }

    @Test
    fun laCuentaConjuntaYElExtractoSonLoDelBanco() {
        // La cuenta conjunta en bruto: todo lo que entra y todo lo que sale, también los traspasos.
        val delMes = movs.filter { it.cuentaId == conjunta.id && YearMonth.from(it.fecha) == septiembre }
        val extracto = EntradasYSalidas.delMes(delMes, septiembre)
        assertEquals(Dinero(395_000 + 4_500 + 5_995 + 2_500), extracto.entradas)
        assertEquals(Dinero(200_000 + 40_000 + 8_745 + 6_420 + 3_000 + 4_590), extracto.salidas)
        val conjuntaDelMes = ResumenConjunta.calcular(movs, cuentas, septiembre).de(Periodo.ESTE_MES)
        assertEquals(extracto.entradas, conjuntaDelMes.entra)
        assertEquals(extracto.salidas, conjuntaDelMes.sale)
    }

    @Test
    fun laCarteraYElPatrimonio() {
        val compras = Persona.entries.flatMap { ComprasAutomaticas.deducir(it, cuentas, movs, partida, planes, precios, fondos = fondos) }
        val deAna = compras.filter { it.persona == Persona.P1 }
        // 2 ejecuciones el 24 de julio y 16 en agosto y septiembre; y la venta, en negativo.
        assertEquals(19, deAna.size)
        val venta = deAna.single { it.importe.esNegativo }
        assertEquals(sp500.isin, venta.isin)
        assertEquals(BigDecimal("-2.000000"), venta.participaciones)
        assertEquals(Dinero(-109_900), venta.importe)
        // El apunte del lunes 21 es la ejecución del viernes 18: la compra es de ese viernes.
        assertTrue(deAna.filter { it.importe.centimos == 3_000L && it.fecha == LocalDate.parse("2026-09-18") }.size == 2)
        assertEquals(9, deAna.count { it.isin == sp500.isin && it.importe.centimos == 3_000L })
        assertEquals(9, deAna.count { it.isin == world.isin && it.importe.centimos == 3_000L })
        assertEquals(10, compras.count { it.persona == Persona.P2 && it.isin == world.isin })

        val v = Valoracion.valorar(HOY, partida, compras, precios)
        // Ana: S&P 500, 3 + 9 × 0,05 − 2 = 1,45 a 600 €; World, 10 + 9 × 0,3 = 12,7 a 100 €. Luis: 10 × 0,5 = 5 a 100 €.
        assertEquals(Dinero(87_000 + 127_000), v.p1.valor)
        // La venta del 16 se lleva el coste medio de sus 2 participaciones, no los 1.099 € que entraron: antes había 3 +
        // 7 × 0,05 = 3,35 que costaron 1.500 + 7 × 30 = 1.710 €, así que salen 1.710 × 2 / 3,35 = 1.020,90 €, y lo ganado
        // al vender son 1.099 − 1.020,90 = 78,10 €.
        assertEquals(Dinero(150_000 + 27_000 - 102_090 + 90_000 + 27_000), v.p1.invertido)
        assertEquals(Dinero(7_810), v.p1.realizada)
        assertEquals(Dinero(7_810), v.vista(Vista.TOTAL).realizada)
        assertEquals(Dinero(50_000), v.p2.valor)
        assertEquals(Dinero(50_000), v.p2.invertido)

        val patrimonio = Patrimonio.calcular(DatosPatrimonio(cuentas, movs, emptyMap(), partida, compras, emptyList(), precios), HOY)
        for (vista in Vista.entries) {
            assertEquals("$vista", Totales.patrimonio(cuentas, vista, v.vista(vista).valor), patrimonio.getValue(vista).hoy.total)
        }
        assertEquals(Dinero(1_250_000 + 310_000 + 190_000 + 214_000 + 50_000), patrimonio.getValue(Vista.TOTAL).hoy.total)
    }

    // ---- Las mejoras de octubre, sobre el mismo mes ----

    /** La cuenta de la hermana de Luis (inventada), que tampoco está en la app. */
    private val hermana = "ES00 0049 0000 0000 0000 7777"

    /**
     * Lo que añaden las mejoras: una «Transferencia Interna» de 150 € a la cuenta de la hermana de Luis (un regalo, que la
     * palabra vuestra llevaría a vivienda), dos pagos con tarjeta en un comercio que nada reconoce (compras supuestas) y un
     * redondeo del pago del súper de Ana. La salida de 60 € sin texto de Luis ya estaba.
     */
    private val extra: List<Movimiento> = listOf(
        mov(conjunta, "2026-09-22", -15_000, "Transferencia Interna", otra = hermana),
        mov(conjunta, "2026-09-05", -2_350, "COMPRA TARJ. 5402XXXXXXXX1234 BERNAL Y FILLOS ZARAGOZA"),
        mov(conjunta, "2026-09-19", -1_890, "COMPRA TARJ. 5402XXXXXXXX1234 BERNAL Y FILLOS ZARAGOZA"),
        mov(trAna, "2026-09-08", -60, "Redondeo del plan de inversión"),
    )

    /** Las reglas por cuenta: la hipoteca a vivienda y lo que va a la hermana, a regalos (aprendidas de un cambio a mano). */
    private val porCuenta = listOf(
        ReglaCategoria("cuenta-hipoteca", Categorizador.palabraDeCuenta(hipoteca)!!, Categoria.VIVIENDA, ReglasIniciales.prioridadDe(Categoria.VIVIENDA)),
        ReglaCategoria("cuenta-hermana", Categorizador.palabraDeCuenta(hermana)!!, Categoria.REGALOS, ReglasIniciales.prioridadDe(Categoria.REGALOS)),
    )

    private val conMejoras = Categorizador.aplicar(crudos + extra, cuentas, planes, reglas + porCuenta)

    private fun en(lista: List<Movimiento>, c: Cuenta, fecha: String, centimos: Long) =
        lista.single { it.cuentaId == c.id && it.fecha == LocalDate.parse(fecha) && it.importe.centimos == centimos }

    @Test
    fun lasReglasPorCuentaGananALaPalabraQueEncajaConCualquierTransferencia() {
        // «transferencia interna» es vuestra y no nombra a nadie: la app la avisa. Las reglas por cuenta, no.
        val vuestra = reglas.single { it.id == "vuestra-interna" }
        assertTrue(Categorizador.encajaConCualquierTransferencia(vuestra))
        assertTrue(porCuenta.none(Categorizador::encajaConCualquierTransferencia))
        // Sin la regla por cuenta, el regalo de 150 € iría a vivienda con la hipoteca: es lo que la app avisa.
        val sinPorCuenta = Categorizador.aplicar(crudos + extra, cuentas, planes, reglas)
        assertEquals(Categoria.VIVIENDA, en(sinPorCuenta, conjunta, "2026-09-22", -15_000).categoria)
        // Con ellas, cada transferencia va por su cuenta de destino, también sin la palabra vuestra.
        for (lista in listOf(conMejoras, Categorizador.aplicar(crudos + extra, cuentas, planes, ReglasIniciales.reglas + porCuenta))) {
            assertEquals(Categoria.VIVIENDA, en(lista, conjunta, "2026-09-04", -40_000).categoria)
            assertEquals(Categoria.REGALOS, en(lista, conjunta, "2026-09-22", -15_000).categoria)
            // Lo que va a cada Trade Republic sigue siendo un traspaso: la regla 2 va antes que cualquier palabra.
            assertTrue(lista.filter { it.cuentaId == conjunta.id && it.importe.centimos == -100_000L }.all { it.categoria == Categoria.TRASPASO })
            // Los 400 € que entran en Trade Republic de Luis el día de la hipoteca no vienen de esa cuenta.
            assertEquals(Categoria.OTROS_INGRESOS, en(lista, trLuis, "2026-09-04", 40_000).categoria)
        }
    }

    @Test
    fun porRevisarConLasMejorasYLasCifrasQueNoCambian() {
        val revision = PorRevisar.revision(conMejoras, cuentas, Vista.TOTAL, HOY)
        // La salida de 60 € sin texto de Luis, para «Es un Bizum»; el redondeo de Ana dice lo que es y no sale.
        assertEquals(listOf(en(conMejoras, trLuis, "2026-09-24", -6_000)), revision.sinConcepto)
        // Los dos pagos de un comercio que nada reconoce, en compras supuestas: un grupo con los dos.
        val supuesto = revision.supuestos.single()
        assertEquals(2, supuesto.cantidad)
        assertEquals(Dinero(2_350 + 1_890), supuesto.total)
        assertTrue(supuesto.palabra.isNotEmpty())
        assertEquals(revision.grupos.sumOf { it.cantidad } + 1 + 2, revision.cantidad)
        // En la vista de Ana no hay nada: ni el redondeo ni sus pagos con notificación.
        assertTrue(PorRevisar.revision(conMejoras, cuentas, Vista.P1, HOY).let { it.sinConcepto.isEmpty() && it.supuestos.isEmpty() })

        val antes = Vista.entries.associateWith { Totales.delMes(conMejoras, cuentas, it, septiembre) }
        // «Es un Bizum»: la salida pasa a mano a Bizum. Ningún total cambia: sale de otros gastos y entra en Bizum, y en el
        // total el Bizum recibido de la conjunta que sobraba (40 €) la cubre en parte (Bizum se queda en 20 €).
        val bizum = conMejoras.map {
            if (it.cuentaId == trLuis.id && it.fecha == LocalDate.parse("2026-09-24")) {
                it.copy(categoria = Categoria.BIZUM, origenCategoria = OrigenCategoria.MANUAL)
            } else {
                it
            }
        }
        val recalculados = Categorizador.aplicar(bizum, cuentas, planes, reglas + porCuenta)
        assertTrue(PorRevisar.revision(recalculados, cuentas, Vista.TOTAL, HOY).sinConcepto.isEmpty())
        val total = Totales.delMes(recalculados, cuentas, Vista.TOTAL, septiembre)
        assertEquals(Dinero(2_000), total.gastosPorCategoria[Categoria.BIZUM])
        assertEquals(Dinero.CERO, total.bizumSinGasto)
        assertEquals(Dinero(6_000), Totales.delMes(recalculados, cuentas, Vista.P2, septiembre).gastosPorCategoria[Categoria.BIZUM])
        for (vista in Vista.entries) {
            val a = antes.getValue(vista)
            val t = Totales.delMes(recalculados, cuentas, vista, septiembre)
            assertEquals("$vista", listOf(a.ingresos, a.gastos, a.invertido), listOf(t.ingresos, t.gastos, t.invertido))
        }
        // Y las tres vistas suman el total también con el Bizum de Trade Republic.
        val porVistas = listOf(Vista.CONJUNTA, Vista.P1, Vista.P2).map { Totales.delMes(recalculados, cuentas, it, septiembre).gastos }.suma()
        assertEquals(total.gastos, porVistas)

        // Elegir la categoría de las compras supuestas crea su palabra: salen de «Por revisar» y pasan de compras a hogar
        // sin que cambie el gasto del mes.
        assertEquals(Dinero(4_240), antes.getValue(Vista.CONJUNTA).gastosPorCategoria[Categoria.COMPRAS])
        val regla = ReglaCategoria("vuestra-bernal", supuesto.palabra, Categoria.HOGAR, ReglasIniciales.prioridadDe(Categoria.HOGAR))
        val conRegla = Categorizador.aplicar(crudos + extra, cuentas, planes, reglas + porCuenta + regla)
        assertTrue(PorRevisar.revision(conRegla, cuentas, Vista.TOTAL, HOY).supuestos.isEmpty())
        val conj = Totales.delMes(conRegla, cuentas, Vista.CONJUNTA, septiembre)
        assertEquals(Dinero(4_240), conj.gastosPorCategoria[Categoria.HOGAR])
        assertNull(conj.gastosPorCategoria[Categoria.COMPRAS])
        assertEquals(antes.getValue(Vista.CONJUNTA).gastos, conj.gastos)
    }

    @Test
    fun lasCifrasDelMesConLasMejoras() {
        // Conjunta: lo de antes, más el regalo de 150 € y los 42,40 € del comercio sin reconocer.
        val conj = Totales.delMes(conMejoras, cuentas, Vista.CONJUNTA, septiembre)
        assertEquals(Dinero(55_755 + 15_000 + 4_240), conj.gastos)
        assertEquals(Dinero(15_000), conj.gastosPorCategoria[Categoria.REGALOS])
        assertEquals(Dinero(40_000), conj.gastosPorCategoria[Categoria.VIVIENDA])
        // Ana: el redondeo pasa a la cartera, no es un gasto.
        val ana = Totales.delMes(conMejoras, cuentas, Vista.P1, septiembre)
        assertEquals(Dinero(6_590), ana.gastos)
        assertEquals(Dinero(24_000 + 60), ana.invertido)
        assertEquals(Categoria.INVERSION, en(conMejoras, trAna, "2026-09-08", -60).categoria)
        val d = Desglose.delMes(conMejoras, cuentas, Vista.TOTAL, septiembre)
        assertEquals(listOf(trAna.id to Dinero(24_060), trLuis.id to Dinero(20_000)), d.invertidoPorCuenta().map { it.clave to it.importe })
        for (vista in Vista.entries) {
            val t = Totales.delMes(conMejoras, cuentas, vista, septiembre)
            assertEquals("$vista", t, Analisis.calcular(conMejoras, cuentas, vista, septiembre, HOY).resumen.totales)
            assertEquals("$vista", t, Desglose.delMes(conMejoras, cuentas, vista, septiembre).totales)
        }
    }

    @Test
    fun elSavebackYElRedondeoEnLaCarteraYEnComoVaLaBolsa() {
        // Ana lleva el Saveback y los redondeos al World; Trade Republic le invirtió 15 € el 2 de septiembre (y Android le
        // dio la notificación otra vez el día 3).
        val savebacks = listOf(
            SavebackYRedondeos.Saveback(Persona.P1, LocalDate.parse("2026-09-02"), Dinero(1_500)),
            SavebackYRedondeos.Saveback(Persona.P1, LocalDate.parse("2026-09-03"), Dinero(1_500)),
        )
        fun compras(etf: String?) = Persona.entries.flatMap { p ->
            ComprasAutomaticas.deducir(
                p, cuentas, conMejoras, partida, planes, precios, fondos = fondos,
                etfSaveback = etf.takeIf { p == Persona.P1 }, savebacks = savebacks,
            )
        }
        val apagado = compras(null)
        val encendido = compras(world.isin)
        val idRedondeo = en(conMejoras, trAna, "2026-09-08", -60).id
        // Sin el ajuste, el redondeo queda sin ETF y el Saveback no entra; con él, los dos van al World, una vez.
        assertNull(apagado.single { it.movimientoId == idRedondeo }.isin)
        assertTrue(apagado.none(SavebackYRedondeos::esSaveback))
        val redondeo = encendido.single { it.movimientoId == idRedondeo }
        assertEquals(world.isin, redondeo.isin)
        assertEquals(Dinero(60), redondeo.importe)
        val saveback = encendido.single(SavebackYRedondeos::esSaveback)
        assertEquals(Dinero.CERO, saveback.importe)
        assertEquals(BigDecimal("0.150000"), saveback.participaciones)
        // Las demás compras no cambian.
        assertEquals(apagado.filter { it.movimientoId != idRedondeo }, encendido.filter { it.movimientoId != idRedondeo && !SavebackYRedondeos.esSaveback(it) })

        val antes = Valoracion.valorar(HOY, partida, apagado, precios)
        val v = Valoracion.valorar(HOY, partida, encendido, precios)
        // El redondeo es dinero de Ana y ya contaba sin ETF, a coste: con su ETF, lo mismo invertido y lo que vale al cierre
        // (0,006 participaciones a 100 €). El Saveback lo regala Trade Republic: solo sube el valor.
        assertEquals(antes.p1.invertido, v.p1.invertido)
        assertEquals(Dinero(60), antes.p1.sinAsignar)
        assertEquals(antes.p1.valor + Dinero(1_500), v.p1.valor)
        assertEquals(antes.p1.ganancia + Dinero(1_500), v.p1.ganancia)
        assertEquals(antes.p2, v.p2)
        // La partida más lo que ha salido de las cuentas (lo de «Este mes», mes a mes) es lo invertido que queda menos lo
        // ganado al vender: de lo invertido sale el coste medio de lo vendido, y lo demás de lo que entró es ganancia.
        assertEquals(
            Dinero(150_000 + 90_000) + Totales.deLaVista(conMejoras, cuentas, Vista.P1).filter { it.categoria == Categoria.INVERSION }.map { -it.importe }.suma(),
            v.p1.invertido - v.p1.realizada,
        )
        // La rentabilidad: el Saveback entra sin coste, como ganancia.
        val aportaciones = Tir.aportaciones(setOf(Persona.P1), partida, encendido, precios, HOY)!!
        assertEquals(1, aportaciones.count { it.fecha == LocalDate.parse("2026-09-02") && it.importe == Dinero.CERO })
        // En «Cómo va la bolsa», con los precios quietos el mercado no ha hecho nada: el Saveback va con lo aportado.
        val sinSaveback = Mercado.calcular(PeriodoMercado.TODO, setOf(Persona.P1), partida, apagado, emptyList(), precios, HOY)!!
        val conSaveback = Mercado.calcular(PeriodoMercado.TODO, setOf(Persona.P1), partida, encendido, emptyList(), precios, HOY)!!
        assertEquals(sinSaveback.ganancia, conSaveback.ganancia)
        assertEquals(sinSaveback.aportado + Dinero(1_500), conSaveback.aportado)
        // El patrimonio sube lo que regaló Trade Republic; el redondeo solo pasa de la cuenta a la cartera.
        val patrimonio = Patrimonio.calcular(DatosPatrimonio(cuentas, conMejoras, emptyMap(), partida, encendido, emptyList(), precios), HOY)
        assertEquals(Totales.patrimonio(cuentas, Vista.P1, v.p1.valor), patrimonio.getValue(Vista.P1).hoy.total)
    }

    private companion object {
        val HOY: LocalDate = LocalDate.parse("2026-10-23")
    }
}
