package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** Datos de prueba inventados. */
internal object D {
    val CONJUNTA = cuenta("cta-conjunta", Titular.CONJUNTA)
    val P1 = cuenta("cta-p1", Titular.P1)
    val CUENTAS = listOf(CONJUNTA, P1)

    fun cuenta(id: String, titular: Titular) = Cuenta(
        id, "Banco Inventado", "ES", "Cuenta $id", null, "EUR", titular, Persona.P1, null, null, null, null,
        EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private var n = 0

    fun mov(
        fecha: String,
        centimos: Long,
        categoria: Categoria? = null,
        texto: String = "Comercio Inventado",
        cuenta: Cuenta = CONJUNTA,
        contraparte: String? = null,
    ) = Movimiento(
        cuenta.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), texto, contraparte, OrigenMovimiento.BANCO,
        categoria, null, null,
    )
}

class AnalisisTest {

    private val sep = YearMonth.of(2026, 9)

    @Test
    fun porcentajeYMediaRedondeanSinDouble() {
        assertEquals(BigDecimal("33.3"), Analisis.porcentaje(Dinero(1), Dinero(3)))
        assertEquals(BigDecimal("-50.0"), Analisis.porcentaje(Dinero(-50), Dinero(100)))
        assertNull(Analisis.porcentaje(Dinero(10), Dinero.CERO))
        assertEquals(Dinero(334), Analisis.media(listOf(Dinero(500), Dinero(500), Dinero(1)), 3))
        assertEquals(Dinero(150), Analisis.escalar(Dinero(100), 3, 2))
    }

    @Test
    fun resumenComparaConElMesAnteriorYConLaMediaSinTraspasosNiInversion() {
        val movs = listOf(
            // Julio y agosto: los dos únicos meses previos con datos.
            D.mov("2026-07-01", 300_000, Categoria.NOMINA),
            D.mov("2026-07-12", -40_000, Categoria.SUPERMERCADO),
            D.mov("2026-08-10", 300_000, Categoria.NOMINA),
            D.mov("2026-08-12", -60_000, Categoria.SUPERMERCADO),
            D.mov("2026-08-20", -20_000, Categoria.RESTAURANTES),
            // Septiembre.
            D.mov("2026-09-10", 320_000, Categoria.NOMINA),
            D.mov("2026-09-11", -45_000, Categoria.SUPERMERCADO),
            D.mov("2026-09-15", -30_000, Categoria.RESTAURANTES),
            D.mov("2026-09-16", -100_000, Categoria.TRASPASO),
            D.mov("2026-09-17", -50_000, Categoria.INVERSION),
            // Otra cuenta: no entra en la vista conjunta.
            D.mov("2026-09-18", -99_000, Categoria.COMPRAS, cuenta = D.P1),
        )
        val a = Analisis.calcular(movs, D.CUENTAS, Vista.CONJUNTA, sep, LocalDate.parse("2026-09-30"))
        val r = a.resumen

        assertEquals(Dinero(75_000), r.totales.gastos)
        assertEquals(Dinero(80_000), r.anterior.gastos)
        assertEquals(2, r.mesesMedia)
        assertEquals(Dinero(60_000), r.mediaGastos)
        assertEquals(Dinero(300_000), r.mediaIngresos)
        assertEquals(Dinero(-5_000), r.gastosVsAnterior.diferencia)
        assertEquals(BigDecimal("-6.3"), r.gastosVsAnterior.porcentaje)
        assertEquals(BigDecimal("25.0"), r.gastosVsMedia!!.porcentaje)
        assertEquals(BigDecimal("76.6"), r.tasaAhorro)

        assertEquals(listOf(Categoria.SUPERMERCADO, Categoria.RESTAURANTES), r.categorias.map { it.categoria })
        val restaurantes = r.categorias[1]
        assertEquals(Dinero(30_000), restaurantes.gasto)
        assertEquals(BigDecimal("50.0"), restaurantes.vsMesAnterior.porcentaje)
        // Media de julio (0) y agosto (200 €) = 100 €.
        assertEquals(Dinero(10_000), restaurantes.vsMedia!!.referencia)
        assertEquals(BigDecimal("40.0"), restaurantes.peso)
    }

    @Test
    fun sinHistoricoNoHayMedia() {
        val movs = listOf(D.mov("2026-09-11", -45_000, Categoria.SUPERMERCADO))
        val r = Analisis.calcular(movs, D.CUENTAS, Vista.TOTAL, sep, LocalDate.parse("2026-09-30")).resumen
        assertEquals(0, r.mesesMedia)
        assertNull(r.mediaGastos)
        assertNull(r.gastosVsMedia)
        assertNull(r.categorias.single().vsMedia)
        assertNull(r.gastosVsAnterior.porcentaje)
    }

    @Test
    fun acumuladoYProyeccionAMitadDeMes() {
        val movs = listOf(
            D.mov("2026-08-01", -10_000),
            D.mov("2026-08-31", -50_000),
            D.mov("2026-09-01", -6_000),
            D.mov("2026-09-05", -4_000),
            D.mov("2026-09-20", -99_999), // Después de hoy: aún no cuenta en la serie.
        )
        val gastos = Analisis.gastos(movs, D.CUENTAS, Vista.TOTAL)
        val acc = Acumulado.calcular(gastos, sep, LocalDate.parse("2026-09-10"), Dinero(60_000))
        assertEquals(30, acc.diasMes)
        assertEquals(10, acc.actual.size)
        assertEquals(Dinero(6_000), acc.actual[0])
        assertEquals(Dinero(10_000), acc.actual.last())
        assertEquals(31, acc.anterior.size)
        assertEquals(Dinero(60_000), acc.anterior.last())
        assertEquals(Dinero(10_000), acc.anteriorMismoDia)
        val p = acc.proyeccion!!
        assertEquals(Dinero(30_000), p.ritmo)
        // 100 € gastados + 600 € × 20/30 que faltan.
        assertEquals(Dinero(50_000), p.ajustada)
        assertEquals(Dinero(50_000), p.estimada)
    }

    /**
     * Lo devuelto y el Bizum recibido restan de los gastos (ver *Totales*): el gasto acumulado y su previsión son los
     * de la cifra de gastos del análisis, no los de las salidas sin restar, y la previsión es la misma que la del
     * presupuesto del gasto total.
     */
    @Test
    fun elAcumuladoYLaPrevisionRestanLoDevueltoYElBizumRecibidoComoLosGastos() {
        val movs = listOf(
            D.mov("2026-08-03", -60_000, Categoria.SUPERMERCADO),
            D.mov("2026-09-02", -50_000, Categoria.ROPA, "COMPRA TARJ. 5402XXXX ZARA"),
            D.mov("2026-09-05", 10_000, Categoria.ROPA, "DEVOLUCION ZARA").copy(parId = "devolucion"),
            D.mov("2026-09-06", 3_000, Categoria.BIZUM, "BIZUM DE LUIS CENA").copy(parId = "devolucion"),
        )
        val cerrado = Analisis.calcular(movs, D.CUENTAS, Vista.TOTAL, sep, LocalDate.parse("2026-10-02"))
        assertEquals(Dinero(37_000), cerrado.resumen.totales.gastos)
        assertEquals(Dinero(37_000), cerrado.acumulado.actual.last())
        assertEquals(Dinero(37_000), cerrado.acumulado.proyeccion!!.estimada)
        assertEquals(listOf(Dinero.CERO, Dinero(50_000), Dinero(50_000), Dinero(50_000), Dinero(40_000), Dinero(37_000)), cerrado.acumulado.actual.take(6))
        // El mes anterior, igual: lo que acaba sumando es su cifra de gastos.
        assertEquals(cerrado.resumen.anterior.gastos, cerrado.acumulado.anterior.last())

        // A mitad de mes: 370 € gastados más 600 € de media × 20/30 que faltan = 770 €, como el presupuesto del total.
        val dia10 = LocalDate.parse("2026-09-10")
        val enCurso = Analisis.calcular(movs, D.CUENTAS, Vista.TOTAL, sep, dia10)
        assertEquals(Dinero(77_000), enCurso.acumulado.proyeccion!!.estimada)
        val total = es.carteraconjunta.core.presupuestos.Presupuesto("total", Vista.TOTAL, null, Dinero(100_000), YearMonth.of(2026, 1))
        val progreso = es.carteraconjunta.core.presupuestos.Presupuestos.progreso(listOf(total), enCurso.resumen, Vista.TOTAL, dia10).single()
        assertEquals(progreso.proyeccion, enCurso.acumulado.proyeccion!!.estimada)
    }

    @Test
    fun proyeccionDeUnMesCerradoEsLoGastadoYDeUnoFuturoNoHay() {
        val gastos = listOf(D.mov("2026-09-05", -4_000))
        val cerrado = Acumulado.calcular(gastos, sep, LocalDate.parse("2026-10-02"), null)
        assertEquals(30, cerrado.actual.size)
        assertEquals(Dinero(4_000), cerrado.proyeccion!!.ritmo)
        assertNull(cerrado.proyeccion!!.ajustada)
        assertNull(Acumulado.calcular(gastos, sep, LocalDate.parse("2026-08-31"), null).proyeccion)
    }

    @Test
    fun laPrevisionDeFinDeMesSigueElRitmoSinHistoricoYSumaLaMediaSiLoHay() {
        val dia10 = LocalDate.parse("2026-09-10")
        // 100 € en 10 días de 30: al ritmo del mes, 300 €.
        val sinHistorico = Prevision.finDeMes(Dinero(10_000), sep, dia10, null)!!
        assertEquals(Dinero(30_000), sinHistorico.ritmo)
        assertNull(sinHistorico.ajustada)
        assertEquals(Dinero(30_000), sinHistorico.estimada)
        assertEquals(10, sinHistorico.diasTranscurridos)
        assertEquals(30, sinHistorico.diasMes)
        // Con 600 € de media: 100 € + 600 € × 20/30 = 500 €.
        assertEquals(Dinero(50_000), Prevision.finDeMes(Dinero(10_000), sep, dia10, Dinero(60_000))!!.estimada)
        // Una media de cero no es histórico.
        assertEquals(Dinero(30_000), Prevision.finDeMes(Dinero(10_000), sep, dia10, Dinero.CERO)!!.estimada)
        // Redondeo al céntimo con las mitades hacia arriba: 0,01 € × 30/4 = 0,075 → 0,08 €.
        assertEquals(Dinero(8), Prevision.finDeMes(Dinero(1), sep, LocalDate.parse("2026-09-04"), null)!!.estimada)

        // El último día y en un mes cerrado, lo gastado; en uno que no ha empezado no hay previsión.
        assertEquals(Dinero(10_000), Prevision.finDeMes(Dinero(10_000), sep, LocalDate.parse("2026-09-30"), Dinero(60_000))!!.estimada)
        assertEquals(Dinero(10_000), Prevision.finDeMes(Dinero(10_000), sep, LocalDate.parse("2026-10-01"), Dinero(60_000))!!.estimada)
        assertNull(Prevision.finDeMes(Dinero.CERO, sep, LocalDate.parse("2026-08-31"), Dinero(60_000)))
        assertEquals(0, Prevision.diasTranscurridos(sep, LocalDate.parse("2026-08-31")))
        assertEquals(1, Prevision.diasTranscurridos(sep, LocalDate.parse("2026-09-01")))
        assertEquals(30, Prevision.diasTranscurridos(sep, LocalDate.parse("2026-09-30")))
        assertEquals(30, Prevision.diasTranscurridos(sep, LocalDate.parse("2027-01-01")))
    }

    @Test
    fun elUltimoDiaDelMesLaPrevisionCuentaLosRecibosQueAunNoHanLlegado() {
        val dia30 = LocalDate.parse("2026-09-30")
        // El último día el mes aún no está cerrado: la hipoteca de 400 € que no ha llegado sigue faltando.
        val ultimoDia = Prevision.finDeMes(Dinero(10_000), sep, dia30, Dinero(60_000), recibosQueFaltan = Dinero(40_000))!!
        assertEquals(Dinero(50_000), ultimoDia.estimada)
        assertEquals(Dinero(40_000), ultimoDia.porRecibos)
        assertEquals(Dinero(50_000), Prevision.finDeMes(Dinero(10_000), sep, dia30, null, recibosQueFaltan = Dinero(40_000))!!.estimada)
        // Al día siguiente el mes está cerrado: lo gastado, aunque quien llama diga que faltaban recibos.
        val cerrado = Prevision.finDeMes(Dinero(10_000), sep, LocalDate.parse("2026-10-01"), Dinero(60_000), recibosQueFaltan = Dinero(40_000))!!
        assertEquals(Dinero(10_000), cerrado.estimada)
        assertNull(cerrado.porRecibos)
    }

    @Test
    fun laMediaDeGastoDeUnaCategoriaSaleDeLosMismosMesesQueLaDelTotal() {
        val movs = listOf(
            D.mov("2026-07-03", -30_000, Categoria.SUPERMERCADO),
            D.mov("2026-08-10", -10_000, Categoria.SUPERMERCADO),
            D.mov("2026-08-12", -20_000, Categoria.HOGAR),
            D.mov("2026-09-02", -5_000, Categoria.SALUD),
        )
        val r = Analisis.resumen(movs, D.CUENTAS, Vista.TOTAL, sep)
        assertEquals(2, r.mesesMedia)
        assertEquals(Dinero(30_000), r.mediaDeGasto(null))
        assertEquals(Dinero(20_000), r.mediaDeGasto(Categoria.SUPERMERCADO))
        assertEquals(Dinero(10_000), r.mediaDeGasto(Categoria.HOGAR))
        // Sin gasto en los meses previos la media es cero; sin meses previos no hay media.
        assertEquals(Dinero.CERO, r.mediaDeGasto(Categoria.SALUD))
        assertEquals(Dinero.CERO, r.mediaDeGasto(Categoria.SEGUROS))
        val julio = Analisis.resumen(movs, D.CUENTAS, Vista.TOTAL, YearMonth.of(2026, 7))
        assertNull(julio.mediaDeGasto(null))
        assertNull(julio.mediaDeGasto(Categoria.SUPERMERCADO))
    }

    @Test
    fun elPrimerMesSoloCuentaSiCadaCuentaTieneSusMovimientosDesdeLosPrimerosDias() {
        // El banco dio los movimientos de la conjunta desde el 18 de julio (90 días antes de conectar): 50 € al día. Julio
        // está a medias y no es un mes con menos gasto: la media es la de agosto y septiembre, 1.525 €.
        val movs = generateSequence(LocalDate.parse("2026-07-18")) { it.plusDays(1) }
            .takeWhile { it.isBefore(LocalDate.parse("2026-10-23")) }
            .map { D.mov(it.toString(), -5_000, Categoria.SUPERMERCADO, "COMPRA TARJ. 1234XXXX MERCADONA") }.toList()
        val r = Analisis.resumen(movs, D.CUENTAS, Vista.CONJUNTA, YearMonth.of(2026, 10))
        assertEquals(2, r.mesesMedia)
        assertEquals(Dinero(152_500), r.mediaGastos)
        assertEquals(YearMonth.of(2026, 8), Analisis.primerMes(movs))

        // El primer movimiento el día 7 o antes: ese mes cuenta.
        assertEquals(YearMonth.of(2026, 7), Analisis.primerMesCompleto(mapOf("a" to LocalDate.parse("2026-07-07"))))
        assertEquals(YearMonth.of(2026, 8), Analisis.primerMesCompleto(mapOf("a" to LocalDate.parse("2026-07-08"))))
        // Con varias cuentas, un mes cuenta solo si cada cuenta lo tiene completo: si una se conectó después, sus meses
        // de antes no cuentan en la vista que la incluye (les faltaría lo de esa cuenta).
        val juntas = mapOf("a" to LocalDate.parse("2026-03-02"), "b" to LocalDate.parse("2026-03-06"))
        assertEquals(YearMonth.of(2026, 3), Analisis.primerMesCompleto(juntas))
        val dos = mapOf("a" to LocalDate.parse("2026-03-02"), "b" to LocalDate.parse("2026-05-20"))
        assertEquals(YearMonth.of(2026, 6), Analisis.primerMesCompleto(dos))
        val enMayo = mapOf("a" to LocalDate.parse("2026-03-02"), "b" to LocalDate.parse("2026-05-07"))
        assertEquals(YearMonth.of(2026, 5), Analisis.primerMesCompleto(enMayo))
        assertNull(Analisis.primerMesCompleto(emptyMap()))
        assertNull(Analisis.primerMes(emptyList()))

        // En el total, la cuenta de Ana empieza a mitad de agosto: ni julio ni agosto están completos en el total, y la
        // media es la de septiembre (30 días de 50 €).
        val otra = movs + D.mov("2026-08-14", -1_000, Categoria.ROPA, cuenta = D.P1)
        val total = Analisis.resumen(otra, D.CUENTAS, Vista.TOTAL, YearMonth.of(2026, 10))
        assertEquals(1, total.mesesMedia)
        assertEquals(Dinero(150_000), total.mediaGastos)
        // Con las primeras fechas de verdad, lo leído no importa: aunque solo se lean septiembre y octubre, la conjunta
        // empieza en agosto (no en septiembre, el primero leído).
        val leidos = movs.filter { it.fecha >= LocalDate.parse("2026-09-10") }
        val primeras = mapOf(D.CONJUNTA.id to LocalDate.parse("2026-07-18"))
        assertEquals(YearMonth.of(2026, 8), Analisis.primerMes(leidos, D.CUENTAS, Vista.CONJUNTA, primeras))
        assertEquals(YearMonth.of(2026, 10), Analisis.primerMes(leidos))
        // Y en la conjunta, la de Ana no cuenta.
        assertEquals(YearMonth.of(2026, 8), Analisis.primerMes(otra.filter { it.cuentaId == D.CONJUNTA.id }))
    }

    @Test
    fun topComerciosAgrupaPorComercioAunqueCambieLaReferencia() {
        val gastos = listOf(
            D.mov("2026-09-01", -5_000, Categoria.SUPERMERCADO, "COMPRA TARJ. 1234 MERCADONA VALENCIA"),
            D.mov("2026-09-08", -7_000, Categoria.SUPERMERCADO, "COMPRA TARJ. 9876 Mercadona Valencia"),
            D.mov("2026-09-03", -9_000, Categoria.COMPRAS, "Cualquier cosa", contraparte = "Tienda Inventada"),
            D.mov("2026-09-04", -1_000, Categoria.RESTAURANTES, "Bar Pepe"),
        )
        assertEquals("mercadona valencia", Comercios.clave("COMPRA TARJ. 1234 MERCADONA VALENCIA"))
        assertEquals("netflix", Comercios.clave("Netflix.com 0915"))
        val top = Comercios.top(gastos, 2)
        assertEquals(2, top.size)
        assertEquals("mercadona valencia", top[0].clave)
        assertEquals(Dinero(12_000), top[0].total)
        assertEquals(2, top[0].veces)
        assertEquals(Categoria.SUPERMERCADO, top[0].categoria)
        assertEquals(BigDecimal("54.5"), top[0].peso)
        assertEquals("Tienda Inventada", top[1].nombre)
    }

    @Test
    fun evolucionDeDoceMesesConTasaDeAhorro() {
        val movs = listOf(
            D.mov("2025-09-30", -1_000), // Fuera de los 12 meses.
            D.mov("2025-10-05", 100_000, Categoria.NOMINA),
            D.mov("2025-10-06", -25_000),
            D.mov("2026-09-05", 200_000, Categoria.NOMINA),
            D.mov("2026-09-06", -150_000),
            D.mov("2026-09-07", -20_000, Categoria.INVERSION),
        )
        val e = Analisis.calcular(movs, D.CUENTAS, Vista.TOTAL, sep, LocalDate.parse("2026-09-30")).evolucion
        assertEquals(12, e.meses.size)
        assertEquals(YearMonth.of(2025, 10), e.meses.first().mes)
        assertEquals(sep, e.meses.last().mes)
        assertEquals(BigDecimal("75.0"), e.meses.first().tasaAhorro)
        assertEquals(Dinero(20_000), e.meses.last().invertido)
        assertEquals(Dinero(300_000), e.ingresos)
        assertEquals(Dinero(175_000), e.gastos)
        assertEquals(BigDecimal("41.7"), e.tasaAhorro)
        assertEquals(sep, e.mesMasCaro!!.mes)
        assertNull(e.meses[5].tasaAhorro)
    }
}
