package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.categorias.Totales
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Vista
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** De dónde sale cada cifra del mes, con cifras hechas a mano. Datos de prueba inventados (ver [Casa]). */
class DesgloseDelMesTest {

    private val octubre = YearMonth.of(2026, 10)

    private val nomina = Casa.mov(Casa.ANA, "2026-10-01", 150_000, "NOMINA EMPRESA INVENTADA", Categoria.NOMINA)
    private val intereses = Casa.mov(Casa.ANA, "2026-10-01", 250, "INTERESES", Categoria.INTERESES)
    private val sinCategoriaEntra = Casa.mov(Casa.ANA, "2026-10-02", 500, "BIZUM DE UNA AMIGA")
    private val superUno = Casa.mov(Casa.CONJUNTA, "2026-10-03", -8_000, "SUPER INVENTADO", Categoria.SUPERMERCADO)
    private val superDos = Casa.mov(Casa.CONJUNTA, "2026-10-10", -4_550, "SUPER INVENTADO", Categoria.SUPERMERCADO)
    private val tienda = Casa.mov(Casa.CONJUNTA, "2026-10-04", -6_000, "TIENDA INVENTADA", Categoria.COMPRAS)

    // Devuelve la compra entera de la tienda: compras se queda en cero y desaparece del desglose.
    private val devueltaTienda = Casa.mov(Casa.CONJUNTA, "2026-10-08", 6_000, "DEVOLUCION TIENDA INVENTADA", Categoria.COMPRAS, par = "devolucion|casa|x")
    private val cena = Casa.mov(Casa.ANA, "2026-10-05", -2_000, "ASADOR INVENTADO", Categoria.RESTAURANTES)

    // Devuelve 30 € de una cena de septiembre: resta los 20 € de restaurantes de octubre y los 10 € que sobran son ingreso.
    private val devueltaCena = Casa.mov(Casa.ANA, "2026-10-06", 3_000, "DEVOLUCION ASADOR INVENTADO", Categoria.RESTAURANTES, par = "devolucion")
    private val sinCategoriaSale = Casa.mov(Casa.CONJUNTA, "2026-10-07", -1_234, "COSA RARA")
    private val traspasoSale = Casa.mov(Casa.ANA, "2026-10-02", -50_000, "A LA CONJUNTA", Categoria.TRASPASO, par = "traspaso-1")
    private val traspasoEntra = Casa.mov(Casa.CONJUNTA, "2026-10-02", 50_000, "DE ANA", Categoria.TRASPASO, par = "traspaso-1")
    private val planUno = Casa.mov(Casa.BROKER, "2026-10-06", -9_000, "", Categoria.INVERSION)
    private val planDos = Casa.mov(Casa.BROKER, "2026-10-13", -2_500, "", Categoria.INVERSION)
    private val venta = Casa.mov(Casa.BROKER, "2026-10-14", 4_000, "", Categoria.INVERSION)
    private val septiembre = Casa.mov(Casa.CONJUNTA, "2026-09-30", -99_900, "SUPER INVENTADO", Categoria.SUPERMERCADO)

    private val todos = listOf(
        nomina, intereses, sinCategoriaEntra, superUno, superDos, tienda, devueltaTienda, cena, devueltaCena, sinCategoriaSale,
        traspasoSale, traspasoEntra, planUno, planDos, venta, septiembre,
    )

    private fun desglose(vista: Vista = Vista.TOTAL) = Desglose.delMes(todos, Casa.CUENTAS, vista, octubre)

    @Test
    fun cadaCifraSaleDeSusMovimientosConLasCifrasHechasAMano() {
        val d = desglose()
        // Ingresos: 1.500 + 2,50 + 5 (sin categoría, otros ingresos) + 10 que sobran de la devolución de la cena.
        assertEquals(Dinero(151_750), d.totales.ingresos)
        // Gastos: 80 + 45,50 de súper, 12,34 sin categoría; la tienda y la cena, devueltas.
        assertEquals(Dinero(13_784), d.totales.gastos)
        assertEquals(Dinero(11_500), d.totales.invertido)
        assertEquals(Dinero(137_966), d.totales.ahorro)

        assertEquals(listOf(sinCategoriaEntra, nomina, intereses).toSet(), d.ingresos.toSet())
        assertEquals(Dinero(150_750), d.ingresosDeEntradas)
        assertEquals(Dinero(1_000), d.devueltoComoIngreso)
        assertEquals(d.totales.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)

        assertEquals(setOf(superUno, superDos, tienda, cena, sinCategoriaSale), d.gastos.toSet())
        assertEquals(setOf(devueltaTienda, devueltaCena), d.devoluciones.toSet())
        assertEquals(Dinero(21_784), d.gastosSinDevoluciones)
        assertEquals(Dinero(9_000), d.devuelto)
        assertEquals(Dinero(8_000), d.devueltoDeGastos)
        // La lista de los gastos (salidas en negativo, devoluciones en positivo) suma exactamente la cifra, salvo lo que
        // sobra de una devolución, que la pantalla dice aparte porque es ingreso.
        val listaGastos = d.movimientos(CifraDelMes.GASTOS).map { it.importe }.suma()
        assertEquals(-d.totales.gastos, listaGastos - d.devueltoComoIngreso)

        assertEquals(listOf(planDos, planUno), d.invertido)
        assertEquals(d.totales.invertido, d.invertido.map { -it.importe }.suma())
        assertEquals(listOf(venta), d.vuelveDeLaCartera)
        assertEquals(Dinero(4_000), d.vuelto)

        assertEquals(setOf(traspasoSale, traspasoEntra), d.traspasos.toSet())
        assertEquals(Dinero(50_000), d.traspasosEntran)
        assertEquals(Dinero(50_000), d.traspasosSalen)

        // El ahorro: sus movimientos suman ingresos menos gastos, con lo que sobra de la devolución dentro.
        assertEquals(d.totales.ahorro, d.movimientos(CifraDelMes.AHORRO).map { it.importe }.suma())
        // Nada de septiembre ni nada repetido: cada movimiento del mes está en un solo sitio.
        val repartidos = d.ingresos + d.gastos + d.devoluciones + d.invertido + d.vuelveDeLaCartera + d.traspasos
        assertEquals(todos.size - 1, repartidos.size)
        assertEquals(repartidos.size, repartidos.toSet().size)
    }

    @Test
    fun conMasBizumRecibidoQueEnviadoLoQueSobraEsIngresoDeBizum() {
        val movimientos = listOf(
            nomina,
            superUno,
            Casa.mov(Casa.CONJUNTA, "2026-10-03", -1_000, "BIZUM A UNA AMIGA", Categoria.BIZUM),
            Casa.mov(Casa.CONJUNTA, "2026-10-04", 2_500, "BIZUM DE UNA AMIGA", Categoria.BIZUM, par = "devolucion"),
            Casa.mov(Casa.CONJUNTA, "2026-10-05", 1_500, "BIZUM DE OTRA AMIGA", Categoria.BIZUM, par = "devolucion"),
        )
        val d = Desglose.delMes(movimientos, Casa.CUENTAS, Vista.TOTAL, octubre)
        // Entran 40 por Bizum: 10 dejan Bizum a cero y los 30 que sobran son ingreso de Bizum. El súper, entero.
        assertEquals(mapOf(Categoria.SUPERMERCADO to Dinero(8_000)), d.totales.gastosPorCategoria)
        assertEquals(Dinero(8_000), d.totales.gastos)
        assertEquals(mapOf(Categoria.NOMINA to Dinero(150_000), Categoria.BIZUM to Dinero(3_000)), d.totales.ingresosPorCategoria)
        assertEquals(Dinero(153_000), d.totales.ingresos)
        assertEquals(Dinero(1_000), d.devueltoDeGastos)
        assertEquals(Dinero(3_000), d.devueltoComoIngreso)
        // Cada cifra sale de sus movimientos; lo que sobra de Bizum se dice aparte, como cualquier devolución.
        assertEquals(d.totales.gastos, d.gastosSinDevoluciones - d.devueltoDeGastos)
        assertEquals(-d.totales.gastos, d.movimientos(CifraDelMes.GASTOS).map { it.importe }.suma() - d.devueltoComoIngreso)
        assertEquals(d.totales.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)
        assertEquals(d.totales.ahorro, d.movimientos(CifraDelMes.AHORRO).map { it.importe }.suma())
    }

    @Test
    fun lasListasVanDelDiaMasRecienteAlMasAntiguo() {
        val gastos = desglose().movimientos(CifraDelMes.GASTOS)
        assertEquals(gastos.sortedByDescending { it.fecha }.map { it.fecha }, gastos.map { it.fecha })
        assertEquals(superDos, gastos.first())
    }

    @Test
    fun cadaVistaSoloLlevaSusCuentasYCuadraConTotales() {
        for (vista in Vista.entries) {
            val d = desglose(vista)
            val t = Totales.delMes(todos, Casa.CUENTAS, vista, octubre)
            assertEquals(t, d.totales)
            assertEquals(t.ingresos, d.ingresosDeEntradas + d.devueltoComoIngreso)
            assertEquals(t.gastos, d.gastosSinDevoluciones - d.devueltoDeGastos)
            assertEquals(t.invertido, d.invertido.map { -it.importe }.suma())
        }
        // En la vista de Ana el traspaso a la conjunta sale de su cuenta y no vuelve: tampoco cuenta.
        val ana = desglose(Vista.P1)
        assertEquals(listOf(traspasoSale), ana.traspasos)
        assertEquals(Dinero(50_000), ana.traspasosSalen)
        assertTrue(ana.invertido.isEmpty())
    }

    @Test
    fun loInvertidoPorCuentaYPorEtfSumaLoInvertido() {
        val d = desglose()
        assertEquals(listOf(ParteDeCifra("broker", Dinero(11_500), 2)), d.invertidoPorCuenta())
        val etf = mapOf(planUno.id to "IE00INVENTADO1")
        val porEtf = d.invertidoPorEtf { etf[it.id] }
        assertEquals(listOf(ParteDeCifra<String?>("IE00INVENTADO1", Dinero(9_000), 1), ParteDeCifra<String?>(null, Dinero(2_500), 1)), porEtf)
        assertEquals(d.totales.invertido, porEtf.map { it.importe }.suma())
    }

    @Test
    fun elPapelDeCadaMovimientoEsElDeTotales() {
        assertEquals(Papel.TRASPASO, Desglose.papel(traspasoEntra))
        assertEquals(Papel.INVERSION, Desglose.papel(planUno))
        assertEquals(Papel.VUELVE_DE_LA_CARTERA, Desglose.papel(venta))
        assertEquals(Papel.DEVOLUCION, Desglose.papel(devueltaCena))
        assertEquals(Papel.INGRESO, Desglose.papel(sinCategoriaEntra))
        assertEquals(Papel.GASTO, Desglose.papel(sinCategoriaSale))
        assertEquals(Papel.NINGUNO, Desglose.papel(Casa.mov(Casa.ANA, "2026-10-01", 0, "CERO")))
        assertEquals(CifraDelMes.GASTOS, CifraDelMes.deId("gastos"))
    }
}
