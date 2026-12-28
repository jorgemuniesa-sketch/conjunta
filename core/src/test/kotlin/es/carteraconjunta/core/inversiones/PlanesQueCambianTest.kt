package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Planes sin día fijo, varios del mismo importe y planes que cambian, con lo que dicen las notificaciones. Los ETF
 * existen; los importes y las fechas son inventados.
 */
class PlanesQueCambianTest {

    private val small = "IE00BF4RFH31"
    private val em = "IE00BKM4GZ66"
    private val fondos = listOf(
        Fondo(SP500, "SXR8", "iShares Core S&P 500 UCITS ETF USD (Acc)", Indice.SP500, null),
        Fondo(WORLD, "EUNL", "iShares Core MSCI World UCITS ETF USD (Acc)", Indice.WORLD, null),
        Fondo(small, "IUSN", "iShares MSCI World Small Cap UCITS ETF USD (Acc)", Indice.OTRO, null),
        Fondo(em, "IS3N", "iShares Core MSCI EM IMI UCITS ETF USD (Acc)", Indice.EM, null),
    )
    private val nombres = mapOf(
        SP500 to "Core S&P 500 USD (Acc)", WORLD to "Core MSCI World USD (Acc)",
        small to "MSCI World Small Cap USD (Acc)", em to "Core MSCI EM IMI USD (Acc)",
    )

    /** Una salida con el concepto que le pone su notificación. */
    private fun dicha(id: String, fecha: String, importe: String, isin: String) =
        mov(id, fecha, importe, descripcion = "Plan de inversión · " + nombres.getValue(isin))

    // Tres planes sin día fijo, dos del mismo importe.
    private val planes = listOf(
        plan("a-small", small, "25.00", 0, inicio = "2027-01-04"),
        plan("b-sp", SP500, "25.00", 0, inicio = "2027-01-04"),
        plan("c-world", WORLD, "45.00", 0, inicio = "2027-01-04"),
    )

    private fun deducir(movs: List<Movimiento>, planes: List<Plan> = this.planes, avisados: Map<String, LocalDate> = emptyMap(), hist: HistoricoPrecios = HistoricoPrecios.VACIO) =
        ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movs, emptyList(), planes, hist, fondos = fondos, diasAvisados = avisados).associateBy { it.movimientoId }

    @Test
    fun conDosPlanesDelMismoImporteCadaSalidaVaASuEtf() {
        val c = deducir(listOf(dicha("m1", "2027-01-05", "-25.00", SP500), dicha("m2", "2027-01-07", "-25.00", small), dicha("m3", "2027-01-05", "-45.00", WORLD)))
        assertEquals(listOf(SP500, small, WORLD), listOf("m1", "m2", "m3").map { c.getValue(it).isin })
        assertEquals(listOf("b-sp", "a-small", "c-world"), listOf("m1", "m2", "m3").map { c.getValue(it).planId })
    }

    @Test
    fun siSoloUnaTieneNotificacionLaOtraVaAlOtroEtf() {
        // Sin mirar el concepto, la primera se llevaba el plan del Small Cap y la segunda, el del S&P 500: dos veces el mismo.
        val c = deducir(listOf(dicha("m1", "2027-01-05", "-25.00", SP500), mov("m2", "2027-01-07", "-25.00")))
        assertEquals(SP500, c.getValue("m1").isin)
        assertEquals(small, c.getValue("m2").isin)
        val alReves = deducir(listOf(mov("m1", "2027-01-05", "-25.00"), dicha("m2", "2027-01-07", "-25.00", small)))
        assertEquals(SP500, alReves.getValue("m1").isin)
        assertEquals(small, alReves.getValue("m2").isin)
    }

    @Test
    fun sinNotificacionesLosImportesBastan() {
        val c = deducir(listOf(mov("m1", "2027-01-05", "-25.00"), mov("m2", "2027-01-06", "-45.00"), mov("m3", "2027-01-08", "-25.00")))
        assertEquals(WORLD, c.getValue("m2").isin)
        assertEquals(setOf(small, SP500), setOf(c.getValue("m1").isin, c.getValue("m3").isin))
    }

    @Test
    fun unPagoDelMismoImporteNoLeQuitaElPlanALaQueLoDice() {
        // Un pago de 45 € sin texto el lunes y la ejecución de verdad el jueves.
        val movs = listOf(mov("pago", "2027-01-04", "-45.00"), dicha("m1", "2027-01-07", "-45.00", WORLD))
        assertEquals(mapOf("m1" to "c-world"), ComprasAutomaticas.repartir(movs, planes) { it.id }.mapValues { it.value.id })
    }

    @Test
    fun elDiaDeLaCompraEsElDeLaNotificacion() {
        // Compra el miércoles 6 a 100 € y el banco la apunta el viernes 8, con otro cierre.
        val hist = precios(precio(WORLD, "2027-01-06", "100"), precio(WORLD, "2027-01-08", "90"))
        val m = listOf(dicha("m1", "2027-01-08", "-45.00", WORLD))
        val c = deducir(m, avisados = mapOf("m1" to d("2027-01-06")), hist = hist).getValue("m1")
        assertEquals(d("2027-01-06"), c.fecha)
        assertEquals(BigDecimal("0.450000"), c.participaciones)
        // Sin aviso, o con uno que no puede ser de ella, la fecha del apunte.
        assertEquals(d("2027-01-08"), deducir(m, hist = hist).getValue("m1").fecha)
        assertEquals(d("2027-01-08"), deducir(m, avisados = mapOf("m1" to d("2026-12-20")), hist = hist).getValue("m1").fecha)
        assertEquals(d("2027-01-08"), deducir(m, avisados = mapOf("m1" to d("2027-01-09")), hist = hist).getValue("m1").fecha)
    }

    @Test
    fun loCompradoElDiaDeLaPartidaNoSeCuentaDosVecesAunqueSeApunteDespues() {
        val partida = listOf(partida(WORLD, "10", "90", "2027-01-06"))
        fun compras(avisados: Map<String, LocalDate>) = ComprasAutomaticas.deducir(
            Persona.P1, CUENTAS, listOf(dicha("m1", "2027-01-07", "-45.00", WORLD)), partida, planes, HistoricoPrecios.VACIO,
            fondos = fondos, diasAvisados = avisados,
        )
        assertEquals(1, compras(emptyMap()).size)
        assertTrue(compras(mapOf("m1" to d("2027-01-06"))).isEmpty())
    }

    @Test
    fun unEtfQueNoEstaEnCarteraNoVaAlDelPlanDelMismoImporte() {
        // 45 € al All-World, que nadie ha dado de alta: no es el World aunque el importe sea el de su plan.
        val m = mov("m1", "2027-01-05", "-45.00", descripcion = "Plan de inversión · FTSE All-World USD (Acc)")
        assertNull(deducir(listOf(m)).getValue("m1").isin)
        // Un nombre que no se reconoce no contradice al plan.
        val sinSaber = mov("m1", "2027-01-05", "-45.00", descripcion = "Plan de inversión · Mundo entero")
        assertEquals(WORLD, deducir(listOf(sinSaber)).getValue("m1").isin)
    }

    // ---- Planes que se dan de alta solos ----

    private val leidas = CUENTAS.map { if (it.esTradeRepublic) it.copy(ultimaLectura = Instant.parse("2027-02-01T08:00:00Z")) else it }

    private fun nuevos(movs: List<Movimiento>, planes: List<Plan>, compras: List<Compra> = emptyList()) =
        PlanesPorConcepto.proponer(Persona.P1, CUENTAS, movs, planes, compras, fondos, fondos.filter { f -> planes.any { it.isin == f.isin } }).map { it.plan }

    @Test
    fun alCambiarElImporteElPlanNuevoSaleConLaPrimeraEjecucion() {
        // El World pasa de 45 a 60 € el miércoles 20.
        val movs = listOf(dicha("m1", "2027-01-05", "-45.00", WORLD), dicha("m2", "2027-01-13", "-45.00", WORLD), dicha("m3", "2027-01-20", "-60.00", WORLD))
        val nuevo = nuevos(movs, planes).single()
        assertEquals(WORLD, nuevo.isin)
        assertEquals(6_000L, nuevo.importe.centimos)
        assertEquals(d("2027-01-20"), nuevo.inicio)
        assertEquals(Plan.CUALQUIER_DIA, nuevo.diaSemana)
        assertEquals(OrigenPlan.DETECTADO, nuevo.origen)
        // Dado de alta, no se propone otra vez.
        assertTrue(nuevos(movs, planes + nuevo).isEmpty())
        // Y el de antes termina en cuanto falta una semana ya leída, sin esperar a tres.
        val parado = PlanesParados.buscar(leidas, movs, planes + nuevo, emptyList(), fondos).single { it.plan.id == "c-world" }
        assertEquals(nuevo.id, parado.sustituto?.id)
        assertEquals(d("2027-01-11"), parado.fin)
        assertEquals(d("2027-01-18"), parado.sinSalida.first())
    }

    @Test
    fun alCambiarDeEtfConElMismoImporteTambien() {
        // Los 25 € del S&P 500 pasan a mercados emergentes, que ya está en Cartera por la otra persona.
        val sp = planes.filter { it.id == "b-sp" }
        val movs = listOf(dicha("m1", "2027-01-05", "-25.00", SP500), dicha("m2", "2027-01-13", "-25.00", em), dicha("m3", "2027-01-19", "-25.00", em))
        val nuevo = nuevos(movs, sp).single()
        assertEquals(em, nuevo.isin)
        assertEquals(d("2027-01-13"), nuevo.inicio)
        // El plan de antes no se queda con las salidas del nuevo y termina.
        val parado = PlanesParados.buscar(leidas, movs, sp + nuevo, emptyList(), fondos).single()
        assertEquals("b-sp" to nuevo.id, parado.plan.id to parado.sustituto?.id)
        assertEquals(d("2027-01-04"), parado.fin)
    }

    @Test
    fun unPlanNuevoSaleConLaSegundaSemanaSeguida() {
        val una = listOf(dicha("m1", "2027-01-05", "-15.00", em))
        assertTrue(nuevos(una, planes).isEmpty())
        // Un mes después no es semanal.
        assertTrue(nuevos(una + dicha("m2", "2027-02-05", "-15.00", em), planes).isEmpty())
        val nuevo = nuevos(una + dicha("m2", "2027-01-14", "-15.00", em), planes).single()
        assertEquals(d("2027-01-05"), nuevo.inicio)
        assertEquals(em, nuevo.isin)
    }

    @Test
    fun elMismoPlanApuntadoConOtroDiaPasaANoTenerDiaFijo() {
        // Apuntado de los lunes; Trade Republic lo ejecuta el lunes 4 y, la semana siguiente, el viernes 15.
        val lunes = plan("lunes", WORLD, "45.00", 1, inicio = "2026-12-01")
        val movs = listOf(dicha("m1", "2027-01-04", "-45.00", WORLD), dicha("m2", "2027-01-15", "-45.00", WORLD))
        fun nuevos(vararg planes: Plan) = PlanesPorConcepto.proponer(Persona.P1, CUENTAS, movs, planes.toList(), emptyList(), fondos, fondos)
        val nuevo = nuevos(lunes).single()
        assertEquals(d("2027-01-15"), nuevo.plan.inicio)
        assertEquals(Plan.CUALQUIER_DIA, nuevo.plan.diaSemana)
        assertEquals("lunes", nuevo.enLugarDe?.id)
        // Terminado el de los lunes la víspera, no se propone nada más y no se cuentan los dos.
        assertTrue(nuevos(lunes.copy(fin = d("2027-01-14")), nuevo.plan).isEmpty())
    }

    @Test
    fun loQueYaEsDeUnPlanOSeEligioAManoNoDaDeAltaNada() {
        val movs = listOf(dicha("m1", "2027-01-05", "-45.00", WORLD), dicha("m2", "2027-01-13", "-45.00", WORLD))
        assertTrue(nuevos(movs, planes).isEmpty())
        val sueltas = listOf(dicha("m1", "2027-01-05", "-15.00", em), dicha("m2", "2027-01-13", "-15.00", em))
        val aMano = sueltas.map { Datos.compra(it.id, it.fecha.toString(), "15.00", SP500, null, asignadaPor = es.carteraconjunta.core.modelo.AsignacionCompra.MANUAL) }
        assertTrue(nuevos(sueltas, planes, aMano).isEmpty())
        // Una compra suelta no es un plan.
        val compras = listOf("2027-01-05", "2027-01-13").mapIndexed { i, f -> mov("s$i", f, "-15.00", descripcion = "Compra de valores · Core MSCI EM IMI USD (Acc)") }
        assertTrue(nuevos(compras, planes).isEmpty())
    }

    @Test
    fun elPlanNuevoNoPisaUnoIgualQueEmpiezaDespues() {
        val movs = listOf(dicha("m1", "2026-12-15", "-45.00", WORLD), dicha("m2", "2026-12-22", "-45.00", WORLD))
        assertEquals(d("2027-01-03"), nuevos(movs, planes).single().fin)
    }

    // ---- Lo de cada semana ----

    private fun semanal(planes: List<Plan>, movs: List<Movimiento> = emptyList(), hoy: String = "2026-12-28") =
        AportacionSemanal.de(Persona.P1, planes, CUENTAS, movs, d(hoy))

    @Test
    fun loDeCadaSemanaSaleDeLosPlanes() {
        // Los de ahora terminan el domingo y los nuevos empiezan el lunes: cuentan los nuevos, no los dos.
        val viejos = listOf(plan("v", WORLD, "80.00", 5, inicio = "2026-07-03", fin = "2027-01-03"))
        assertEquals(AportacionSemanal(Datos.euros("95.00"), AportacionSemanal.Origen.PLANES), semanal(viejos + planes))
        assertEquals(Datos.euros("80.00"), semanal(viejos).importe)
        // Si uno sigue y otro empieza la semana que viene, los dos.
        assertEquals(Datos.euros("95.00"), semanal(planes, hoy = "2027-01-10").importe)
        // Los de la otra persona no son suyos.
        assertEquals(AportacionSemanal.Origen.NADA, semanal(listOf(plan("x", WORLD, "80.00", 5, persona = Persona.P2))).de)
    }

    @Test
    fun sinPlanesEsLoHabitualDeLasUltimasSemanas() {
        val semanas = (1L..8L).map { d("2026-12-30").minusWeeks(it) }
        val movs = semanas.map { mov("m$it", it.toString(), "-90.00") }
        assertEquals(AportacionSemanal(Datos.euros("90.00"), AportacionSemanal.Origen.COMPRAS), semanal(emptyList(), movs))
        // Una compra grande suelta no es lo de cada semana, ni lo de la semana en curso.
        val conGrande = movs + mov("grande", "2026-12-09", "-3000.00") + mov("hoy", "2026-12-28", "-500.00")
        assertEquals(Datos.euros("90.00"), semanal(emptyList(), conGrande).importe)
        // Con menos de la mitad de las semanas no hay nada habitual.
        assertEquals(AportacionSemanal.Origen.NADA, semanal(emptyList(), movs.take(3)).de)
    }

    @Test
    fun alMesSonCincuentaYDosSemanasEntreDoce() {
        assertEquals(Datos.euros("433.33"), AportacionSemanal.alMes(Datos.euros("100.00")))
        assertEquals(Datos.euros("0.00"), AportacionSemanal.alMes(Datos.euros("0.00")))
    }
}
