package es.carteraconjunta.core.precios

import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class PlanificadorPreciosTest {

    private fun d(texto: String) = LocalDate.parse(texto)

    private fun madrid(texto: String): Instant =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZoneId.of("Europe/Madrid")).toInstant()

    private fun fondo(n: Int, ticker: String = "ETF$n") =
        Fondo("XX000000000$n", ticker, "Fondo inventado $n", Indice.OTRO, null)

    private val a = fondo(1)
    private val b = fondo(2)
    private val c = fondo(3)
    private val e = fondo(4)

    private fun planificar(ultimas: Map<String, LocalDate>, ahora: String, presupuesto: Int = 10, fondos: List<Fondo> = listOf(a)) =
        PlanificadorPrecios.planificar(fondos, ultimas, madrid(ahora), presupuesto)

    @Test
    fun fondoNuevoCargaUnAnio() {
        val plan = planificar(emptyMap(), "2026-10-02T20:00")
        assertEquals(listOf(PeticionPrecios(a, d("2025-10-02"), d("2026-10-02"), cargaInicial = true)), plan.peticiones)
        assertTrue(plan.aplazados.isEmpty())
    }

    @Test
    fun fondoAlDiaNoPideNada() {
        val plan = planificar(mapOf(a.isin to d("2026-10-02")), "2026-10-03T11:00")
        assertTrue(plan.alDia)
    }

    @Test
    fun antesDelCierreNoPideElDiaDeHoy() {
        assertTrue(planificar(mapOf(a.isin to d("2026-10-01")), "2026-10-02T10:00").alDia)
        val tarde = planificar(mapOf(a.isin to d("2026-10-01")), "2026-10-02T19:00")
        assertEquals(listOf(PeticionPrecios(a, d("2026-10-02"), d("2026-10-02"), false)), tarde.peticiones)
    }

    @Test
    fun soloPideElTramoQueFalta() {
        val plan = planificar(mapOf(a.isin to d("2026-09-28")), "2026-10-02T19:00")
        assertEquals(listOf(PeticionPrecios(a, d("2026-09-29"), d("2026-10-02"), false)), plan.peticiones)
    }

    @Test
    fun finDeSemana() {
        // Domingo: falta el viernes; el sábado y el domingo no tienen cierre.
        val plan = planificar(mapOf(a.isin to d("2026-10-01")), "2026-10-04T12:00")
        assertEquals(listOf(PeticionPrecios(a, d("2026-10-02"), d("2026-10-02"), false)), plan.peticiones)
        assertTrue(planificar(mapOf(a.isin to d("2026-10-02")), "2026-10-05T09:00").alDia)
    }

    @Test
    fun festivo() {
        // Viernes Santo y Lunes de Pascua de 2026: el jueves 2 de abril sigue siendo el último cierre.
        assertTrue(planificar(mapOf(a.isin to d("2026-04-02")), "2026-04-06T20:00").alDia)
        val martes = planificar(mapOf(a.isin to d("2026-04-02")), "2026-04-07T19:00")
        assertEquals(listOf(PeticionPrecios(a, d("2026-04-07"), d("2026-04-07"), false)), martes.peticiones)
    }

    @Test
    fun presupuestoInsuficienteAplazaLoQueNoCabe() {
        val ultimas = mapOf(b.isin to d("2026-09-30"), c.isin to d("2026-09-21"), e.isin to d("2026-10-01"))
        val plan = planificar(ultimas, "2026-10-02T19:00", presupuesto = 2, fondos = listOf(e, b, c, a))

        // Primero el fondo sin precios y luego el más atrasado.
        assertEquals(listOf(a, c), plan.peticiones.map { it.fondo })
        assertEquals(listOf(b, e), plan.aplazados)
        assertFalse(plan.alDia)
    }

    @Test
    fun loAplazadoSeRecuperaOtroDia() {
        val fondos = listOf(a, b)
        val ultimas = mutableMapOf(a.isin to d("2026-09-30"), b.isin to d("2026-09-29"))
        val hoy = planificar(ultimas, "2026-10-02T19:00", presupuesto = 1, fondos = fondos)
        assertEquals(listOf(b), hoy.peticiones.map { it.fondo })
        hoy.peticiones.forEach { ultimas[it.fondo.isin] = it.hasta }

        // Al día siguiente, el fondo aplazado pide todo lo que le falta, sin huecos.
        val manana = planificar(ultimas, "2026-10-03T09:00", presupuesto = 1, fondos = fondos)
        assertEquals(listOf(PeticionPrecios(a, d("2026-10-01"), d("2026-10-02"), false)), manana.peticiones)
    }

    @Test
    fun repetirNoDuplica() {
        val fondos = listOf(a, b, c)
        val ultimas = mutableMapOf(b.isin to d("2026-09-25"))
        val primero = planificar(ultimas, "2026-10-02T19:00", fondos = fondos)
        assertEquals(primero, planificar(ultimas, "2026-10-02T19:00", fondos = fondos))

        primero.peticiones.forEach { ultimas[it.fondo.isin] = it.hasta }
        assertTrue(planificar(ultimas, "2026-10-02T21:00", fondos = fondos).alDia)
    }

    @Test
    fun nuncaPasaDeDiezLlamadas() {
        val muchos = (1..9).map { fondo(it) } + (10..14).map { Fondo("XX00000000$it", "ETF$it", "F$it", Indice.OTRO, null) }
        val plan = planificar(emptyMap(), "2026-10-02T19:00", presupuesto = 50, fondos = muchos)
        assertEquals(PlanificadorPrecios.LLAMADAS_MAXIMAS_DIA, plan.peticiones.size)
        assertEquals(4, plan.aplazados.size)
    }

    @Test
    fun sinPresupuestoNoPideNada() {
        val plan = planificar(emptyMap(), "2026-10-02T19:00", presupuesto = -3, fondos = listOf(a, b))
        assertTrue(plan.peticiones.isEmpty())
        assertEquals(listOf(a, b), plan.aplazados)
    }

    @Test
    fun ignoraFondosRepetidosYSinTicker() {
        val sinTicker = fondo(5, ticker = " ")
        val plan = planificar(emptyMap(), "2026-10-02T19:00", fondos = listOf(a, a.copy(nombre = "Repetido"), sinTicker))
        assertEquals(listOf(a), plan.peticiones.map { it.fondo })
        assertTrue(plan.aplazados.isEmpty())
    }

    @Test
    fun presupuestoRestante() {
        assertEquals(10, PlanificadorPrecios.presupuestoRestante(0))
        assertEquals(3, PlanificadorPrecios.presupuestoRestante(7))
        assertEquals(0, PlanificadorPrecios.presupuestoRestante(12))
    }

    @Test
    fun elContadorVaPorDiaUtc() {
        // 01:30 en Madrid (verano) son las 23:30 UTC del día anterior: cuenta para el cupo de ese día.
        assertEquals(d("2026-10-01"), PlanificadorPrecios.diaDelContador(madrid("2026-10-02T01:30")))
        assertEquals(d("2026-10-02"), PlanificadorPrecios.diaDelContador(madrid("2026-10-02T02:30")))
    }

    @Test
    fun unFondoPedidoSinCierreNuevoEsperaDosHoras() {
        val ultimas = mapOf(a.isin to d("2026-10-01"), b.isin to d("2026-10-01"))
        // A las 18:40 se pidió el ETF 1 y EODHD aún no tenía el cierre del día 2: hasta las 20:40 no se vuelve a pedir.
        val pedido = mapOf(a.isin to madrid("2026-10-02T18:40"))
        val luego = PlanificadorPrecios.planificar(listOf(a, b), ultimas, madrid("2026-10-02T19:30"), 10, pedido)
        assertEquals(listOf(b), luego.peticiones.map { it.fondo })
        // Y no se queda para otro día: no es un aplazado.
        assertTrue(luego.aplazados.isEmpty())
        val masTarde = PlanificadorPrecios.planificar(listOf(a, b), ultimas, madrid("2026-10-02T20:41"), 10, pedido)
        assertEquals(listOf(a, b), masTarde.peticiones.map { it.fondo })
        // La carga inicial de un fondo sin precios no espera.
        val nuevo = PlanificadorPrecios.planificar(listOf(a), emptyMap(), madrid("2026-10-02T19:30"), 10, pedido)
        assertTrue(nuevo.peticiones.single().cargaInicial)
    }
}
