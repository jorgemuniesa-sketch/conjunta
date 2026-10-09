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
import org.junit.Assert.assertTrue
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
    fun laCompraEsDelDiaDeLaEjecucionAunqueElBancoLaApunteDespues() {
        // Plan de los jueves: Trade Republic compra el jueves 8 y el banco apunta el cargo el viernes 9.
        val historico = precios(precio(WORLD, "2026-01-08", "100"), precio(WORLD, "2026-01-09", "110"))
        val compra = deducir(listOf(mov("m1", "2026-01-09", "-50.00")), listOf(plan("a", WORLD, "50.00", 4)), historico).single()
        assertEquals(d("2026-01-08"), compra.fecha)
        assertEquals(d("2026-01-08"), compra.fechaPrecio)
        assertEquals(BigDecimal("0.500000"), compra.participaciones)
        assertEquals(euros("50.00"), compra.importe)
    }

    @Test
    fun loEjecutadoHastaElDiaDeLaPartidaYaVaEnElla() {
        // Las participaciones de partida se copiaron el jueves 8, con la ejecución de ese día dentro. El banco apunta el
        // cargo el viernes 9: no es una compra nueva. La del jueves 15 sí lo es.
        val partida = listOf(partida(WORLD, "10", "90", "2026-01-08"))
        val movimientos = listOf(mov("m1", "2026-01-09", "-50.00"), mov("m2", "2026-01-15", "-50.00"))
        val compras = deducir(movimientos, listOf(plan("a", WORLD, "50.00", 4)), partida = partida)
        assertEquals(listOf("m2"), compras.map { it.movimientoId })
    }

    @Test
    fun elDiaDeLaCompraSoloSeMueveConUnPlanDeDiaFijo() {
        val jueves = plan("a", WORLD, "50.00", 4)
        assertEquals(d("2026-01-08"), ComprasAutomaticas.diaDeCompra(jueves, d("2026-01-11")))
        assertEquals(d("2026-01-08"), ComprasAutomaticas.diaDeCompra(jueves, d("2026-01-08")))
        // Sin plan, o con uno de cualquier día, solo se sabe la fecha del apunte.
        assertEquals(d("2026-01-09"), ComprasAutomaticas.diaDeCompra(null, d("2026-01-09")))
        assertEquals(d("2026-01-09"), ComprasAutomaticas.diaDeCompra(plan("v", WORLD, "50.00", Plan.CUALQUIER_DIA), d("2026-01-09")))
        // El lunes de Pascua Xetra cierra: Trade Republic compra el martes.
        assertEquals(d("2026-04-07"), ComprasAutomaticas.diaDeCompra(plan("l", WORLD, "50.00", 1), d("2026-04-08")))
    }

    @Test
    fun unaCompraSueltaDescuentaElEuroDeComision() {
        // Una compra suelta de 76 € asignada a mano: 1 € es la comisión de Trade Republic y 75 € compran participaciones.
        val suelta = compra("m1", "2026-01-07", "76.00", SP500, null, asignadaPor = AsignacionCompra.MANUAL)
        val compra = deducir(
            movimientos = listOf(mov("m1", "2026-01-07", "-76.00")),
            planes = listOf(plan("a", WORLD, "50.00", 1)),
            historico = precios(precio(SP500, "2026-01-07", "100")),
            existentes = listOf(suelta),
        ).single()
        assertEquals(BigDecimal("0.750000"), compra.participaciones)
        // Lo invertido es todo lo que salió de la cuenta, comisión incluida.
        assertEquals(euros("76.00"), compra.importe)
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
    fun cadaEtfCuentaDesdeSuPropiaPartida() {
        // El 2 de enero apuntó todo lo que tenía: solo World. El 20 dio de alta la partida de un ETF nuevo, el S&P 500.
        val partida = listOf(partida(WORLD, "10", "90", "2026-01-02"), partida(SP500, "3", "40", "2026-01-20"))
        // Lunes 5, 12, 19 y 26 de enero: un plan de 50 € al World y otro de 30 € al S&P 500.
        val planes = listOf(plan("w", WORLD, "50.00", 1), plan("s", SP500, "30.00", 1))
        val movimientos = listOf("2026-01-05", "2026-01-12", "2026-01-19", "2026-01-26").flatMap { dia ->
            listOf(mov("w-$dia", dia, "-50.00"), mov("s-$dia", dia, "-30.00"))
        } + mov("suelta", "2026-01-14", "-75.00")
        val compras = deducir(movimientos, planes, partida = partida)
        // Las del World cuentan todas: la partida del S&P 500, que es posterior, no se las lleva por delante.
        assertEquals(
            listOf("w-2026-01-05", "w-2026-01-12", "w-2026-01-19", "w-2026-01-26"),
            compras.filter { it.isin == WORLD }.map { it.movimientoId },
        )
        // Las del S&P 500, solo la posterior a su partida: las otras ya van en sus 3 participaciones.
        assertEquals(listOf("s-2026-01-26"), compras.filter { it.isin == SP500 }.map { it.movimientoId })
        // Una compra que aún no tiene ETF cuenta desde el día en que apuntó todo, el 2 de enero.
        assertEquals(listOf("suelta"), compras.filter { it.isin == null }.map { it.movimientoId })
        assertEquals(d("2026-01-02"), ComprasAutomaticas.puntoDePartida(Persona.P1, null, partida))
        assertEquals(d("2026-01-02"), ComprasAutomaticas.puntoDePartida(Persona.P1, WORLD, partida))
        assertEquals(d("2026-01-20"), ComprasAutomaticas.puntoDePartida(Persona.P1, SP500, partida))
        assertNull(ComprasAutomaticas.puntoDePartida(Persona.P2, WORLD, partida))
    }

    @Test
    fun unaCompraAsignadaAManoAUnEtfCuentaDesdeLaPartidaDeEseEtf() {
        val partida = listOf(partida(WORLD, "10", "90", "2026-01-02"), partida(SP500, "3", "40", "2026-01-20"))
        val movimientos = listOf(mov("antes", "2026-01-14", "-75.00"), mov("despues", "2026-01-21", "-75.00"))
        val aMano = listOf(
            compra("antes", "2026-01-14", "75.00", SP500, null, asignadaPor = AsignacionCompra.MANUAL),
            compra("despues", "2026-01-21", "75.00", SP500, null, asignadaPor = AsignacionCompra.MANUAL),
        )
        assertEquals(listOf("despues"), deducir(movimientos, emptyList(), partida = partida, existentes = aMano).map { it.movimientoId })
        // Sin asignar, las dos son posteriores al día en que apuntó todo.
        assertEquals(listOf("antes", "despues"), deducir(movimientos, emptyList(), partida = partida).map { it.movimientoId })
    }

    @Test
    fun elRepartoEntrePlanesNoCambiaSegunDondeCaigaElPuntoDePartida() {
        // Un plan de cualquier día: una salida por semana. En la semana del 5 de enero hay dos de 30 €, una antes y
        // otra después del punto de partida (el miércoles 7). A la segunda no le toca el plan: ya se ejecutó el lunes.
        val planes = listOf(plan("v", WORLD, "30.00", Plan.CUALQUIER_DIA))
        val movimientos = listOf(mov("lunes", "2026-01-05", "-30.00"), mov("jueves", "2026-01-08", "-30.00"))
        val compra = deducir(movimientos, planes, partida = listOf(partida(WORLD, "10", "90", "2026-01-07"))).single()
        assertEquals("jueves", compra.movimientoId)
        assertNull(compra.planId)
        assertNull(compra.isin)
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

    // ---- El reparto de las salidas entre las ejecuciones de los planes, que comparten compras y categorías ----

    @Test
    fun repartirDaUnaSolaSalidaACadaEjecucionPorFechaEId() {
        val lunes = plan("a", WORLD, "50.00", 1)
        val salidas = listOf(
            mov("z", "2026-01-05", "-50.00"),
            mov("b", "2026-01-06", "-50.00"),
            mov("a", "2026-01-05", "-50.00"),
            mov("c", "2026-01-12", "-50.00"),
        )
        // El lunes 5 hay dos salidas para una ejecución: se la lleva la primera por id, y la del martes ya no la tiene.
        assertEquals(mapOf("a" to lunes, "c" to lunes), ComprasAutomaticas.repartir(salidas, listOf(lunes)) { it.id })
    }

    @Test
    fun repartirNoDependeDelOrdenDeEntradaYDevuelveLaClaveQueSeLePide() {
        val planes = listOf(plan("b", SP500, "50.00", 1, inicio = "2025-06-01"), plan("a", WORLD, "50.00", 1, inicio = "2025-06-01"))
        val salidas = listOf(mov("m2", "2026-01-05", "-50.00"), mov("m1", "2026-01-05", "-50.00"))
        val esperado = mapOf(("tr-p1" to "m1") to "a", ("tr-p1" to "m2") to "b")
        assertEquals(esperado, ComprasAutomaticas.repartir(salidas, planes) { it.cuentaId to it.id }.mapValues { it.value.id })
        assertEquals(esperado, ComprasAutomaticas.repartir(salidas.reversed(), planes.reversed()) { it.cuentaId to it.id }.mapValues { it.value.id })
        // Antes que el identificador manda la fecha de inicio: el plan que empezó antes va primero.
        val antes = plan("z", SP500, "50.00", 1, inicio = "2025-01-01")
        assertEquals(listOf("z", "a"), ComprasAutomaticas.repartir(salidas, planes + antes) { it.id }.values.map { it.id })
    }

    @Test
    fun repartirSoloDaPlanSiCoincidenImporteDiaYVigencia() {
        val salida = listOf(mov("m1", "2026-01-13", "-50.00")) // martes
        fun conPlan(importe: String = "50.00", dia: Int = 1, inicio: String = "2025-01-01", fin: String? = null) =
            ComprasAutomaticas.repartir(salida, listOf(plan("a", WORLD, importe, dia, inicio, fin))) { it.id }.size
        assertEquals(1, conPlan())
        assertEquals(0, conPlan(importe = "50.01"))
        assertEquals(0, conPlan(dia = 3))
        // La ejecución fue el lunes 12: el plan tiene que estar activo ese día, no el del apunte.
        assertEquals(0, conPlan(inicio = "2026-01-13"))
        assertEquals(0, conPlan(fin = "2026-01-11"))
        assertEquals(1, conPlan(inicio = "2026-01-12", fin = "2026-01-12"))
        assertTrue(ComprasAutomaticas.repartir(salida, emptyList()) { it.id }.isEmpty())
    }

    @Test
    fun repartirDaAUnPlanDeCualquierDiaUnaSalidaPorSemanaDeLunesADomingo() {
        val variable = plan("v", WORLD, "30.00", Plan.CUALQUIER_DIA)
        val salidas = listOf(
            mov("m1", "2026-01-05", "-30.00"), // lunes
            mov("m2", "2026-01-11", "-30.00"), // domingo de la misma semana
            mov("m3", "2026-01-12", "-30.00"), // lunes siguiente
        )
        assertEquals(setOf("m1", "m3"), ComprasAutomaticas.repartir(salidas, listOf(variable)) { it.id }.keys)
    }

    @Test
    fun laFechaDeEjecucionEsElDiaDelPlanEnLaFechaDelApunteOEnLosTresDiasAnteriores() {
        val lunes = plan("a", WORLD, "50.00", 1, inicio = "2026-01-05", fin = "2026-01-19")
        assertEquals(d("2026-01-05"), ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-05")))
        assertEquals(d("2026-01-05"), ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-08")))
        assertNull(ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-09")))
        assertNull(ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-04")))
        // El lunes 19 es el último día del plan: su ejecución cuenta aunque se apunte el miércoles 21.
        assertEquals(d("2026-01-19"), ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-21")))
        assertNull(ComprasAutomaticas.fechaEjecucion(lunes, d("2026-01-26")))

        // Sin día fijo, la ejecución es la de la semana (su lunes) si el plan estaba activo el día del apunte.
        val variable = plan("v", WORLD, "30.00", Plan.CUALQUIER_DIA, inicio = "2026-01-07", fin = "2026-01-20")
        assertNull(ComprasAutomaticas.fechaEjecucion(variable, d("2026-01-06")))
        assertEquals(d("2026-01-05"), ComprasAutomaticas.fechaEjecucion(variable, d("2026-01-07")))
        assertEquals(d("2026-01-19"), ComprasAutomaticas.fechaEjecucion(variable, d("2026-01-20")))
        assertNull(ComprasAutomaticas.fechaEjecucion(variable, d("2026-01-21")))
    }

    @Test
    fun participacionesCon6DecimalesRedondeandoMitadesHaciaArriba() {
        assertEquals(BigDecimal("33.333333"), ComprasAutomaticas.participaciones(BigDecimal("100"), BigDecimal("3")))
        assertEquals(BigDecimal("0.666667"), ComprasAutomaticas.participaciones(BigDecimal("2"), BigDecimal("3")))
        // 0,0000005 exacto: la mitad sube.
        assertEquals(BigDecimal("0.000001"), ComprasAutomaticas.participaciones(BigDecimal("0.01"), BigDecimal("20000")))
    }
}
