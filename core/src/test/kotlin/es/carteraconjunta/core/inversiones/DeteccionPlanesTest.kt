package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeteccionPlanesTest {

    private fun proponer(movimientos: List<Movimiento>, compras: List<Compra> = emptyList(), planes: List<Plan> = emptyList()) =
        DeteccionPlanes.proponer(Persona.P1, CUENTAS, movimientos, compras, planes)

    /** Salidas sin descripción ni categoría de inversión, los lunes desde el 5 de enero de 2026. */
    private fun lunes(vararg semanas: Int, importe: String = "-40.00", prefijo: String = "m") = semanas.map {
        mov("$prefijo$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), importe, categoria = Categoria.OTROS_GASTOS)
    }

    @Test
    fun tresSemanasSeguidasProponenUnPlan() {
        val plan = proponer(lunes(0, 1, 2)).single()
        assertEquals(Persona.P1, plan.persona)
        assertNull(plan.isin)
        assertEquals(euros("40.00"), plan.importe)
        assertEquals(1, plan.diaSemana)
        assertEquals(d("2026-01-05"), plan.inicio)
        assertNull(plan.fin)
        assertEquals(OrigenPlan.DETECTADO, plan.origen)
        assertEquals("detectado-p1-4000-1-2026-01-05-1", plan.id)
    }

    @Test
    fun tambienConSalidasDeInversionSinAsignar() {
        val movimientos = (0..2).map { mov("m$it", d("2026-01-06").plusWeeks(it.toLong()).toString(), "-25.00") }
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), emptyList(), HistoricoPrecios.VACIO)
        val plan = proponer(movimientos, compras).single()
        assertEquals(2, plan.diaSemana)
        assertEquals(euros("25.00"), plan.importe)
    }

    @Test
    fun dosSemanasNoBastan() {
        assertTrue(proponer(lunes(0, 1)).isEmpty())
    }

    @Test
    fun unaSemanaSaltadaRompeLaRacha() {
        assertTrue(proponer(lunes(0, 1, 3, 4)).isEmpty())
        assertEquals(d("2026-01-26"), proponer(lunes(0, 1, 3, 4, 5)).single().inicio)
    }

    @Test
    fun importesDistintosNoCuentanYDiasDistintosProponenUnPlanDeCualquierDia() {
        assertTrue(proponer(lunes(0) + lunes(1, importe = "-40.01") + lunes(2)).isEmpty())
        val movimientos = lunes(0) + lunes(2) + mov("martes", "2026-01-13", "-40.00", categoria = Categoria.OTROS_GASTOS)
        val plan = proponer(movimientos).single()
        assertEquals(Plan.CUALQUIER_DIA, plan.diaSemana)
        assertEquals("detectado-p1-4000-0-2026-01-05-1", plan.id)
    }

    @Test
    fun noSeProponenSalidasConDescripcionCategoriaManualOEntradas() {
        val conDescripcion = lunes(0, 1, 2).map { it.copy(descripcion = "Gimnasio") }
        val conContraparte = lunes(0, 1, 2).map { it.copy(contraparte = "Gimnasio Inventado") }
        assertTrue(proponer(conContraparte).isEmpty())
        val manuales = lunes(0, 1, 2).map { it.copy(origenCategoria = OrigenCategoria.MANUAL) }
        val entradas = lunes(0, 1, 2, importe = "40.00")
        val deP2 = lunes(0, 1, 2).map { it.copy(cuentaId = "tr-p2") }
        assertTrue(proponer(conDescripcion).isEmpty())
        assertTrue(proponer(manuales).isEmpty())
        assertTrue(proponer(entradas).isEmpty())
        assertTrue(proponer(deP2).isEmpty())
    }

    @Test
    fun inversionesAsignadasAManoNoProponenPlan() {
        val movimientos = (0..2).map { mov("m$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), "-40.00") }
        val compras = movimientos.map { compra(it.id, it.fecha.toString(), "40.00", WORLD, "0.4", asignadaPor = AsignacionCompra.MANUAL) }
        assertTrue(proponer(movimientos, compras).isEmpty())
    }

    @Test
    fun inversionesQueVanASuEtfPorElConceptoProponenPlan() {
        // Se repiten cada lunes: son un plan, y se propone para darlo de alta con el ETF de su concepto.
        val movimientos = (0..2).map {
            mov("m$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), "-40.00", descripcion = "Savings plan execution IE00B4L5Y983")
        }
        val compras = movimientos.map { compra(it.id, it.fecha.toString(), "40.00", WORLD, "0.4") }
        assertEquals(1, proponer(movimientos, compras).size)
    }

    @Test
    fun noProponeDuplicadosDePlanesExistentes() {
        assertTrue(proponer(lunes(0, 1, 2), planes = listOf(plan("a", null, "40.00", 1))).isEmpty())
        // Un plan igual que terminó antes de la racha no impide proponerlo de nuevo.
        val terminado = plan("viejo", WORLD, "40.00", 1, inicio = "2025-01-06", fin = "2025-06-30")
        assertEquals(1, proponer(lunes(0, 1, 2), planes = listOf(terminado)).size)
    }

    @Test
    fun lasEjecucionesAnterioresAlPuntoDePartidaDeUnPlanQueYaExisteNoProponenOtro() {
        // Trece lunes de un plan dado de alta. Los cuatro primeros quedan antes del punto de partida y no tienen
        // compra, pero siguen siendo ejecuciones de ese plan.
        val planes = listOf(plan("a", WORLD, "50.00", 1))
        val movimientos = (0..12).map { mov("m$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), "-50.00") }
        val partida = listOf(partida(WORLD, "10", "90", "2026-02-01"))
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, partida, planes, HistoricoPrecios.VACIO)
        assertEquals(9, compras.size)
        assertTrue(proponer(movimientos, compras, planes).isEmpty())
        // Sin ningún plan, esas mismas inversiones sin compra sí proponen uno.
        assertEquals(1, proponer(movimientos, emptyList(), emptyList()).size)
    }

    @Test
    fun unPlanQueEmpiezaDespuesDeSusPrimerasSalidasLimitaLaPropuestaASuVispera() {
        // El plan se dio de alta con inicio el 1 de marzo, pero la misma salida ya estaba los ocho lunes anteriores.
        val planes = listOf(plan("a", WORLD, "50.00", 1, inicio = "2026-03-01"))
        val movimientos = (0..12).map {
            val categoria = if (it < 8) Categoria.OTROS_GASTOS else Categoria.INVERSION
            mov("m$it", d("2026-01-05").plusWeeks(it.toLong()).toString(), "-50.00", categoria = categoria)
        }
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), planes, HistoricoPrecios.VACIO)
        assertEquals(List(5) { "a" }, compras.map { it.planId })

        val propuesta = proponer(movimientos, compras, planes).single()
        assertEquals("detectado-p1-5000-1-2026-01-05-1", propuesta.id)
        assertEquals(d("2026-01-05"), propuesta.inicio)
        assertEquals(d("2026-02-28"), propuesta.fin)
        // Igual si el plan aún no se ha llevado ninguna salida.
        assertEquals(listOf(propuesta), proponer(movimientos.take(8), emptyList(), planes))

        // Dado de alta, se lleva las ocho salidas anteriores y deja al plan sus cinco compras.
        val todasInversion = movimientos.map { it.copy(categoria = Categoria.INVERSION) }
        val despues = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, todasInversion, emptyList(), planes + propuesta, HistoricoPrecios.VACIO)
        assertEquals(List(8) { propuesta.id } + List(5) { "a" }, despues.map { it.planId })
        assertTrue(proponer(todasInversion, despues, planes + propuesta).isEmpty())
    }

    @Test
    fun conMenosDeTresSemanasAntesDelPlanQueEmpiezaDespuesNoSeProponeNada() {
        // Racha de los lunes 5, 12 y 19; el plan empieza el jueves 15 y la del 19 ya es suya.
        val planes = listOf(plan("a", WORLD, "40.00", 1, inicio = "2026-01-15"))
        assertTrue(proponer(lunes(0, 1, 2), planes = planes).isEmpty())
        // Un plan de otro día de la semana no limita la propuesta.
        val martes = listOf(plan("a", WORLD, "40.00", 2, inicio = "2026-01-15"))
        assertNull(proponer(lunes(0, 1, 2), planes = martes).single().fin)
    }

    @Test
    fun dosSalidasIgualesCadaSemanaProponenDosPlanes() {
        val planes = proponer(lunes(0, 1, 2, prefijo = "a") + lunes(0, 1, 2, prefijo = "b"))
        assertEquals(2, planes.size)
        assertEquals(setOf("detectado-p1-4000-1-2026-01-05-1", "detectado-p1-4000-1-2026-01-05-2"), planes.map { it.id }.toSet())
        // Con uno ya dado de alta, solo falta el otro.
        assertEquals(1, proponer(lunes(0, 1, 2, prefijo = "a") + lunes(0, 1, 2, prefijo = "b"), planes = planes.take(1)).size)
    }
}
