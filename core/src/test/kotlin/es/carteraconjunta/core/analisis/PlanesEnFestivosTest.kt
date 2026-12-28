package es.carteraconjunta.core.analisis

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Vista
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Lo que falta por salir de los planes con festivos de Xetra de por medio: la compra se hace el primer día en que Xetra
 * abre, como en las compras (`ComprasAutomaticas`), y ese es el día en que sale el dinero. El 24, 25 y 31 de diciembre de
 * 2026 y el 1 de enero de 2027 Xetra cierra. Datos inventados: Luis invierte 50 € cada jueves (o cada viernes).
 */
class PlanesEnFestivosTest {

    private val jueves = plan(4, "2026-01-08")
    private val viernes = plan(5, "2026-01-09")

    private fun plan(dia: Int, inicio: String) =
        Plan("plan-$dia", Persona.P2, "IE00INVENTADO", Dinero(5_000), dia, LocalDate.parse(inicio), null, OrigenPlan.MANUAL)

    /** Lo que falta del mes de [hoy], con las [salidas] de 50 € ya apuntadas por el banco. */
    private fun faltan(plan: Plan, hoy: String, vararg salidas: String): List<Previsto> = ProximosCargos.calcular(
        salidas.map { Casa.mov(Casa.BROKER, it, -5_000, "", Categoria.INVERSION) },
        Casa.CUENTAS, Vista.P2, LocalDate.parse(hoy), listOf(plan),
    ).otros

    private fun fechas(lista: List<Previsto>) = lista.map { it.fecha.toString() }

    @Test
    fun elPlanDelJuevesDeNocheviejaYaNoSaleEnDiciembre() {
        // La del 24 se compró el lunes 28; la del 31 se compra el lunes 4 de enero: en diciembre no falta nada.
        assertEquals(emptyList<String>(), fechas(faltan(jueves, "2026-12-29", "2026-12-28")))
    }

    @Test
    fun entreNavidadYFinDeAnoFaltaUnaCompraYNoDos() {
        // Domingo 27: la del 24 sale mañana, lunes 28 (no va con retraso); la del 31, ya en enero.
        val previstas = faltan(jueves, "2026-12-27")
        assertEquals(listOf("2026-12-28"), fechas(previstas))
        assertFalse(previstas.single().atrasado)
        // El mismo lunes 28, antes de que el banco la apunte, sigue faltando.
        assertEquals(listOf("2026-12-28"), fechas(faltan(jueves, "2026-12-28")))
    }

    @Test
    fun aPrimerosDeEneroLaDeNocheviejaSeEsperaElLunes4SinRetraso() {
        val sabado = faltan(jueves, "2027-01-02", "2026-12-28")
        assertEquals(listOf("2027-01-04", "2027-01-07", "2027-01-14", "2027-01-21", "2027-01-28"), fechas(sabado))
        assertTrue(sabado.none { it.atrasado })
        // El lunes 4 todavía no está apuntada: no desaparece justo el día en que sale el dinero.
        assertEquals("2027-01-04", fechas(faltan(jueves, "2027-01-04", "2026-12-28")).first())
        // Apuntada el martes 5, ya no falta y no se lleva la del jueves 7.
        assertEquals(
            listOf("2027-01-07", "2027-01-14", "2027-01-21", "2027-01-28"),
            fechas(faltan(jueves, "2027-01-05", "2026-12-28", "2027-01-05")),
        )
    }

    @Test
    fun elPlanDelViernesConElAnoNuevoYEnSemanaSanta() {
        assertEquals(
            listOf("2027-01-04", "2027-01-08", "2027-01-15", "2027-01-22", "2027-01-29"),
            fechas(faltan(viernes, "2027-01-02", "2026-12-28")),
        )
        // Viernes Santo 26 y lunes de Pascua 29 de marzo de 2027: compra el martes 30.
        assertEquals(listOf("2027-03-30"), fechas(faltan(viernes, "2027-03-29")))
    }

    @Test
    fun sinFestivosTodoSigueIgual() {
        val lunes = plan(1, "2026-01-05")
        assertEquals(
            listOf("2026-10-05", "2026-10-12", "2026-10-19", "2026-10-26"),
            fechas(faltan(lunes, "2026-10-03")),
        )
        // Sin apuntar el martes 6, la del lunes 5 va con retraso, como hasta ahora.
        assertTrue(faltan(lunes, "2026-10-06").first().atrasado)
    }
}
