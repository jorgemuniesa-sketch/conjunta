package es.carteraconjunta.core.colchon

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.analisis.Casa
import es.carteraconjunta.core.analisis.ProximosCargos
import es.carteraconjunta.core.analisis.Recibos
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class ColchonTest {

    private val hoy = LocalDate.parse("2026-10-15")
    private val seisMeses = listOf("2026-04", "2026-05", "2026-06", "2026-07", "2026-08", "2026-09")

    /** El alquiler, cada mes de abril a octubre: un recibo de 800 €. */
    private val alquiler = Casa.cadaMes(Casa.CONJUNTA, seisMeses + "2026-10", 1, -80_000, "ALQUILER PISO INVENTADO", Categoria.VIVIENDA)

    /** El súper, un gasto por mes que varía: 300, 350, 400, 320, 380 y 360 €. Mediana: (350 + 360) / 2 = 355 €. */
    private val compra = seisMeses.zip(listOf(30_000L, 35_000L, 40_000L, 32_000L, 38_000L, 36_000L)).mapIndexed { i, (mes, centimos) ->
        Casa.mov(Casa.ANA, "$mes-${(2 + i).toString().padStart(2, '0')}", -centimos, "SUPER INVENTADO", Categoria.SUPERMERCADO)
    }

    /** El IBI y el seguro de la casa, una vez al año. */
    private val ibi = listOf("2024-10-25", "2025-10-24").map { Casa.mov(Casa.CONJUNTA, it, -41_237, "IBI AYUNTAMIENTO INVENTADO", Categoria.IMPUESTOS) }
    private val seguro = listOf(
        Casa.mov(Casa.CONJUNTA, "2024-11-12", -29_000, "SEGURO HOGAR INVENTADO", Categoria.SEGUROS),
        Casa.mov(Casa.CONJUNTA, "2025-11-10", -30_000, "SEGURO HOGAR INVENTADO", Categoria.SEGUROS),
    )

    private fun colchon(movs: List<Movimiento>, vista: Vista = Vista.TOTAL, meta: Int = 6, ocultos: Set<String> = emptySet()) =
        Colchones.calcular(movs, Casa.CUENTAS, vista, hoy, ProximosCargos.calcular(movs, Casa.CUENTAS, vista, hoy).recibos, ocultos, meta)

    @Test
    fun loQueCuestaVivirSonLosRecibosMasLaMedianaDelRestoDelGasto() {
        val c = colchon(alquiler + compra + ibi + seguro)
        val coste = c.coste!!
        assertEquals(seisMeses.map(YearMonth::parse), coste.meses.map { it.mes })
        // Recibos: el alquiler (800 €) y los dos anuales entre doce (412,37 / 12 = 34,36 €; 300 / 12 = 25 €).
        assertEquals(Dinero(80_000 + 3_436 + 2_500), coste.recibos)
        assertEquals(3, coste.cuantosRecibos)
        // El resto: solo el súper, sin el alquiler.
        assertEquals(Dinero(35_500), coste.variable)
        assertEquals(Dinero(80_000 + 3_436 + 2_500 + 35_500), coste.total)
        // Cada mes dice su gasto y lo que fue de recibos.
        val abril = coste.meses.first()
        assertEquals(Dinero(110_000), abril.gastos)
        assertEquals(Dinero(30_000), abril.variable)
        assertEquals(Dinero(80_000), abril.recibos)
    }

    @Test
    fun losMesesCubiertosSonLoLiquidoEntreLoQueCuestaUnMesConUnDecimalHaciaAbajo() {
        val c = colchon(alquiler + compra + ibi + seguro)
        // Las tres cuentas: 3.000 + 2.000 + 120 €. La cartera no cuenta.
        assertEquals(Dinero(512_000), c.liquido)
        assertEquals(3, c.cuentas.size)
        // 5.120 / 1.214,36 = 4,216… → 4,2.
        assertEquals(BigDecimal("4.2"), c.mesesCubiertos)
        // Meta de 6 meses: 7.286,16 €; faltan 2.166,16 €.
        assertEquals(Dinero(728_616), c.paraLaMeta)
        assertEquals(Dinero(216_616), c.faltaParaLaMeta)
        assertFalse(c.metaCumplida)
        // Con una meta de 3 meses ya está cumplida.
        val tres = colchon(alquiler + compra + ibi + seguro, meta = 3)
        assertEquals(Dinero.CERO, tres.faltaParaLaMeta)
        assertTrue(tres.metaCumplida)
        // Una meta que no es de las que se eligen vale la de fábrica.
        assertEquals(6, colchon(alquiler + compra, meta = 5).meta)
    }

    @Test
    fun cadaVistaCuentaSusCuentasYSusGastos() {
        val c = colchon(alquiler + compra + ibi + seguro, vista = Vista.P1)
        // Ana: sin recibos, solo el súper; y su saldo, 2.000 €.
        assertEquals(Dinero.CERO, c.coste!!.recibos)
        assertEquals(Dinero(35_500), c.coste!!.variable)
        assertEquals(Dinero(200_000), c.liquido)
        assertEquals(BigDecimal("5.6"), c.mesesCubiertos)
        assertTrue(c.anuales.vacio)
    }

    @Test
    fun conMenosDeTresMesesCompletosAunNoSeSabe() {
        val desdeAgosto = LocalDate.parse("2026-08-01")
        val movs = alquiler.filter { it.fecha >= desdeAgosto } + compra.filter { it.fecha >= desdeAgosto }
        val c = colchon(movs)
        assertNull(c.coste)
        assertNull(c.mesesCubiertos)
        assertNull(c.faltaParaLaMeta)
        assertFalse(c.metaCumplida)
        assertEquals(2, c.mesesConDatos)
        assertEquals(1, c.mesesQueFaltan)
        // Con tres ya se sabe: julio, agosto y septiembre.
        val julio = { m: Movimiento -> YearMonth.from(m.fecha) == YearMonth.of(2026, 7) }
        val tres = colchon(movs + compra.filter(julio) + alquiler.filter(julio))
        assertEquals(3, tres.mesesConDatos)
        assertEquals(0, tres.mesesQueFaltan)
        // Mediana de 320, 380 y 360: 360 €.
        assertEquals(Dinero(36_000), tres.coste!!.variable)
    }

    @Test
    fun elPrimerMesSoloCuentaSiCadaCuentaTieneSusMovimientosDesdeLosPrimerosDias() {
        // El banco dio los movimientos de Ana desde el 18 de julio: julio está a medias y no cuenta como un mes con
        // menos gasto. Con agosto y septiembre aún no se sabe lo que cuesta vivir.
        val desdeJulio = LocalDate.parse("2026-07-01")
        val movs = alquiler.filter { it.fecha >= desdeJulio } + compra.filter { it.fecha >= desdeJulio } +
            Casa.mov(Casa.ANA, "2026-07-18", -5_000, "SUPER INVENTADO", Categoria.SUPERMERCADO)
        val aMedias = movs.map { if (it.cuentaId == Casa.ANA.id && it.fecha.monthValue == 7) it.copy(fecha = LocalDate.parse("2026-07-20")) else it }
        assertEquals(listOf(YearMonth.of(2026, 8), YearMonth.of(2026, 9)), Colchones.mesesQueCuentan(aMedias, Casa.CUENTAS, Vista.TOTAL, hoy))
        assertNull(colchon(aMedias).coste)
        // En la conjunta, que tiene julio desde el día 1, julio sí cuenta.
        assertEquals((7..9).map { YearMonth.of(2026, it) }, Colchones.mesesQueCuentan(aMedias, Casa.CUENTAS, Vista.CONJUNTA, hoy))
        // Con los movimientos de Ana desde el día 5, julio cuenta también en la vista de todo.
        assertEquals((7..9).map { YearMonth.of(2026, it) }, Colchones.mesesQueCuentan(movs, Casa.CUENTAS, Vista.TOTAL, hoy))
    }

    @Test
    fun unReciboCanceladoNoCuestaYSusCargosNoSonGastoVariable() {
        // El gimnasio se cobró de abril a junio y dejó de llegar: parece cancelado.
        val gimnasio = Casa.cadaMes(Casa.ANA, listOf("2026-04", "2026-05", "2026-06"), 3, -4_000, "GIMNASIO INVENTADO", Categoria.DEPORTE)
        val movs = alquiler + compra + gimnasio
        val p = ProximosCargos.calcular(movs, Casa.CUENTAS, Vista.TOTAL, hoy)
        assertEquals(1, Recibos.agrupar(p.recibos, emptySet()).cancelados.size)
        val c = colchon(movs)
        assertEquals(Dinero(80_000), c.coste!!.recibos)
        assertEquals(Dinero(35_500), c.coste!!.variable)
    }

    @Test
    fun loQueNoEsUnReciboCuentaComoGastoVariable() {
        val p = ProximosCargos.calcular(alquiler + compra, Casa.CUENTAS, Vista.TOTAL, hoy)
        val ocultos = setOf(p.recibos.single().claveParaOcultar)
        val c = colchon(alquiler + compra, ocultos = ocultos)
        assertEquals(Dinero.CERO, c.coste!!.recibos)
        // 1.100, 1.150, 1.200, 1.120, 1.180 y 1.160 €: mediana (1.150 + 1.160) / 2.
        assertEquals(Dinero(115_500), c.coste!!.variable)
    }

    @Test
    fun loQueDevuelveUnReciboTampocoEsGastoVariable() {
        // En mayo el banco devuelve el alquiler y se vuelve a cobrar: la devolución no resta del súper.
        val mayo = alquiler.single { it.fecha == LocalDate.parse("2026-05-01") }
        val devolucion = Casa.mov(Casa.CONJUNTA, "2026-05-03", 80_000, "DEVOLUCION ALQUILER", Categoria.VIVIENDA, par = "devolucion|casa|${mayo.id}")
        val otra = Casa.mov(Casa.CONJUNTA, "2026-05-04", -80_000, "ALQUILER PISO INVENTADO", Categoria.VIVIENDA)
        val mes = Colchones.mesDeGasto(
            alquiler + compra + devolucion + otra, Casa.CUENTAS, Vista.TOTAL, YearMonth.of(2026, 5),
            setOf("casa" to mayo.id, "casa" to otra.id),
        )
        assertEquals(Dinero(35_000), mes.variable)
        assertEquals(Dinero(115_000), mes.gastos)
    }

    @Test
    fun losGastosAnualesDicenLoQueSumanLoQueTocaApartarYElProximo() {
        val a = colchon(alquiler + compra + ibi + seguro).anuales
        // Primero el IBI (24 de octubre), después el seguro (10 de noviembre). El alquiler es de cada mes: no está.
        assertEquals(listOf("IBI AYUNTAMIENTO INVENTADO", "SEGURO HOGAR INVENTADO"), a.recibos.map { it.nombre })
        assertEquals("IBI AYUNTAMIENTO INVENTADO", a.proximo!!.nombre)
        assertEquals(LocalDate.parse("2026-10-24"), a.proximo!!.siguiente)
        assertEquals(Dinero(71_237), a.alAno)
        // 712,37 / 12 = 59,364… → 59,36 €.
        assertEquals(Dinero(5_936), a.alMes)
    }

    @Test
    fun mesesCubiertosYMediana() {
        assertEquals(BigDecimal("0.0"), Colchones.mesesCubiertos(Dinero(-5_000), Dinero(100_000)))
        assertEquals(BigDecimal("0.0"), Colchones.mesesCubiertos(Dinero.CERO, Dinero(100_000)))
        assertEquals(BigDecimal("2.9"), Colchones.mesesCubiertos(Dinero(299_999), Dinero(100_000)))
        assertEquals(BigDecimal("12.0"), Colchones.mesesCubiertos(Dinero(1_200_000), Dinero(100_000)))
        assertNull(Colchones.mesesCubiertos(Dinero(100), Dinero.CERO))
        assertEquals(Dinero.CERO, Colchones.mediana(emptyList()))
        assertEquals(Dinero(5), Colchones.mediana(listOf(Dinero(9), Dinero(1), Dinero(5))))
        // Par: la media de los dos del medio, al céntimo (mitades hacia arriba).
        assertEquals(Dinero(4), Colchones.mediana(listOf(Dinero(1), Dinero(3), Dinero(4), Dinero(9))))
        assertEquals(6, Colchones.meta(null))
        assertEquals(12, Colchones.meta("12"))
        assertEquals(6, Colchones.meta("7"))
        assertEquals(6, Colchones.meta("doce"))
    }
}
