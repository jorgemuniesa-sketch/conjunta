package es.carteraconjunta.app.escritorio

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.analisis.ClasePrevisto
import es.carteraconjunta.core.analisis.PrevisionDelMes
import es.carteraconjunta.core.analisis.Previsto
import es.carteraconjunta.core.inversiones.EtfEnMercado
import es.carteraconjunta.core.inversiones.MercadoDePeriodo
import es.carteraconjunta.core.inversiones.PeriodoMercado
import es.carteraconjunta.core.inversiones.PuntoMercado
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.Titular
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** Las cifras de los widgets, sin Android. Cuentas y movimientos inventados. */
class CifrasEscritorioTest {

    private val conjunta = cuenta("c-casa", "Ibercaja", Titular.CONJUNTA, 345_678, "7740")
    private val deAna = cuenta("c-ana", "Trade Republic", Titular.P1, 120_000, null)
    private val deLuis = cuenta("c-luis", "Trade Republic", Titular.P2, null, null)
    private val cuentas = listOf(conjunta, deAna, deLuis)

    private var n = 0

    private fun cuenta(id: String, banco: String, titular: Titular, saldo: Long?, ultimas4: String?, leida: Instant? = null, estado: EstadoCuenta = EstadoCuenta.ACTIVA) = Cuenta(
        id = id, banco = banco, pais = "ES", nombre = "Cuenta $id", ibanUltimos4 = ultimas4, moneda = "EUR", titular = titular,
        conectadaPor = Persona.P1, alias = null, saldo = saldo?.let(::Dinero), fechaSaldo = null, permisoHasta = null,
        estado = estado, ultimaLectura = leida, hashIdentificacion = "hash-$id",
    )

    private fun mov(cuenta: Cuenta, fecha: String, centimos: Long, categoria: Categoria) = Movimiento(
        cuenta.id, "m${n++}", LocalDate.parse(fecha), Dinero(centimos), "Inventado", null, OrigenMovimiento.BANCO, categoria,
        OrigenCategoria.AUTO, null,
    )

    private val hoy = LocalDate.parse("2026-10-09")

    private val movimientos = listOf(
        mov(conjunta, "2026-10-01", 200_000, Categoria.NOMINA),
        mov(conjunta, "2026-10-02", -10_000, Categoria.SUPERMERCADO),
        mov(deAna, "2026-10-08", -5_000, Categoria.RESTAURANTES),
        // Un traspaso y una inversión no son gasto.
        mov(conjunta, "2026-10-05", -50_000, Categoria.TRASPASO),
        mov(deAna, "2026-10-06", -20_000, Categoria.INVERSION),
        mov(conjunta, "2026-09-03", -6_000, Categoria.SUPERMERCADO),
        mov(deAna, "2026-09-09", -4_000, Categoria.RESTAURANTES),
        // Después del día 9: cuenta para el mes entero, no para «a estas alturas».
        mov(conjunta, "2026-09-20", -30_000, Categoria.HOGAR),
    )

    @Test
    fun conLaPrevisionDeProximosCargosElAhorroCuentaConLoQueFaltaPorEntrar() {
        val mes = YearMonth.of(2026, 10)
        fun previsto(clase: ClasePrevisto, categoria: Categoria, dia: Int, centimos: Long, entra: Boolean) =
            Previsto(clase, conjunta.id, "INVENTADO", "inventado", categoria, mes.atDay(dia), Dinero(centimos), entra, false, 1, false)
        val prevision = PrevisionDelMes(
            Vista.TOTAL, mes, hoy,
            cargos = listOf(previsto(ClasePrevisto.CARGO, Categoria.SEGUROS, 26, 4_500, false)),
            ingresos = listOf(previsto(ClasePrevisto.INGRESO, Categoria.NOMINA, 28, 224_000, true)),
            otros = emptyList(), saldos = emptyList(), series = emptyList(), llegados = emptyList(),
        )
        val c = Escritorio.esteMes(Vista.TOTAL, movimientos, cuentas, hoy, prevision)
        // El mismo cálculo que «Este mes» de Inicio: el ahorro de hoy más la nómina menos el seguro.
        assertEquals(Dinero(185_000 + 224_000 - 4_500), c.previsto?.previsto)
        // Sin previsión, o con la de otro mes, no hay nada previsto.
        assertNull(Escritorio.esteMes(Vista.TOTAL, movimientos, cuentas, hoy).previsto)
        assertNull(Escritorio.esteMes(Vista.TOTAL, movimientos, cuentas, hoy, prevision.copy(mes = mes.minusMonths(1))).previsto)
    }

    @Test
    fun esteMesFrenteAlMesPasadoAEstasAlturas() {
        val c = Escritorio.esteMes(Vista.TOTAL, movimientos, cuentas, hoy)
        assertEquals(YearMonth.of(2026, 10), c.mes)
        assertEquals(Dinero(15_000), c.gastado)
        assertEquals(Dinero(200_000), c.ingresado)
        assertEquals(Dinero(20_000), c.invertido)
        assertEquals(Dinero(185_000), c.ahorro)
        val f = c.frenteAlPasado!!
        assertEquals(YearMonth.of(2026, 9), f.mesPasado)
        assertEquals(9, f.hastaDia)
        assertEquals(Dinero(10_000), f.aEstasAlturas)
        assertEquals(Dinero(40_000), f.total)
        assertEquals(Dinero(5_000), f.diferencia)
        assertEquals(1, f.sentido)
        assertEquals(50, f.porcentaje)
        // La barra va sobre el mes pasado entero: 150 de 400 y 100 de 400.
        assertEquals(375, f.rellenoAhora)
        assertEquals(250, f.rellenoPasado)
    }

    @Test
    fun cadaVistaSumaSoloSusCuentas() {
        val ana = Escritorio.esteMes(Vista.P1, movimientos, cuentas, hoy)
        assertEquals(Dinero(5_000), ana.gastado)
        assertEquals(Dinero(4_000), ana.frenteAlPasado!!.aEstasAlturas)
        assertEquals(25, ana.frenteAlPasado!!.porcentaje)
        val conjuntaMes = Escritorio.esteMes(Vista.CONJUNTA, movimientos, cuentas, hoy)
        assertEquals(Dinero(10_000), conjuntaMes.gastado)
        assertEquals(Dinero(6_000), conjuntaMes.frenteAlPasado!!.aEstasAlturas)
        assertEquals(67, conjuntaMes.frenteAlPasado!!.porcentaje)
        // Luis no tiene movimientos el mes pasado: no hay con qué comparar.
        assertNull(Escritorio.esteMes(Vista.P2, movimientos, cuentas, hoy).frenteAlPasado)
    }

    @Test
    fun aFinalDeMesSeComparaConElUltimoDiaDelMesPasado() {
        val marzo = listOf(mov(conjunta, "2026-02-28", -9_000, Categoria.HOGAR), mov(conjunta, "2026-03-30", -3_000, Categoria.HOGAR))
        val f = Escritorio.esteMes(Vista.TOTAL, marzo, cuentas, LocalDate.parse("2026-03-31")).frenteAlPasado!!
        assertEquals(28, f.hastaDia)
        assertEquals(Dinero(9_000), f.aEstasAlturas)
        assertEquals(67, f.porcentaje)
        assertEquals(-1, f.sentido)
    }

    @Test
    fun sinGastoElMesPasadoAEstasAlturasNoHayTantoPorCiento() {
        val lista = listOf(mov(conjunta, "2026-09-25", -1_000, Categoria.HOGAR), mov(conjunta, "2026-10-02", -2_500, Categoria.HOGAR))
        val f = Escritorio.esteMes(Vista.TOTAL, lista, cuentas, hoy).frenteAlPasado!!
        assertEquals(Dinero.CERO, f.aEstasAlturas)
        assertNull(f.porcentaje)
        assertEquals(Dinero(2_500), f.diferencia)
        assertEquals(1000, f.rellenoAhora)
        assertEquals(0, f.rellenoPasado)
    }

    @Test
    fun cuentasConSuSaldoTalCualYSuSuma() {
        val leidaAntes = Instant.parse("2026-10-09T06:00:00Z")
        val leidaDespues = Instant.parse("2026-10-09T08:00:00Z")
        val caducada = Instant.parse("2026-09-01T08:00:00Z")
        val lista = listOf(
            conjunta.copy(ultimaLectura = leidaDespues, alias = "Casa"),
            deAna.copy(ultimaLectura = leidaAntes),
            deLuis.copy(ultimaLectura = caducada, estado = EstadoCuenta.CADUCADA),
        )
        val total = Escritorio.cuentas(Vista.TOTAL, lista)
        assertEquals(listOf("Casa", "Cuenta c-ana", "Cuenta c-luis"), total.filas.map { it.nombre })
        // Una cuenta sin saldo cuenta como cero, como en Inicio.
        assertEquals(Dinero(465_678), total.total)
        assertNull(total.filas[2].saldo)
        assertEquals("7740", total.filas[0].ultimas4)
        // De quién es cada una: sus círculos.
        assertEquals(listOf(Titular.CONJUNTA, Titular.P1, Titular.P2), total.filas.map { it.titular })
        // Los saldos son tan frescos como la lectura más antigua de las cuentas que se siguen leyendo.
        assertEquals(leidaAntes, total.leidoDesde)

        val soloAna = Escritorio.cuentas(Vista.P1, lista)
        assertEquals(listOf("c-ana"), soloAna.filas.map { it.id })
        assertEquals(Dinero(120_000), soloAna.total)
    }

    @Test
    fun carteraConLaUltimaSesionYLaLineaDelMes() {
        val dia = MercadoDePeriodo(
            PeriodoMercado.DIA, LocalDate.parse("2026-10-07"), LocalDate.parse("2026-10-08"), Dinero(1_000), BigDecimal("1.00"),
            Dinero(100_000), Dinero.CERO, false,
            listOf(EtfEnMercado("IE0001", BigDecimal("1.00"), Dinero(1_000)), EtfEnMercado("IE0002", null, Dinero.CERO)),
            emptyList(),
        )
        val serie = listOf("100", "101.5", "99.25", "102.31").mapIndexed { i, v -> PuntoMercado(LocalDate.parse("2026-09-08").plusDays(i.toLong()), BigDecimal(v)) }
        val mes = dia.copy(periodo = PeriodoMercado.MES, rentabilidad = BigDecimal("2.31"), serie = serie)
        val c = Escritorio.cartera(Vista.P1, Dinero(101_000), dia, mes, mapOf("IE0001" to "MSCI World"))
        assertEquals(LocalDate.parse("2026-10-08"), c.sesion!!.dia)
        assertEquals(Dinero(1_000), c.sesion!!.ganancia)
        // Un ETF que no se ha movido ni tiene variación no sale.
        assertEquals(listOf("MSCI World"), c.etfs.map { it.nombre })
        assertEquals(listOf(1_000_000L, 1_015_000L, 992_500L, 1_023_100L), c.linea)
        assertEquals(BigDecimal("2.31"), c.rentabilidadMes)

        val sinPrecios = Escritorio.cartera(Vista.P1, Dinero(0), null, null, emptyMap())
        assertNull(sinPrecios.sesion)
        assertTrue(sinPrecios.linea.isEmpty())
    }

    @Test
    fun comoSeEscribenLosImportesYLosTantosPorCiento() {
        assertEquals("+1.235,40\u00A0€", Escritorio.conSigno(Dinero(123_540)))
        assertEquals("-97,12\u00A0€", Escritorio.conSigno(Dinero(-9_712)))
        assertEquals("0,00\u00A0€", Escritorio.conSigno(Dinero.CERO))
        assertEquals("+0,84\u00A0%", Escritorio.porcentajeConSigno(BigDecimal("0.8411")))
        assertEquals("-1,20\u00A0%", Escritorio.porcentajeConSigno(BigDecimal("-1.2")))
        assertEquals("0,00\u00A0%", Escritorio.porcentajeConSigno(BigDecimal("-0.001")))
        assertEquals("Octubre", Escritorio.nombreMes(YearMonth.of(2026, 10)))
        assertEquals("septiembre", Escritorio.nombreMesMinuscula(YearMonth.of(2026, 9)))
    }

    @Test
    fun enUnWidgetElGuionDeUnaCifraEsUnSignoMenos() {
        assertEquals("\u221297,12\u00A0€", Escritorio.conMenos("-97,12\u00A0€"))
        assertEquals("\u221210,00\u00A0€ · \u22121,00\u00A0% ayer", Escritorio.conMenos("-10,00\u00A0€ · -1,00\u00A0% ayer"))
        assertEquals("+1.850,00\u00A0€", Escritorio.conMenos("+1.850,00\u00A0€"))
        // Una fecha, un guion entre palabras o uno sin cifra detrás no cambian.
        assertEquals("2026-10-09", Escritorio.conMenos("2026-10-09"))
        assertEquals("Wi-Fi", Escritorio.conMenos("Wi-Fi"))
        assertEquals("COVID-19", Escritorio.conMenos("COVID-19"))
        assertEquals("•••• - ••••", Escritorio.conMenos("•••• - ••••"))
    }
}
