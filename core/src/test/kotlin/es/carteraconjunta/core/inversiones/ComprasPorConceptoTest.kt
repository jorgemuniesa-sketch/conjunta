package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** Cada inversión va sola a su ETF por lo que dice su concepto (ver *Compras automáticas de ETF*, punto 3). */
class ComprasPorConceptoTest {

    private val world = Fondo(WORLD, "EUNL", "iShares Core MSCI World", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo(SP500, "SXR8", "iShares Core S&P 500", Indice.SP500, BigDecimal("0.07"))
    private val historico = precios(precio(WORLD, "2026-01-02", "100"), precio(SP500, "2026-01-02", "500"))

    private fun deducir(movimientos: List<Movimiento>, planes: List<Plan> = emptyList(), existentes: List<Compra> = emptyList()) =
        ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), planes, historico, existentes, listOf(world, sp500))

    @Test
    fun unaCompraSueltaConIsinVaASuEtfConSusCifras() {
        // 3 × 512,40 = 1.537,20 € más el euro de comisión.
        val c = deducir(listOf(mov("m1", "2026-01-07", "-1538.20", descripcion = "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR"))).single()
        assertEquals(SP500, c.isin)
        assertNull(c.planId)
        assertEquals(AsignacionCompra.PLAN, c.asignadaPor)
        // Las del concepto, que son las de verdad, no las del cierre de Xetra (500 €).
        assertEquals(BigDecimal("3.000000"), c.participaciones)
        assertEquals(BigDecimal("512.40"), c.precio)
        assertEquals(d("2026-01-07"), c.fechaPrecio)
    }

    @Test
    fun sinCifrasEnElConceptoSeUsaElCierre() {
        val c = deducir(listOf(mov("m1", "2026-01-07", "-501.00", descripcion = "Compra IE00B5BMR087"))).single()
        assertEquals(SP500, c.isin)
        // 500 € entre 500 € del cierre: el euro de comisión no compra participaciones.
        assertEquals(BigDecimal("1.000000"), c.participaciones)
        assertEquals(d("2026-01-02"), c.fechaPrecio)
    }

    @Test
    fun elConceptoGanaAlPlanPeroLaEjecucionSigueSiendoDelPlan() {
        // El plan de los lunes dice World, pero el concepto de esta ejecución dice S&P 500: manda lo que dice el bróker.
        val c = deducir(
            listOf(mov("m1", "2026-01-05", "-50.00", descripcion = "Savings plan execution IE00B5BMR087")),
            listOf(plan("a", WORLD, "50.00", 1)),
        ).single()
        assertEquals(SP500, c.isin)
        assertEquals("a", c.planId)
        // Ejecución de un plan: sin comisión. 50 / 500.
        assertEquals(BigDecimal("0.100000"), c.participaciones)
    }

    @Test
    fun laEjecucionDeUnPlanQueLaAppNoConoceNoLlevaComision() {
        val c = deducir(listOf(mov("m1", "2026-01-05", "-25.00", descripcion = "Ejecución del plan de ahorro IE00B4L5Y983"))).single()
        assertEquals(WORLD, c.isin)
        assertEquals(BigDecimal("0.250000"), c.participaciones)
    }

    @Test
    fun unIsinQueNoEstaEnCarteraTambienVaASuEtf() {
        val c = deducir(listOf(mov("m1", "2026-01-07", "-26.00", descripcion = "Buy trade IE00BK5BQT80"))).single()
        assertEquals("IE00BK5BQT80", c.isin)
        // Sin cierres suyos cuenta a coste hasta que se dé de alta y lleguen.
        assertNull(c.participaciones)
    }

    @Test
    fun porTickerYPorNombreDeUnEtfDadoDeAlta() {
        val compras = deducir(
            listOf(
                mov("m1", "2026-01-07", "-101.00", descripcion = "Kauf EUNL"),
                mov("m2", "2026-01-08", "-501.00", descripcion = "Compra iShares Core S&P 500 Acc"),
            ),
        )
        assertEquals(listOf(WORLD, SP500), compras.map { it.isin })
    }

    @Test
    fun loElegidoAManoNoSePisa() {
        val aMano = compra("m1", "2026-01-07", "501.00", WORLD, null, asignadaPor = AsignacionCompra.MANUAL)
        val c = deducir(listOf(mov("m1", "2026-01-07", "-1538.20", descripcion = "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR")), existentes = listOf(aMano)).single()
        assertEquals(WORLD, c.isin)
        assertEquals(AsignacionCompra.MANUAL, c.asignadaPor)
        // Las cifras del concepto son del S&P 500: con otro ETF elegido a mano, el cierre de ese.
        assertEquals(BigDecimal("100"), c.precio)
    }

    @Test
    fun sinConceptoTodoSigueComoAntes() {
        val compras = deducir(
            listOf(mov("m1", "2026-01-05", "-50.00"), mov("m2", "2026-01-07", "-30.00")),
            listOf(plan("a", WORLD, "50.00", 1)),
        )
        assertEquals(listOf(WORLD, null), compras.map { it.isin })
    }

    @Test
    fun repetirDaLoMismo() {
        val movimientos = listOf(
            mov("m1", "2026-01-05", "-25.00", descripcion = "Sparplanausführung IE00B4L5Y983, Menge 0,250000, Kurs 100,00 EUR"),
            mov("m2", "2026-01-07", "-1538.20", descripcion = "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR"),
        )
        val primera = deducir(movimientos)
        assertEquals(primera, deducir(movimientos, existentes = primera))
    }

    @Test
    fun elNombreDeTradeRepublicVaAlEtfDeLaPersona() {
        // Luis tiene el World y Ana el World SRI; Trade Republic solo dice «MSCI World».
        val sri = Fondo("IE00BYX2JD69", "SUSW", "iShares MSCI World SRI", Indice.WORLD, null)
        val partida = listOf(Datos.partida(WORLD, "1", "90", "2026-01-02"), Datos.partida(sri.isin, "1", "9", "2026-01-02", persona = Persona.P2))
        val salida = mov("m1", "2026-01-07", "-30.00", descripcion = "Plan de inversión · MSCI World")
        val c = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(salida), partida, emptyList(), historico, emptyList(), listOf(world, sp500, sri)).single()
        assertEquals(WORLD, c.isin)
    }

    @Test
    fun unaVentaPorNotificacionRestaParticipaciones() {
        // Luis vende 1,5 participaciones del World a 100 €: entran 149 € (150 € menos el euro de comisión).
        val partida = listOf(Datos.partida(WORLD, "10", "80", "2026-01-02"))
        val venta = mov(
            "v1", "2026-01-20", "149.00",
            descripcion = "Venta de valores · IE00B4L5Y983 iShares Core MSCI World, 1,5 participaciones a 100 €",
        )
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(venta), partida, emptyList(), historico, emptyList(), listOf(world, sp500))
        val c = compras.single()
        assertEquals(WORLD, c.isin)
        assertEquals(euros("-149.00"), c.importe)
        assertEquals(BigDecimal("-1.500000"), c.participaciones)
        assertEquals(BigDecimal("100"), c.precio)
        val estado = Tenencia(Persona.P1, WORLD, partida, compras, emptyList()).estado(d("2026-01-21"))
        assertEquals(BigDecimal("8.500000"), estado.participaciones)
        // Lo invertido es el dinero que salió menos el que ha vuelto.
        assertEquals(euros("651.00"), estado.invertido)

        // Sin las participaciones, o puesta a mano como ingreso, no es una venta que se pueda contar.
        val sinPartes = venta.copy(descripcion = "Venta de valores · IE00B4L5Y983 iShares Core MSCI World")
        assertEquals(emptyList<Compra>(), deducir(listOf(sinPartes)))
        val aMano = venta.copy(categoria = Categoria.OTROS_INGRESOS, origenCategoria = OrigenCategoria.MANUAL)
        assertEquals(emptyList<Compra>(), deducir(listOf(aMano)))
        // Antes de la partida ya va en ella.
        assertEquals(emptyList<Compra>(), ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(venta), listOf(Datos.partida(WORLD, "10", "80", "2026-01-20")), emptyList(), historico, emptyList(), listOf(world)))
    }
}
