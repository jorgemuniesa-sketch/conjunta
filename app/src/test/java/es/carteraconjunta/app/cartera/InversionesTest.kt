package es.carteraconjunta.app.cartera

import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.SP500
import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.WORLD
import es.carteraconjunta.app.cartera.BaseDePrueba.Companion.plan
import es.carteraconjunta.app.datos.db.AjusteCompartidoE
import es.carteraconjunta.app.datos.db.PlanE
import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.SavebackYRedondeos
import es.carteraconjunta.core.notificaciones.ConceptoPuesto
import es.carteraconjunta.core.notificaciones.FuenteNotificacion
import es.carteraconjunta.core.notificaciones.NotificacionLeida
import es.carteraconjunta.core.notificaciones.TipoNotificacion
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Precio
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InversionesTest {

    private val base = BaseDePrueba()
    private val repo = RepositorioInversiones(base.db, base.origen, base.ahora)
    private val cartera = RepositorioCartera(base.db, base.origen, base.ahora)
    private val precios = RepositorioPrecios(base.db, base.origen, base.ahora)
    private val dao = base.db.cartera()

    @Before
    fun preparar() = runTest {
        cartera.guardarFondo(WORLD)
        cartera.guardarFondo(SP500)
        base.cuenta("tr-p1", "p1")
        base.cuenta("tr-p2", "p2")
        // Plan inventado: 50 € de MSCI World los martes.
        cartera.guardarPlan(plan("plan-world", Persona.P1, WORLD.isin, 5000, 2, "2026-09-01"))
        precios.guardar(
            listOf(
                Precio(WORLD.isin, LocalDate.parse("2026-09-08"), BigDecimal("100"), FuentePrecio.EODHD),
                Precio(WORLD.isin, LocalDate.parse("2026-09-15"), BigDecimal("125"), FuentePrecio.EODHD),
            ),
        )
        base.movimiento("tr-p1", "m1", "2026-09-08", -5000)
        base.movimiento("tr-p1", "m2", "2026-09-15", -5000)
        base.movimiento("tr-p1", "m3", "2026-09-16", -2000)
    }

    @After
    fun cerrar() = base.close()

    @Test
    fun deduceLasComprasConElPlanYElCierreDelDia() = runTest {
        val cambios = repo.recalcular()
        assertEquals(3, cambios.comprasEscritas)
        val compras = dao.leerCompras().associateBy { it.movementId }
        assertEquals(WORLD.isin, compras.getValue("m1").isin)
        assertEquals("0.500000", compras.getValue("m1").shares)
        assertEquals("0.400000", compras.getValue("m2").shares)
        assertEquals("plan-world", compras.getValue("m2").planId)
        assertNull(compras.getValue("m3").isin)
        assertNull(compras.getValue("m3").shares)
        assertEquals("movil-a", compras.getValue("m1").origen)
    }

    @Test
    fun elSavebackYLosRedondeosVanAlEtfElegidoYLlegaIgualAlOtroMovil() = runTest {
        base.movimiento("tr-p1", "r1", "2026-09-15", -73, descripcion = "Redondeo del plan de inversión")
        val ajustes = base.db.ajustesCompartidos()
        val saveback = SavebackYRedondeos.Saveback(Persona.P1, LocalDate.parse("2026-09-15"), Dinero(1_500))
        ajustes.guardar(AjusteCompartidoE(saveback.id, "1500", 1, "movil-b"))
        // Sin elegir ETF, como siempre: el Saveback no entra y el redondeo queda sin asignar.
        repo.recalcular()
        assertNull(dao.compra("p1", saveback.compraId))
        assertNull(dao.compra("p1", "r1")!!.isin)

        ajustes.guardar(AjusteCompartidoE(SavebackYRedondeos.idEtf(Persona.P1), WORLD.isin, 2, "movil-b"))
        repo.recalcular()
        val sb = dao.compra("p1", saveback.compraId)!!
        assertEquals(WORLD.isin, sb.isin)
        assertEquals(0L, sb.amountCents)
        // 15 € al cierre de 125 €.
        assertEquals("0.120000", sb.shares)
        val r1 = dao.compra("p1", "r1")!!
        assertEquals(WORLD.isin, r1.isin)
        assertEquals("0.005840", r1.shares)
        assertEquals(CambiosInversiones(0, 0, 0), repo.recalcular())

        // Quitar el ajuste lo deja como estaba: el Saveback sale y el redondeo vuelve a estar sin asignar.
        ajustes.guardar(AjusteCompartidoE(SavebackYRedondeos.idEtf(Persona.P1), WORLD.isin, 3, "movil-b", borrado = true))
        repo.recalcular()
        assertTrue(dao.compra("p1", saveback.compraId)!!.borrado)
        assertNull(dao.compra("p1", "r1")!!.isin)
    }

    @Test
    fun soloSeApuntaElSavebackInvertidoDeQuienUsaElMovil() {
        val hora = java.time.ZonedDateTime.of(2026, 11, 2, 0, 30, 0, 0, java.time.ZoneId.of("Europe/Madrid")).toInstant().toEpochMilli()
        val leida = NotificacionLeida(FuenteNotificacion.TRADE_REPUBLIC, TipoNotificacion.SAVEBACK, Dinero(1_500), "EUR", null)
        // El día es el de Madrid (a las 0:30 del 2 de noviembre en Madrid aún es día 1 en UTC).
        assertEquals(
            SavebackYRedondeos.Saveback(Persona.P2, LocalDate.parse("2026-11-02"), Dinero(1_500)),
            SavebackApp.deNotificacion(leida, hora, Persona.P2),
        )
        assertNull(SavebackApp.deNotificacion(leida, hora, null))
        assertNull(SavebackApp.deNotificacion(leida.copy(moneda = "USD"), hora, Persona.P1))
        assertNull(SavebackApp.deNotificacion(leida.copy(fuente = FuenteNotificacion.GOOGLE_WALLET), hora, Persona.P1))
        assertNull(SavebackApp.deNotificacion(leida.copy(tipo = TipoNotificacion.PLAN), hora, Persona.P1))
    }

    @Test
    fun recalcularDosVecesNoEscribeNada() = runTest {
        repo.recalcular()
        val sellos = dao.leerCompras().associate { it.movementId to it.actualizadoEn }
        assertEquals(CambiosInversiones(0, 0, 0), repo.recalcular())
        assertEquals(sellos, dao.leerCompras().associate { it.movementId to it.actualizadoEn })
        assertEquals(3, base.contar("purchases"))
    }

    @Test
    fun laAsignacionAManoSeConservaYTomaPrecioCuandoLlega() = runTest {
        repo.recalcular()
        repo.asignarCompra(Persona.P1, "m3", SP500.isin)
        repo.recalcular()
        var m3 = dao.compra("p1", "m3")!!
        assertEquals(SP500.isin, m3.isin)
        assertEquals("manual", m3.assignedBy)
        assertNull(m3.shares)

        precios.guardar(listOf(Precio(SP500.isin, LocalDate.parse("2026-09-16"), BigDecimal("400"), FuentePrecio.EODHD)))
        repo.recalcular()
        m3 = dao.compra("p1", "m3")!!
        assertEquals("manual", m3.assignedBy)
        // Una compra suelta: 1 € es la comisión de Trade Republic y 19 € compran participaciones a 400 €.
        assertEquals("0.047500", m3.shares)
        assertEquals(2000L, m3.amountCents)
    }

    @Test
    fun dosPersonasConElMismoMovimientoTienenCadaUnaSuCompra() = runTest {
        // Trade Republic no da concepto: la misma inversión el mismo día tiene el mismo identificador en las dos cuentas.
        cartera.guardarPlan(plan("plan-world-p2", Persona.P2, WORLD.isin, 5000, 2, "2026-09-01"))
        base.movimiento("tr-p2", "m1", "2026-09-08", -5000)
        repo.recalcular()

        assertEquals("plan-world", dao.compra("p1", "m1")!!.planId)
        assertEquals("plan-world-p2", dao.compra("p2", "m1")!!.planId)
        assertEquals(4, base.contar("purchases", "borrado = 0"))

        // Antes la de una pisaba a la de la otra en cada recálculo, sin parar. Ahora el segundo no escribe nada.
        val otra = repo.recalcular()
        assertEquals(0, otra.comprasEscritas)
        assertEquals(0, otra.comprasBorradas)
        assertEquals(4, base.contar("purchases", "borrado = 0"))
    }

    @Test
    fun unaCompraQueDejaDeSerInversionSeBorra() = runTest {
        repo.recalcular()
        base.movimiento("tr-p1", "m3", "2026-09-16", -2000, categoria = "otros_gastos", descripcion = "Tienda inventada")
        val cambios = repo.recalcular()
        assertEquals(1, cambios.comprasBorradas)
        assertTrue(dao.compra("p1", "m3")!!.borrado)
        assertEquals(2, dao.leerCompras().size)
    }

    @Test
    fun comprasAnterioresAlPuntoDePartidaNoCuentan() = runTest {
        repo.recalcular()
        cartera.guardarParticipaciones(
            es.carteraconjunta.core.modelo.Participaciones(
                Persona.P1, WORLD.isin, BigDecimal("3"), BigDecimal("90"), LocalDate.parse("2026-09-10"),
                es.carteraconjunta.core.modelo.OrigenParticipaciones.CSV,
            ),
        )
        repo.recalcular()
        assertEquals(setOf("m2", "m3"), dao.leerCompras().map { it.movementId }.toSet())
    }

    @Test
    fun proponeUnPlanDetectadoUnaSolaVez() = runTest {
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha ->
            base.movimiento("tr-p2", "s$i", fecha, -2500, categoria = "otros_gastos")
        }
        assertEquals(1, repo.recalcular().planesPropuestos)
        val propuesto = dao.planesConBorrados().single { it.source == "detectado" }
        assertEquals("p2", propuesto.person)
        assertNull(propuesto.isin)
        assertEquals(2500, propuesto.amountCents)
        assertEquals(4, propuesto.weekday)
        assertEquals(0, repo.recalcular().planesPropuestos)
    }

    @Test
    fun elPlanPropuestoAntesDeOtroQueEmpiezaDespuesSeGuardaConSuFinYNoLeQuitaSusCompras() = runTest {
        // p2 da de alta su plan de 25 € los jueves con inicio el 24 de septiembre; los tres jueves anteriores ya
        // tenían la misma salida.
        cartera.guardarPlan(plan("plan-p2", Persona.P2, WORLD.isin, 2500, 4, "2026-09-24"))
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha ->
            base.movimiento("tr-p2", "s$i", fecha, -2500, categoria = "otros_gastos")
        }
        base.movimiento("tr-p2", "s3", "2026-09-24", -2500)
        assertEquals(1, repo.recalcular().planesPropuestos)
        val propuesto = dao.planesConBorrados().single { it.source == "detectado" }
        assertEquals("2026-09-03", propuesto.start)
        assertEquals("2026-09-23", propuesto.end)
        assertEquals("plan-p2", dao.compra("p2", "s3")!!.planId)
        // Con el plan propuesto ya guardado, la compra del plan dado de alta sigue siendo suya.
        assertEquals(CambiosInversiones(0, 0, 0), repo.recalcular())
        assertEquals("plan-p2", dao.compra("p2", "s3")!!.planId)
    }

    @Test
    fun lasEjecucionesAnterioresAlPuntoDePartidaNoProponenOtroPlan() = runTest {
        // El plan de los martes ya existe. Con el punto de partida en el 16 de septiembre, sus tres primeras salidas
        // no tienen compra, pero siguen siendo ejecuciones suyas: no hay ningún plan que proponer.
        base.movimiento("tr-p1", "m0", "2026-09-01", -5000)
        base.movimiento("tr-p1", "m4", "2026-09-22", -5000)
        cartera.guardarParticipaciones(
            es.carteraconjunta.core.modelo.Participaciones(
                Persona.P1, WORLD.isin, BigDecimal("3"), BigDecimal("90"), LocalDate.parse("2026-09-16"),
                es.carteraconjunta.core.modelo.OrigenParticipaciones.CSV,
            ),
        )
        assertEquals(0, repo.recalcular().planesPropuestos)
        assertEquals(listOf("m4"), dao.leerCompras().map { it.movementId })
        assertEquals("plan-world", dao.compra("p1", "m4")!!.planId)
        assertEquals(0, base.contar("plans", "source = 'detectado'"))
    }

    @Test
    fun unPlanDetectadoQueDejaDeEjecutarseTermina() = runTest {
        // p2 tiene un plan detectado de 25 € los jueves; sus salidas paran tras el 17 de septiembre y el banco se lee el
        // 23 de octubre. El plan de los martes de p1, dado de alta a mano, también lleva semanas sin salida: ese no se toca.
        dao.guardarPlanes(listOf(PlanE("detectado-p2", "p2", WORLD.isin, 2500, 4, "2026-09-03", null, "detectado", 1, "pruebas")))
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha -> base.movimiento("tr-p2", "s$i", fecha, -2500) }
        base.leida("tr-p1", java.time.Instant.parse("2026-10-23T08:00:00Z"))
        base.leida("tr-p2", java.time.Instant.parse("2026-10-23T08:00:00Z"))

        assertEquals(1, repo.recalcular().planesTerminados)
        val planes = dao.planesConBorrados().associateBy { it.id }
        assertEquals("2026-09-17", planes.getValue("detectado-p2").end)
        assertNull(planes.getValue("plan-world").end)
        // Repetir no cambia nada.
        assertEquals(0, repo.recalcular().planesTerminados)

        // Terminar a mano el de p1, como hace «Terminarlo» en Cartera.
        repo.terminarPlan("plan-world", LocalDate.parse("2026-09-15"))
        assertEquals("2026-09-15", dao.planesConBorrados().single { it.id == "plan-world" }.end)
    }

    @Test
    fun unPlanConUnOrigenQueNoSeConoceSigueDandoSusCompras() = runTest {
        // Las categorías cuentan ese plan (RepositorioMovimientos lo lee igual): las compras también.
        dao.guardarPlanes(listOf(PlanE("plan-raro", "p1", SP500.isin, 2000, 3, "2026-09-01", null, "de-otra-version", 1, "pruebas")))
        repo.recalcular()
        assertEquals("plan-raro", dao.compra("p1", "m3")!!.planId)
        assertEquals(SP500.isin, dao.compra("p1", "m3")!!.isin)
    }

    @Test
    fun unPlanDescartadoNoSeVuelveAProponer() = runTest {
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha ->
            base.movimiento("tr-p2", "s$i", fecha, -2500, categoria = "otros_gastos")
        }
        repo.recalcular()
        val id = dao.planesConBorrados().single { it.source == "detectado" }.id
        repo.descartarPlan(id)
        assertEquals(1, base.contar("plan_rejections", "id = '$id'"))
        assertTrue(base.db.planes().buscar(id)!!.borrado)
        assertEquals(0, repo.recalcular().planesPropuestos)
        assertEquals(1, base.contar("plans", "source = 'detectado'"))
    }

    @Test
    fun elegirElEtfConvierteElPlanDetectadoEnActivo() = runTest {
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha ->
            base.movimiento("tr-p2", "s$i", fecha, -2500, categoria = "inversion")
        }
        repo.recalcular()
        val id = dao.planesConBorrados().single { it.source == "detectado" }.id
        repo.aceptarPlan(id, WORLD.isin)
        assertEquals(WORLD.isin, base.db.planes().buscar(id)!!.isin)
        repo.recalcular()
        // Las salidas de ese plan ya son compras de MSCI World.
        val deP2 = dao.leerCompras().filter { it.person == "p2" }
        assertEquals(3, deP2.size)
        assertTrue(deP2.all { it.isin == WORLD.isin && it.planId == id })
    }

    @Test
    fun unaCompraConIsinEnElConceptoVaSolaASuEtfConSusCifras() = runTest {
        // 3 × 512,40 = 1.537,20 € y el euro de comisión de una compra suelta.
        base.movimiento("tr-p1", "m5", "2026-09-17", -153_820, descripcion = "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR")
        repo.recalcular()
        val m5 = dao.compra("p1", "m5")!!
        assertEquals(SP500.isin, m5.isin)
        assertEquals("plan", m5.assignedBy)
        assertNull(m5.planId)
        assertEquals("3.000000", m5.shares)
        assertEquals("512.40", m5.price)
        assertEquals("2026-09-17", m5.priceDate)
    }

    @Test
    fun loElegidoAManoGanaAlConcepto() = runTest {
        base.movimiento("tr-p1", "m5", "2026-09-17", -2600, descripcion = "Compra IE00B5BMR087")
        repo.recalcular()
        repo.asignarCompra(Persona.P1, "m5", WORLD.isin)
        repo.recalcular()
        assertEquals(WORLD.isin, dao.compra("p1", "m5")!!.isin)
        assertEquals("manual", dao.compra("p1", "m5")!!.assignedBy)
    }

    @Test
    fun unPlanDetectadoConIsinEnSuConceptoSeDaDeAltaConEseEtf() = runTest {
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha ->
            base.movimiento("tr-p2", "s$i", fecha, -2500, descripcion = "Savings plan execution IE00B5BMR087 iShares Core S&P 500")
        }
        val cambios = repo.recalcular()
        // Lo dicen los conceptos: no hay nada que proponer ni que elegir.
        assertEquals(1, cambios.planesPorConcepto)
        assertEquals(0, cambios.planesPropuestos)
        val plan = dao.planesConBorrados().single { it.source == "detectado" }
        assertEquals(SP500.isin, plan.isin)
        // Sus ejecuciones son del plan, sin comisión, y las siguientes sin concepto también irán al S&P 500.
        val deP2 = dao.leerCompras().filter { it.person == "p2" }
        assertTrue(deP2.all { it.isin == SP500.isin && it.planId == plan.id })
        base.movimiento("tr-p2", "s3", "2026-09-24", -2500)
        repo.recalcular()
        assertEquals(SP500.isin, dao.compra("p2", "s3")!!.isin)
        assertEquals(CambiosInversiones(0, 0, 0, 0), repo.recalcular())
    }

    @Test
    fun alCambiarElPlanEnTradeRepublicLaAppCambiaSola() = runTest {
        // Benito pone 25 € a la semana en el S&P 500, dados de alta a mano, y en octubre los sube a 35 €.
        cartera.guardarPlan(plan("plan-sp", Persona.P2, SP500.isin, 2500, 0, "2026-09-01"))
        val concepto = "Plan de inversión · IE00B5BMR087 Core S&P 500 USD (Acc)"
        listOf("2026-09-15", "2026-09-24").forEach { base.movimiento("tr-p2", "s$it", it, -2500, descripcion = concepto) }
        repo.recalcular()
        base.movimiento("tr-p2", "n1", "2026-09-30", -3500, descripcion = concepto)
        base.leida("tr-p2", java.time.Instant.parse("2026-09-30T18:00:00Z"))
        val primera = repo.recalcular()
        assertEquals(1, primera.planesPorConcepto)
        // La semana aún no ha acabado: el de antes podría ejecutarse todavía.
        assertEquals(0, primera.planesTerminados)
        base.leida("tr-p2", java.time.Instant.parse("2026-10-06T18:00:00Z"))
        assertEquals(1, repo.recalcular().planesTerminados)
        val planes = dao.planesConBorrados().filter { it.person == "p2" }.associateBy { it.amountCents }
        assertEquals("2026-09-21", planes.getValue(2500).end)
        assertEquals("2026-09-30" to null, planes.getValue(3500).let { it.start to it.end })
        assertEquals(planes.getValue(3500).id, dao.compra("p2", "n1")!!.planId)
        assertEquals(CambiosInversiones(0, 0, 0, 0), repo.recalcular())
    }

    @Test
    fun unPlanApuntadoConUnDiaQueNoEsPasaACualquierDiaSinContarseDosVeces() = runTest {
        cartera.guardarPlan(plan("plan-sp", Persona.P2, SP500.isin, 2500, 1, "2026-09-01"))
        base.movimiento("tr-p2", "s1", "2026-09-07", -2500)
        base.movimiento("tr-p2", "s2", "2026-09-18", -2500, descripcion = "Plan de inversión · IE00B5BMR087")
        assertEquals(1, repo.recalcular().planesPorConcepto)
        val planes = dao.planesConBorrados().filter { it.person == "p2" && !it.borrado }
        assertEquals("2026-09-17", planes.single { it.id == "plan-sp" }.end)
        assertEquals(listOf(0 to "2026-09-18"), planes.filter { it.end == null }.map { it.weekday to it.start })
        assertEquals("plan-sp", dao.compra("p2", "s1")!!.planId)
        assertEquals(CambiosInversiones(0, 0, 0, 0), repo.recalcular())
    }

    @Test
    fun laCompraEsDelDiaEnQueAvisoTradeRepublic() = runTest {
        // Sin plan de día fijo: el aviso llegó el martes 15 (cierre de 125 €) y el banco lo apuntó el jueves 17.
        precios.guardar(listOf(Precio(WORLD.isin, LocalDate.parse("2026-09-17"), BigDecimal("50"), FuentePrecio.EODHD)))
        base.movimiento("tr-p2", "a1", "2026-09-17", -2500, descripcion = "Plan de inversión · IE00B4L5Y983")
        val puesto = ConceptoPuesto("Plan de inversión · IE00B4L5Y983", java.time.Instant.parse("2026-09-15T08:30:00Z").toEpochMilli(), "trade_republic", "plan")
        base.db.ajustesCompartidos().guardar(AjusteCompartidoE(ConceptoPuesto.id("tr-p2", "a1"), puesto.aTexto(), 1, "movil-b"))
        repo.recalcular()
        val compra = dao.compra("p2", "a1")!!
        assertEquals("2026-09-15", compra.date)
        assertEquals("0.200000", compra.shares)
    }

    @Test
    fun conUnSoloEtfYNingunOtroPlanElPlanDetectadoVaAEse() = runTest {
        cartera.guardarParticipaciones(
            es.carteraconjunta.core.modelo.Participaciones(
                Persona.P2, WORLD.isin, BigDecimal("4"), BigDecimal("90"), LocalDate.parse("2026-09-01"),
                es.carteraconjunta.core.modelo.OrigenParticipaciones.MANUAL,
            ),
        )
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha -> base.movimiento("tr-p2", "s$i", fecha, -2500) }
        assertEquals(1, repo.recalcular().planesConEtf)
        assertEquals(WORLD.isin, dao.planesConBorrados().single { it.source == "detectado" }.isin)
        assertTrue(dao.leerCompras().filter { it.person == "p2" }.all { it.isin == WORLD.isin })
    }

    @Test
    fun conOtroPlanYaConEtfYSinCuadresElPlanDetectadoSigueEsperando() = runTest {
        // p1 ya tiene el plan de los martes del World: el plan nuevo puede ser de otro ETF que aún no está en Cartera.
        listOf("2026-09-03", "2026-09-10", "2026-09-17").forEachIndexed { i, fecha -> base.movimiento("tr-p1", "s$i", fecha, -2500) }
        val cambios = repo.recalcular()
        assertEquals(1, cambios.planesPropuestos)
        assertEquals(0, cambios.planesConEtf)
        assertNull(dao.planesConBorrados().single { it.source == "detectado" }.isin)
    }

    @Test
    fun unEtfQueSeDaDeAltaDespuesRecogeLasComprasQueLoNombran() = runTest {
        base.movimiento("tr-p1", "m5", "2026-09-17", -3001, descripcion = "Kauf VWCE")
        repo.recalcular()
        assertNull(dao.compra("p1", "m5")!!.isin)
        val todoElMundo = es.carteraconjunta.core.modelo.Fondo(
            "IE00BK5BQT80", "VWCE", "FTSE All-World inventado", es.carteraconjunta.core.modelo.Indice.WORLD, BigDecimal("0.22"),
        )
        cartera.guardarFondo(todoElMundo)
        repo.recalcular()
        assertEquals(todoElMundo.isin, dao.compra("p1", "m5")!!.isin)
    }

    /**
     * El CSV de Trade Republic pone nombre también a los planes de hace meses: quedan como planes que ya acabaron, sin tocar
     * el que está en marcha, y repetirlo no cambia nada.
     */
    @Test
    fun losPlanesAntiguosDelCsvNoCambianElDeAhora() = runTest {
        base.leida("tr-p1", java.time.Instant.parse("2026-09-17T08:00:00Z"))
        val lunes = (0L..7L).map { LocalDate.parse("2026-03-02").plusWeeks(it) }
        lunes.forEachIndexed { i, dia -> base.movimiento("tr-p1", "v$i", dia.plusDays(1).toString(), -2500) }
        val csv = "date,category,type,name,symbol,shares,price,amount,description,transaction_id\n" + (
            lunes.mapIndexed { i, dia -> "$dia,TRADING,BUY,S&P 500 inventado,${SP500.isin},0.05,500,-25.00,Savings plan execution ${SP500.isin},v-$i" } +
                listOf("2026-09-08" to "0.5,100", "2026-09-15" to "0.4,125").map { (dia, cifras) -> "$dia,TRADING,BUY,World,${WORLD.isin},$cifras,-50.00,Savings plan execution ${WORLD.isin},w-$dia" }
            ).joinToString("\n")
        val resumen = ImportadorCsv(base.db, base.origen, base.ahora).importar(csv, Persona.P1, "todo.csv")
        assertEquals(10, resumen.movimientosCompletados)

        repo.recalcular()
        val planes = dao.planesConBorrados().filterNot { it.borrado }.mapNotNull { it.aModelo() }
        val actual = planes.single { it.isin == WORLD.isin }
        assertEquals("plan-world", actual.id)
        assertNull(actual.fin)
        // El de marzo y abril ya acabó: ni lo espera nadie ni lo cuenta la proyección.
        assertTrue(planes.filter { it.isin == SP500.isin }.all { it.fin != null && it.fin!! < LocalDate.parse("2026-05-01") })
        // Las participaciones son las del CSV, y ninguna compra se cuenta otra vez.
        val partida = dao.participaciones().mapNotNull { it.aModelo() }.associateBy { it.isin }
        assertEquals(0, BigDecimal("0.9").compareTo(partida.getValue(WORLD.isin).participaciones))
        assertEquals(0, BigDecimal("0.4").compareTo(partida.getValue(SP500.isin).participaciones))
        val otra = repo.recalcular()
        assertEquals(0, otra.planesPorConcepto + otra.planesTerminados + otra.planesPropuestos + otra.comprasEscritas)
    }
}
