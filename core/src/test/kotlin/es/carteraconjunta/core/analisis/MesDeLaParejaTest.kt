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
import es.carteraconjunta.core.inversiones.Valoracion
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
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
        assertEquals(Dinero(150_000 + 27_000 - 109_900 + 90_000 + 27_000), v.p1.invertido)
        assertEquals(Dinero(50_000), v.p2.valor)
        assertEquals(Dinero(50_000), v.p2.invertido)

        val patrimonio = Patrimonio.calcular(DatosPatrimonio(cuentas, movs, emptyMap(), partida, compras, emptyList(), precios), HOY)
        for (vista in Vista.entries) {
            assertEquals("$vista", Totales.patrimonio(cuentas, vista, v.vista(vista).valor), patrimonio.getValue(vista).hoy.total)
        }
        assertEquals(Dinero(1_250_000 + 310_000 + 190_000 + 214_000 + 50_000), patrimonio.getValue(Vista.TOTAL).hoy.total)
    }

    private companion object {
        val HOY: LocalDate = LocalDate.parse("2026-10-23")
    }
}
