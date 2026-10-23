package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * La ejecución de un plan con festivos largos de Xetra de por medio: cuenta en días de negociación, y el banco puede
 * apuntarla el día de la compra o el día de negociación siguiente. Datos inventados.
 */
class FestivosPlanesTest {

    private val viernes = plan("v", WORLD, "30.00", 5)
    private val jueves = plan("j", SP500, "30.00", 4)

    private fun ejecucion(plan: Plan, apunte: String) = ComprasAutomaticas.fechaEjecucion(plan, d(apunte))
    private fun compra(plan: Plan, apunte: String) = ComprasAutomaticas.diaDeCompra(plan, d(apunte))

    @Test
    fun semanaSanta2027ElPlanDelViernesSeCompraElMartes() {
        // Viernes Santo 26/03/2027 y lunes de Pascua 29/03: Trade Republic compra el martes 30, cuatro días después.
        assertEquals(d("2027-03-26"), ejecucion(viernes, "2027-03-30"))
        assertEquals(d("2027-03-30"), compra(viernes, "2027-03-30"))
        // Y el banco puede apuntarlo el día de negociación siguiente, el miércoles 31.
        assertEquals(d("2027-03-26"), ejecucion(viernes, "2027-03-31"))
        assertEquals(d("2027-03-30"), compra(viernes, "2027-03-31"))
        // El jueves 1 de abril ya no es esa ejecución.
        assertNull(ejecucion(viernes, "2027-04-01"))
    }

    @Test
    fun navidad2026() {
        // 24 y 25 de diciembre de 2026 (jueves y viernes) Xetra cierra: los dos planes compran el lunes 28.
        assertEquals(d("2026-12-24"), ejecucion(jueves, "2026-12-28"))
        assertEquals(d("2026-12-28"), compra(jueves, "2026-12-28"))
        assertEquals(d("2026-12-24"), ejecucion(jueves, "2026-12-29"))
        assertEquals(d("2026-12-25"), ejecucion(viernes, "2026-12-28"))
        assertEquals(d("2026-12-25"), ejecucion(viernes, "2026-12-29"))
        assertEquals(d("2026-12-28"), compra(viernes, "2026-12-29"))
        assertNull(ejecucion(viernes, "2026-12-30"))
    }

    @Test
    fun anoNuevo2027() {
        // 31 de diciembre de 2026 (jueves) y 1 de enero de 2027 (viernes) Xetra cierra: compran el lunes 4.
        assertEquals(d("2026-12-31"), ejecucion(jueves, "2027-01-04"))
        assertEquals(d("2027-01-04"), compra(jueves, "2027-01-05"))
        assertEquals(d("2027-01-01"), ejecucion(viernes, "2027-01-05"))
        assertEquals(d("2027-01-04"), compra(viernes, "2027-01-05"))
    }

    @Test
    fun sinFestivosSigueSiendoDeTresDias() {
        // Plan de los lunes y apunte del viernes 9 de enero de 2026: no es su ejecución.
        assertNull(ejecucion(plan("l", WORLD, "30.00", 1), "2026-01-09"))
        // Del viernes al lunes siguiente, sí.
        assertEquals(d("2026-01-09"), ejecucion(viernes, "2026-01-12"))
    }

    @Test
    fun laSalidaDeSemanaSantaEsLaCompraDelPlanYNoUnGasto() {
        // Con 4 días de festivos, la salida va al plan (compra con su ETF) en vez de quedarse sin plan.
        val compras = ComprasAutomaticas.deducir(
            Persona.P1, CUENTAS, listOf(mov("m1", "2027-03-30", "-30.00")), emptyList(), listOf(viernes), HistoricoPrecios.VACIO,
        )
        assertEquals("v", compras.single().planId)
        assertEquals(WORLD, compras.single().isin)
        assertEquals(d("2027-03-30"), compras.single().fecha)
    }
}
