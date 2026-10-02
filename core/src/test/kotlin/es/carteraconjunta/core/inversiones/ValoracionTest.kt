package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.Foto
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class ValoracionTest {

    /*
     * Ejemplo hecho a mano, valorado el 16/01/2026 con el MSCI World a 95 € y el S&P 500 sin ningún precio.
     *
     * Persona 1
     *   World:  partida 10 a 90 € (900,00 €) + compras 50 € a 100 (0,5) y 50 € a 80 (0,625)
     *           11,125 × 95 = 1.056,875 → 1.056,88 €; invertido 900 + 100 = 1.000,00 €; ganancia 56,88 € (5,69 %)
     *   S&P:    compra de 30 € sin precio → a coste: valor = invertido = 30,00 €
     *   Sin asignar: 20,00 € a coste
     *   Total:  valor 1.106,88 €; invertido 1.050,00 €; ganancia 56,88 € (5,42 %); estimada
     * Persona 2
     *   World:  partida 2 a 85,555 € (171,11 €); 2 × 95 = 190,00 €; ganancia 18,89 € (11,04 %); no estimada
     * Total
     *   valor 1.296,88 €; invertido 1.221,11 €; ganancia 75,77 € (6,21 %); estimada
     *   World de los dos: 13,125 participaciones, valor 1.246,88 €, invertido 1.171,11 €
     */
    private val fecha = d("2026-01-16")
    private val partidas = listOf(
        partida(WORLD, "10", "90", "2026-01-02"),
        partida(WORLD, "2", "85.555", "2026-01-02", Persona.P2),
    )
    private val compras = listOf(
        compra("c1", "2026-01-05", "50.00", WORLD, "0.500000"),
        compra("c2", "2026-01-12", "50.00", WORLD, "0.625000"),
        compra("c3", "2026-01-12", "30.00", SP500, null),
        compra("c4", "2026-01-13", "20.00", null, null),
    )
    private val historico = precios(precio(WORLD, "2026-01-09", "101"), precio(WORLD, "2026-01-16", "95"))

    @Test
    fun ejemploHechoAManoCuadra() {
        val v = Valoracion.valorar(fecha, partidas, compras, historico)

        val world = v.p1.etfs.first { it.isin == WORLD }
        assertEquals(0, BigDecimal("11.125").compareTo(world.participaciones))
        assertEquals(euros("1056.88"), world.valor)
        assertEquals(euros("1000.00"), world.invertido)
        assertEquals(euros("56.88"), world.ganancia)
        assertEquals(BigDecimal("5.69"), world.rentabilidad)
        assertTrue(world.estimada)

        val sp = v.p1.etfs.first { it.isin == SP500 }
        assertTrue(sp.sinPrecio)
        assertEquals(euros("30.00"), sp.valor)
        assertEquals(euros("30.00"), sp.invertido)
        assertEquals(euros("30.00"), sp.aCoste)

        assertEquals(euros("20.00"), v.p1.sinAsignar)
        assertEquals(euros("1106.88"), v.p1.valor)
        assertEquals(euros("1050.00"), v.p1.invertido)
        assertEquals(BigDecimal("5.42"), v.p1.rentabilidad)
        assertTrue(v.p1.estimada)

        assertEquals(euros("190.00"), v.p2.valor)
        assertEquals(euros("171.11"), v.p2.invertido)
        assertEquals(BigDecimal("11.04"), v.p2.rentabilidad)
        assertFalse(v.p2.estimada)

        assertEquals(euros("1296.88"), v.valor)
        assertEquals(euros("1221.11"), v.invertido)
        assertEquals(euros("75.77"), v.ganancia)
        assertEquals(BigDecimal("6.21"), v.rentabilidad)
        assertTrue(v.estimada)

        val worldTotal = v.etfs.first { it.isin == WORLD }
        assertEquals(0, BigDecimal("13.125").compareTo(worldTotal.participaciones))
        assertEquals(euros("1246.88"), worldTotal.valor)
        assertEquals(euros("1171.11"), worldTotal.invertido)
    }

    @Test
    fun sinEstimacionesSoloCuentaLaPartida() {
        val v = Valoracion.valorar(fecha, partidas, compras, historico, conEstimadas = false)
        assertEquals(listOf(WORLD), v.p1.etfs.map { it.isin })
        assertEquals(euros("950.00"), v.p1.valor)
        assertEquals(euros("900.00"), v.p1.invertido)
        assertEquals(Dinero.CERO, v.p1.sinAsignar)
        assertFalse(v.estimada)
        assertEquals(euros("1140.00"), v.valor)
        assertEquals(euros("1071.11"), v.invertido)
    }

    @Test
    fun lasCuatroVistas() {
        val v = Valoracion.valorar(fecha, partidas, compras, historico)
        assertEquals(euros("1106.88"), v.vista(Vista.P1).valor)
        assertEquals(euros("190.00"), v.vista(Vista.P2).valor)
        assertEquals(Dinero.CERO, v.vista(Vista.CONJUNTA).valor)
        assertNull(v.vista(Vista.CONJUNTA).rentabilidad)
        assertFalse(v.vista(Vista.CONJUNTA).estimada)
        assertEquals(euros("1296.88"), v.vista(Vista.TOTAL).valor)
    }

    @Test
    fun usaElUltimoPrecioHastaLaFechaYNoCuentaComprasPosteriores() {
        val v = Valoracion.valorar(d("2026-01-12"), partidas, compras, historico)
        val world = v.p1.etfs.single { it.isin == WORLD }
        assertEquals(d("2026-01-09"), world.precio!!.fecha)
        // 10 + 0,5 + 0,625 = 11,125 × 101 = 1.123,625 → 1.123,63; c4 es del día 13 y no cuenta.
        assertEquals(euros("1123.63"), world.valor)
        assertEquals(Dinero.CERO, v.p1.sinAsignar)
    }

    @Test
    fun fondoSinPrecioCuentaEnteroACoste() {
        val v = Valoracion.valorar(fecha, listOf(partida(SP500, "1.5", "400.123", "2026-01-02")), emptyList(), historico)
        val sp = v.p1.etfs.single()
        assertTrue(sp.sinPrecio)
        // 1,5 × 400,123 = 600,1845 → 600,18
        assertEquals(euros("600.18"), sp.valor)
        assertEquals(euros("600.18"), sp.invertido)
        assertEquals(BigDecimal("0.00"), sp.rentabilidad)
        assertFalse(sp.estimada)
    }

    @Test
    fun redondeosACentimosConMitadesHaciaArriba() {
        val historico = precios(precio(WORLD, "2026-01-16", "10.005"))
        val v = Valoracion.valorar(fecha, listOf(partida(WORLD, "1", "10.004", "2026-01-02")), emptyList(), historico)
        // 10,005 → 10,01 y 10,004 → 10,00
        assertEquals(euros("10.01"), v.valor)
        assertEquals(euros("10.00"), v.invertido)
        assertEquals(BigDecimal("0.10"), v.rentabilidad)
        assertEquals(BigDecimal("-33.33"), Valoracion.rentabilidad(Dinero(-1), Dinero(3)))
        assertEquals(BigDecimal("-66.67"), Valoracion.rentabilidad(Dinero(-2), Dinero(3)))
        assertNull(Valoracion.rentabilidad(Dinero(5), Dinero.CERO))
    }

    @Test
    fun lasComprasDeUnPlanTerminadoCuentanACoste() {
        val movimientos = listOf(mov("m1", "2026-01-05", "-50.00"), mov("m2", "2026-01-12", "-50.00"))
        val planes = listOf(plan("a", WORLD, "50.00", 1, fin = "2026-01-10"))
        val historicoCompras = precios(precio(WORLD, "2026-01-05", "100"), precio(WORLD, "2026-01-16", "110"))
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), planes, historicoCompras)
        val v = Valoracion.valorar(fecha, emptyList(), compras, historicoCompras)
        // m1: 0,5 × 110 = 55,00; m2 sin plan: 50,00 a coste.
        assertEquals(euros("55.00"), v.p1.etfs.single().valor)
        assertEquals(euros("50.00"), v.p1.sinAsignar)
        assertEquals(euros("105.00"), v.valor)
        assertEquals(euros("100.00"), v.invertido)
        assertTrue(v.estimada)
    }

    @Test
    fun fotoDiaria() {
        val v = Valoracion.valorar(fecha, partidas, compras, historico)
        val cuentas = CUENTAS + Datos.cuenta("sin-saldo", "Ibercaja Banco", es.carteraconjunta.core.modelo.Titular.CONJUNTA, null)
        val foto = FotoDiaria.construir(fecha, v, cuentas)
        assertEquals(
            Foto(
                fecha = fecha,
                valorCartera = euros("1296.88"),
                invertido = euros("1221.11"),
                valorP1 = euros("1106.88"),
                valorP2 = euros("190.00"),
                // 120,50 + 80,00 + 1.500,25
                efectivo = euros("1700.75"),
                estimada = true,
            ),
            foto,
        )
    }
}
