package es.carteraconjunta.core.inversiones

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
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class ComprasAutomaticasTest {

    private fun deducir(
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        historico: HistoricoPrecios = HistoricoPrecios.VACIO,
        partida: List<Participaciones> = emptyList(),
        existentes: List<es.carteraconjunta.core.modelo.Compra> = emptyList(),
        persona: Persona = Persona.P1,
    ) = ComprasAutomaticas.deducir(persona, CUENTAS, movimientos, partida, planes, historico, existentes)

    @Test
    fun dosPlanesDelMismoImporteElMismoDiaSeRepartenPorOrdenDePlan() {
        // 2026-01-05 es lunes.
        val compras = deducir(
            movimientos = listOf(mov("m2", "2026-01-05", "-50.00"), mov("m1", "2026-01-05", "-50.00")),
            planes = listOf(plan("b", SP500, "50.00", 1), plan("a", WORLD, "50.00", 1)),
            historico = precios(precio(WORLD, "2026-01-05", "100"), precio(SP500, "2026-01-05", "500")),
        )
        assertEquals(listOf("m1", "m2"), compras.map { it.movimientoId })
        assertEquals(listOf("a", "b"), compras.map { it.planId })
        assertEquals(listOf(WORLD, SP500), compras.map { it.isin })
        assertEquals(BigDecimal("0.500000"), compras[0].participaciones)
        assertEquals(BigDecimal("0.100000"), compras[1].participaciones)
        assertEquals(euros("50.00"), compras[0].importe)
    }

    @Test
    fun unPlanSoloSeEjecutaUnaVezPorSemana() {
        val compras = deducir(
            movimientos = listOf(mov("m1", "2026-01-05", "-50.00"), mov("m2", "2026-01-06", "-50.00")),
            planes = listOf(plan("a", WORLD, "50.00", 1)),
        )
        assertEquals(listOf("a", null), compras.map { it.planId })
    }

    @Test
    fun ejecucionDesplazadaPorFestivoUsaElCierreDeEseDia() {
        // Plan de los lunes; el lunes de Pascua (2026-04-06) Xetra cierra y la compra se contabiliza el martes.
        val historico = precios(precio(WORLD, "2026-04-02", "80"), precio(WORLD, "2026-04-07", "82"))
        val compras = deducir(listOf(mov("m1", "2026-04-07", "-25.00")), listOf(plan("a", WORLD, "25.00", 1)), historico)
        assertEquals("a", compras.single().planId)
        assertEquals(BigDecimal("82"), compras.single().precio)
        assertEquals(d("2026-04-07"), compras.single().fechaPrecio)
        // 25 / 82 = 0,30487804… → 0,304878
        assertEquals(BigDecimal("0.304878"), compras.single().participaciones)
    }

    @Test
    fun sinCierreEseDiaSeUsaElUltimoAnterior() {
        // Movimiento del lunes de Pascua: el último cierre es el del jueves 2 (el viernes santo también cierra).
        val historico = precios(precio(WORLD, "2026-04-02", "80"), precio(WORLD, "2026-04-07", "82"))
        val compra = deducir(listOf(mov("m1", "2026-04-06", "-25.00")), listOf(plan("a", WORLD, "25.00", 1)), historico).single()
        assertEquals(d("2026-04-02"), compra.fechaPrecio)
        assertEquals(BigDecimal("0.312500"), compra.participaciones)
    }

    @Test
    fun masDeTresDiasDespuesYaNoEsEjecucionDelPlan() {
        // Viernes 2026-01-09: el lunes queda 4 días antes.
        val compra = deducir(listOf(mov("m1", "2026-01-09", "-25.00")), listOf(plan("a", WORLD, "25.00", 1))).single()
        assertNull(compra.planId)
        assertNull(compra.isin)
    }

    @Test
    fun planTerminadoNoAsignaLasSalidasPosteriores() {
        val planes = listOf(plan("a", WORLD, "50.00", 1, fin = "2026-01-31"))
        val compras = deducir(listOf(mov("m1", "2026-01-26", "-50.00"), mov("m2", "2026-02-02", "-50.00")), planes)
        assertEquals(listOf("a", null), compras.map { it.planId })
        assertEquals(listOf(WORLD, null), compras.map { it.isin })
    }

    @Test
    fun laUltimaEjecucionDeUnPlanTerminadoCuentaAunqueSeContabiliceDespues() {
        // Plan de los viernes que termina el viernes 30; la última ejecución llega el lunes 2.
        val planes = listOf(plan("a", WORLD, "50.00", 5, fin = "2026-01-30"))
        assertEquals("a", deducir(listOf(mov("m1", "2026-02-02", "-50.00")), planes).single().planId)
    }

    @Test
    fun salidaSinPlanQuedaSinAsignarYACoste() {
        val compra = deducir(listOf(mov("m1", "2026-01-05", "-33.33")), listOf(plan("a", WORLD, "50.00", 1))).single()
        assertNull(compra.isin)
        assertNull(compra.planId)
        assertNull(compra.precio)
        assertNull(compra.participaciones)
        assertEquals(AsignacionCompra.PLAN, compra.asignadaPor)
        assertEquals(euros("33.33"), compra.importe)
    }

    @Test
    fun asignacionManualGanaAlPlan() {
        val manual = compra("m1", "2026-01-05", "50.00", SP500, null, asignadaPor = AsignacionCompra.MANUAL)
        val compra = deducir(
            movimientos = listOf(mov("m1", "2026-01-05", "-50.00")),
            planes = listOf(plan("a", WORLD, "50.00", 1)),
            historico = precios(precio(SP500, "2026-01-02", "400")),
            existentes = listOf(manual),
        ).single()
        assertEquals(SP500, compra.isin)
        assertNull(compra.planId)
        assertEquals(AsignacionCompra.MANUAL, compra.asignadaPor)
        assertEquals(BigDecimal("0.125000"), compra.participaciones)
    }

    @Test
    fun sinPrecioCuentaACosteYSeRecalculaCuandoLlega() {
        val movimientos = listOf(mov("m1", "2026-01-05", "-50.00"))
        val planes = listOf(plan("a", WORLD, "50.00", 1))
        val antes = deducir(movimientos, planes).single()
        assertEquals(WORLD, antes.isin)
        assertNull(antes.precio)
        assertNull(antes.participaciones)

        val despues = deducir(movimientos, planes, precios(precio(WORLD, "2026-01-05", "120")), existentes = listOf(antes)).single()
        assertEquals(BigDecimal("120"), despues.precio)
        assertEquals(BigDecimal("0.416667"), despues.participaciones)
    }

    @Test
    fun repetirLaDeduccionDaLoMismo() {
        val movimientos = listOf(mov("m1", "2026-01-05", "-50.00"), mov("m2", "2026-01-12", "-50.00"))
        val planes = listOf(plan("a", WORLD, "50.00", 1))
        val historico = precios(precio(WORLD, "2026-01-05", "100"))
        val primera = deducir(movimientos, planes, historico)
        assertEquals(primera, deducir(movimientos, planes, historico, existentes = primera))
        assertEquals(primera, deducir(movimientos.reversed(), planes.reversed(), historico))
    }

    @Test
    fun soloCuentanSalidasDeInversionDeSuTradeRepublicPosterioresAlPuntoDePartida() {
        val movimientos = listOf(
            mov("en-as-of", "2026-01-02", "-50.00"),
            mov("buena", "2026-01-05", "-50.00"),
            mov("entrada", "2026-01-05", "50.00"),
            mov("gasto", "2026-01-05", "-50.00", categoria = Categoria.OTROS_GASTOS),
            mov("de-p2", "2026-01-05", "-50.00", cuenta = "tr-p2"),
            mov("ibercaja", "2026-01-05", "-50.00", cuenta = "ibercaja"),
        )
        val compras = deducir(movimientos, emptyList(), partida = listOf(partida(WORLD, "1", "90", "2026-01-02")))
        assertEquals(listOf("buena"), compras.map { it.movimientoId })
    }

    @Test
    fun planDetectadoSinEtfAsignaElPlanPeroNoElEtf() {
        val compra = deducir(listOf(mov("m1", "2026-01-05", "-50.00")), listOf(plan("d", null, "50.00", 1))).single()
        assertEquals("d", compra.planId)
        assertNull(compra.isin)
        assertNull(compra.participaciones)
    }

    @Test
    fun planesDeLaOtraPersonaNoCuentan() {
        val planes = listOf(plan("a", WORLD, "50.00", 1, persona = Persona.P2))
        assertNull(deducir(listOf(mov("m1", "2026-01-05", "-50.00")), planes).single().planId)
    }

    @Test
    fun participacionesCon6DecimalesRedondeandoMitadesHaciaArriba() {
        assertEquals(BigDecimal("33.333333"), ComprasAutomaticas.participaciones(BigDecimal("100"), BigDecimal("3")))
        assertEquals(BigDecimal("0.666667"), ComprasAutomaticas.participaciones(BigDecimal("2"), BigDecimal("3")))
        // 0,0000005 exacto: la mitad sube.
        assertEquals(BigDecimal("0.000001"), ComprasAutomaticas.participaciones(BigDecimal("0.01"), BigDecimal("20000")))
    }
}
