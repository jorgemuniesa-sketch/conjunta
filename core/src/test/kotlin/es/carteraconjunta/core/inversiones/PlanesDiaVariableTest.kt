package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Planes semanales sin día fijo: Trade Republic los ejecuta cada semana en un día distinto. Datos inventados. */
class PlanesDiaVariableTest {

    private val cualquierDia = Plan.CUALQUIER_DIA

    /** Fecha del día [diaSemana] (1 lunes … 7 domingo) de la semana [semana] contada desde el lunes 5 de enero de 2026. */
    private fun dia(semana: Int, diaSemana: Int) = d("2026-01-05").plusWeeks(semana.toLong()).plusDays(diaSemana - 1L).toString()

    /** Salidas de inversión de 30 € en los días dados, como pares (semana, día de la semana). */
    private fun inversiones(vararg dias: Pair<Int, Int>) =
        dias.mapIndexed { i, (semana, diaSemana) -> mov("m$i", dia(semana, diaSemana), "-30.00") }

    /** Salidas sin concepto de 30 € (otros gastos hasta que exista el plan). */
    private fun salidas(vararg dias: Pair<Int, Int>) =
        inversiones(*dias).map { it.copy(categoria = Categoria.OTROS_GASTOS) }

    private fun deducir(movimientos: List<Movimiento>, planes: List<Plan>) =
        ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, emptyList(), planes, HistoricoPrecios.VACIO)

    private fun proponer(movimientos: List<Movimiento>, compras: List<Compra> = emptyList(), planes: List<Plan> = emptyList()) =
        DeteccionPlanes.proponer(Persona.P1, CUENTAS, movimientos, compras, planes)

    // Dos planes de 30 € con días distintos cada semana: ningún día se repite tres semanas seguidas.
    private val dosPlanes = arrayOf(
        0 to 2, 0 to 4, 1 to 1, 1 to 3, 2 to 5, 2 to 2, 3 to 3, 3 to 4, 4 to 1, 4 to 5, 5 to 2, 5 to 3,
    )

    @Test
    fun elPlanAdmiteCualquierDiaYSigueRechazandoDiasFueraDeRango() {
        assertFalse(plan("a", WORLD, "30.00", cualquierDia).diaFijo)
        assertTrue(plan("a", WORLD, "30.00", 7).diaFijo)
        assertTrue(runCatching { plan("a", WORLD, "30.00", 8) }.isFailure)
        assertTrue(runCatching { plan("a", WORLD, "30.00", -1) }.isFailure)
    }

    @Test
    fun laSemanaIsoVaDeLunesADomingo() {
        assertEquals(d("2026-01-05"), ComprasAutomaticas.lunesDe(d("2026-01-05")))
        assertEquals(d("2026-01-05"), ComprasAutomaticas.lunesDe(d("2026-01-11")))
        assertEquals(d("2026-01-12"), ComprasAutomaticas.lunesDe(d("2026-01-12")))
    }

    @Test
    fun dosPlanesDe30EnDiasDistintosSeRepartenUnaSalidaPorSemanaYPlan() {
        val planes = listOf(plan("sp", SP500, "30.00", cualquierDia, inicio = "2025-12-01"), plan("world", WORLD, "30.00", cualquierDia))
        val compras = deducir(inversiones(*dosPlanes), planes)
        assertEquals(12, compras.size)
        // Por orden de plan (inicio, id): world empieza antes, así que se lleva la primera salida de cada semana.
        compras.groupBy { ComprasAutomaticas.lunesDe(it.fecha) }.values.forEach { semana ->
            assertEquals(listOf("world", "sp"), semana.map { it.planId })
            assertEquals(listOf(WORLD, SP500), semana.map { it.isin })
        }
    }

    @Test
    fun unPlanCuyoDiaCambiaCadaSemanaSeEmparejaSiempre() {
        val compras = deducir(inversiones(0 to 1, 1 to 3, 2 to 5, 3 to 2, 4 to 7), listOf(plan("a", WORLD, "30.00", cualquierDia)))
        assertEquals(List(5) { "a" }, compras.map { it.planId })
    }

    @Test
    fun semanaSinEjecucionNoMueveLasDemas() {
        val planes = listOf(plan("a", WORLD, "30.00", cualquierDia), plan("b", SP500, "30.00", cualquierDia))
        // Semana 1 sin nada; semana 2 solo una ejecución.
        val compras = deducir(inversiones(0 to 2, 0 to 4, 2 to 3, 3 to 1, 3 to 5), planes)
        assertEquals(listOf("a", "b", "a", "a", "b"), compras.map { it.planId })
    }

    @Test
    fun unaSalidaDeMasEnLaSemanaQuedaSinAsignar() {
        val planes = listOf(plan("a", WORLD, "30.00", cualquierDia), plan("b", SP500, "30.00", cualquierDia))
        val compras = deducir(inversiones(0 to 2, 0 to 2, 0 to 4), planes)
        assertEquals(listOf("a", "b", null), compras.map { it.planId })
        assertEquals(null, compras.last().isin)
    }

    @Test
    fun elPlanDeCualquierDiaRespetaInicioYFin() {
        val p = plan("a", WORLD, "30.00", cualquierDia, inicio = "2026-01-07", fin = "2026-01-20")
        val compras = deducir(inversiones(0 to 2, 0 to 4, 1 to 1, 2 to 3), listOf(p))
        assertEquals(listOf(null, "a", "a", null), compras.map { it.planId })
    }

    @Test
    fun conViejosPlanesDeDiaFijoLaSalidaFueraDeSuVentanaQuedaSinAsignar() {
        // Plan de los lunes y ejecución en viernes: ni el plan fijo ni nadie la empareja.
        val compras = deducir(inversiones(0 to 5), listOf(plan("a", WORLD, "30.00", 1)))
        assertEquals(listOf<String?>(null), compras.map { it.planId })
    }

    @Test
    fun detectaDosPlanesDeCualquierDia() {
        val propuestas = proponer(salidas(*dosPlanes))
        assertEquals(2, propuestas.size)
        assertTrue(propuestas.all { it.diaSemana == cualquierDia && it.importe == euros("30.00") && it.isin == null })
        assertTrue(propuestas.all { it.origen == OrigenPlan.DETECTADO && it.inicio == d("2026-01-06") })
        assertEquals(listOf("detectado-p1-3000-0-2026-01-06-1", "detectado-p1-3000-0-2026-01-06-2"), propuestas.map { it.id })
    }

    @Test
    fun detectaUnPlanCuyoDiaCambia() {
        val propuesta = proponer(salidas(0 to 1, 1 to 3, 2 to 5, 3 to 2)).single()
        assertEquals(cualquierDia, propuesta.diaSemana)
        assertEquals(d("2026-01-05"), propuesta.inicio)
    }

    @Test
    fun unaSemanaConUnaSolaEjecucionNoQuitaElSegundoPlan() {
        val dias = dosPlanes.filterNot { it == (2 to 2) }.toTypedArray()
        assertEquals(2, proponer(salidas(*dias)).size)
    }

    @Test
    fun unaSemanaSinNingunaSalidaRompeLaRacha() {
        assertTrue(proponer(salidas(0 to 1, 1 to 3, 3 to 5, 4 to 2)).isEmpty())
        // La racha empieza en la semana 3, con la salida del viernes 30.
        assertEquals(d("2026-01-30"), proponer(salidas(0 to 1, 1 to 3, 3 to 5, 4 to 2, 5 to 4)).single().inicio)
    }

    @Test
    fun unaSemanaConDuplicadosAnomalosNoProponePlanesDeMas() {
        val duplicados = Array(12) { 2 to 3 }
        assertEquals(2, proponer(salidas(*dosPlanes, *duplicados)).size)
    }

    @Test
    fun nuncaSeProponenMasDeCincoPlanesPorImporte() {
        val todas = (0..3).flatMap { semana -> List(9) { semana to 1 + it % 5 } }.toTypedArray()
        assertEquals(DeteccionPlanes.MAXIMO_PLANES, proponer(salidas(*todas)).size)
    }

    @Test
    fun unPlanDeCualquierDiaYaDadoDeAltaCuentaComoPropuesto() {
        val existente = plan("x", WORLD, "30.00", cualquierDia)
        assertEquals(1, proponer(salidas(*dosPlanes), planes = listOf(existente)).size)
        // Si ya tiene compras, sus salidas no son candidatas y no se descuenta otra vez.
        val compras = listOf(Datos.compra("otro", "2025-12-01", "30.00", WORLD, "0.3").copy(planId = "x"))
        assertEquals(2, proponer(salidas(*dosPlanes), compras, listOf(existente)).size)
    }

    @Test
    fun unPlanDeCualquierDiaPropuestoTerminaLaVisperaDeOtroDelMismoImporteQueEmpiezaDespues() {
        // El plan dado de alta empieza el lunes 2 de febrero; las cuatro semanas anteriores ya tenían la salida.
        val posterior = plan("x", WORLD, "30.00", cualquierDia, inicio = "2026-02-02")
        val propuesta = proponer(salidas(0 to 1, 1 to 3, 2 to 5, 3 to 2), planes = listOf(posterior)).single()
        assertEquals(cualquierDia, propuesta.diaSemana)
        assertEquals(d("2026-01-05"), propuesta.inicio)
        assertEquals(d("2026-02-01"), propuesta.fin)
        // Los dos planes juntos se reparten las salidas sin pisarse: uno hasta su fin y el otro desde su inicio.
        val compras = deducir(inversiones(0 to 1, 1 to 3, 2 to 5, 3 to 2, 4 to 4, 5 to 1), listOf(posterior, propuesta))
        assertEquals(List(4) { propuesta.id } + List(2) { "x" }, compras.map { it.planId })
        // Con solo dos semanas antes del plan que ya existe no hay nada que proponer.
        val pronto = plan("x", WORLD, "30.00", cualquierDia, inicio = "2026-01-19")
        assertTrue(proponer(salidas(0 to 1, 1 to 3, 2 to 5, 3 to 2), planes = listOf(pronto)).isEmpty())
    }

    @Test
    fun dosPlanesDelMismoImporteEnDiasFijosDistintosSiguenSiendoDeDiaFijo() {
        val propuestas = proponer(salidas(0 to 1, 0 to 4, 1 to 1, 1 to 4, 2 to 1, 2 to 4))
        assertEquals(listOf(1, 4), propuestas.map { it.diaSemana })
    }

    @Test
    fun unPlanDeDiaFijoConUnLunesDuplicadoProponeUnSoloPlan() {
        val lunes = arrayOf(0 to 1, 1 to 1, 1 to 1, 1 to 1, 1 to 1, 2 to 1, 3 to 1)
        assertEquals(listOf(1), proponer(salidas(*lunes)).map { it.diaSemana })
    }

    @Test
    fun laModaEligeLoMasRepetidoYConEmpateElMenor() {
        assertEquals(2, DeteccionPlanes.moda(listOf(1, 2, 2)))
        assertEquals(1, DeteccionPlanes.moda(listOf(1, 1, 2, 2)))
        assertEquals(DeteccionPlanes.MAXIMO_PLANES, DeteccionPlanes.moda(listOf(9, 9, 9)))
        assertEquals(0, DeteccionPlanes.moda(emptyList()))
    }
}
