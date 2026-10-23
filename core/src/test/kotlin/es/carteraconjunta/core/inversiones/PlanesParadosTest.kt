package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.suma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/**
 * Planes que dejan de ejecutarse. Datos inventados: Luis tiene dos planes de 30 € los viernes desde el 3 de julio de 2026,
 * uno del S&P 500 y otro del World, que Trade Republic ejecuta a la vez; el 2 de octubre pausa uno de los dos.
 */
class PlanesParadosTest {

    private val sp = plan("a-sp", SP500, "30.00", 5, inicio = "2026-07-03").copy(origen = OrigenPlan.DETECTADO)
    private val world = plan("b-world", WORLD, "30.00", 5, inicio = "2026-07-03").copy(origen = OrigenPlan.DETECTADO)

    private fun viernes(desde: String, hasta: String): List<LocalDate> =
        generateSequence(d(desde)) { it.plusWeeks(1) }.takeWhile { !it.isAfter(d(hasta)) }.toList()

    /** Dos salidas cada viernes hasta el 25 de septiembre y una desde el 2 de octubre hasta [ultimo]. */
    private fun salidas(ultimo: String = "2026-10-16"): List<Movimiento> =
        viernes("2026-07-03", "2026-09-25").flatMap { listOf(mov("x$it", it.toString(), "-30.00"), mov("y$it", it.toString(), "-30.00")) } +
            viernes("2026-10-02", ultimo).map { mov("x$it", it.toString(), "-30.00") }

    private fun leidas(cuando: String?): List<Cuenta> =
        CUENTAS.map { if (it.esTradeRepublic) it.copy(ultimaLectura = cuando?.let { c -> Instant.parse(c) }) else it }

    private fun buscar(movimientos: List<Movimiento>, planes: List<Plan>, lectura: String? = "2026-10-23T08:00:00Z") =
        PlanesParados.buscar(leidas(lectura), movimientos, planes, emptyList())

    @Test
    fun conDosPlanesIgualesYSalidasParaUnoSeParaElSegundo() {
        val parado = buscar(salidas(), listOf(world, sp)).single()
        // Las salidas van al primero por inicio e id (el del S&P 500): el que deja de llevarse salidas es el del World.
        assertEquals("b-world", parado.plan.id)
        assertEquals(d("2026-09-25"), parado.fin)
        assertEquals(listOf(d("2026-10-02"), d("2026-10-09"), d("2026-10-16")), parado.sinSalida)
        assertEquals("a-sp", parado.sigue?.id)
    }

    @Test
    fun terminadoElPlanParadoLasSalidasYaNoVanASuEtfNiCuentaEnLaProyeccion() {
        val terminado = world.copy(fin = d("2026-09-25"))
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, salidas(), emptyList(), listOf(sp, terminado), HistoricoPrecios.VACIO)
        val deOctubre = compras.filter { it.fecha >= d("2026-10-01") }
        assertEquals(listOf(SP500, SP500, SP500), deOctubre.map { it.isin })
        // Lo que aportan cada semana los planes activos hoy: 30 €, no 60 €.
        val hoy = d("2026-10-23")
        assertEquals(Datos.euros("30.00"), listOf(sp, terminado).filter { it.activoEn(hoy) }.map { it.importe }.suma())
        // Y ya no sale como parado.
        assertTrue(buscar(salidas(), listOf(sp, terminado)).isEmpty())
    }

    @Test
    fun hacenFaltaTresEjecucionesYaLeidas() {
        // El lunes 19 aún se podía apuntar la del viernes 16: con la lectura de ese día solo van dos sin salida.
        assertTrue(buscar(salidas(), listOf(world, sp), lectura = "2026-10-19T18:00:00Z").isEmpty())
        // Con la lectura del martes 20, tres.
        assertEquals(1, buscar(salidas(), listOf(world, sp), lectura = "2026-10-20T08:00:00Z").size)
    }

    @Test
    fun sinLecturaDelBancoNoSeParaNada() {
        // Una conexión caducada no trae movimientos: eso no es un plan parado.
        assertTrue(buscar(salidas(), listOf(world, sp), lectura = null).isEmpty())
    }

    @Test
    fun unPlanSoloQueSigueEjecutandoseNoSePara() {
        val solo = viernes("2026-07-03", "2026-10-16").map { mov("x$it", it.toString(), "-30.00") }
        assertTrue(buscar(solo, listOf(sp)).isEmpty())
        // Pausado desde el 2 de octubre: su fin es el 25 de septiembre, y no hay otro que siga.
        val pausado = buscar(solo.filter { it.fecha < d("2026-10-01") }, listOf(sp)).single()
        assertEquals(d("2026-09-25"), pausado.fin)
        assertEquals(null, pausado.sigue)
    }

    @Test
    fun unPlanConFinOSinNingunaSalidaNoSeMira() {
        val nuevo = plan("nuevo", WORLD, "45.00", 2, inicio = "2026-09-01")
        assertTrue(buscar(salidas(), listOf(sp, world.copy(fin = d("2026-12-31")), nuevo)).isEmpty())
    }
}
