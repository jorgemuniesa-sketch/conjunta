package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.inversiones.EtfDeLosPlanes.Decision
import es.carteraconjunta.core.inversiones.EtfDeLosPlanes.Por
import es.carteraconjunta.core.modelo.Cuadre
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * El ETF de un plan detectado, cuando se puede saber sin preguntar. Datos inventados: Ana apuntó el viernes 2 de enero de
 * 2026 lo que tenía; desde el lunes 5 salen 50 € cada lunes y 25 € cada jueves de su Trade Republic, sin concepto.
 */
class EtfDeLosPlanesTest {

    private val world = Fondo(WORLD, "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo(SP500, "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))
    private val fondos = listOf(world, sp500)
    private val historico = precios(precio(WORLD, "2026-01-02", "100"), precio(SP500, "2026-01-02", "500"))

    private fun detectado(id: String, importe: String, dia: Int, inicio: String) =
        Datos.plan(id, null, importe, dia, inicio).copy(origen = OrigenPlan.DETECTADO)

    private val lunes = detectado("d-lunes", "50.00", 1, "2026-01-05")
    private val jueves = detectado("d-jueves", "25.00", 4, "2026-01-08")

    private fun salidas(concepto: (String) -> String = { "" }): List<Movimiento> =
        listOf("2026-01-05", "2026-01-12", "2026-01-19").map { mov("l$it", it, "-50.00", descripcion = concepto("l")) } +
            listOf("2026-01-08", "2026-01-15", "2026-01-22").map { mov("j$it", it, "-25.00", descripcion = concepto("j")) }

    private fun decidir(
        movimientos: List<Movimiento>,
        planes: List<Plan>,
        partida: List<Participaciones>,
        cuadres: List<Cuadre> = emptyList(),
    ): EtfDeLosPlanes.Resultado {
        val compras = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, movimientos, partida, planes, historico, fondos = fondos)
        return EtfDeLosPlanes.decidir(CUENTAS, movimientos, planes, fondos, partida, cuadres, compras, historico)
    }

    @Test
    fun porElIsinDeSusEjecuciones() {
        val r = decidir(
            salidas { if (it == "l") "Savings plan execution IE00B4L5Y983" else "Savings plan execution IE00B5BMR087" },
            listOf(lunes, jueves),
            emptyList(),
        )
        assertEquals(setOf(Decision("d-lunes", WORLD, Por.CONCEPTO), Decision("d-jueves", SP500, Por.CONCEPTO)), r.decisiones.toSet())
    }

    @Test
    fun conUnIsinQueNoEstaEnCarteraEsperaASuAlta() {
        val r = decidir(salidas { if (it == "l") "Sparplan IE00BK5BQT80" else "" }.take(3), listOf(lunes), emptyList())
        assertTrue(r.decisiones.isEmpty())
        assertEquals(mapOf("d-lunes" to "IE00BK5BQT80"), r.esperanAlta)
    }

    @Test
    fun siLasEjecucionesDicenEtfDistintosNoSeElige() {
        val movimientos = listOf(
            mov("l1", "2026-01-05", "-50.00", descripcion = "Savings plan execution IE00B4L5Y983"),
            mov("l2", "2026-01-12", "-50.00", descripcion = "Savings plan execution IE00B5BMR087"),
            mov("l3", "2026-01-19", "-50.00"),
        )
        assertTrue(decidir(movimientos, listOf(lunes), emptyList()).decisiones.isEmpty())
    }

    @Test
    fun unUnicoEtfYUnUnicoPlanVanJuntos() {
        val r = decidir(salidas().take(3), listOf(lunes), listOf(partida(WORLD, "10", "80", "2026-01-02")))
        assertEquals(listOf(Decision("d-lunes", WORLD, Por.UNICO_ETF)), r.decisiones)
    }

    @Test
    fun unUnicoEtfQueNoCreceConElPlanNoEsElDelPlan() {
        // El cuadre del viernes 23 dice que el World no ha crecido: el plan compra otra cosa.
        val r = decidir(
            salidas().take(3),
            listOf(lunes),
            listOf(partida(WORLD, "10", "80", "2026-01-02")),
            listOf(cuadre(WORLD, "2026-01-23", "10")),
        )
        assertTrue(r.decisiones.isEmpty())
    }

    @Test
    fun conDosPlanesYUnSoloEtfNoSeSabe() {
        // Con dos planes, uno puede ser de un ETF que aún no está en Cartera.
        assertTrue(decidir(salidas(), listOf(lunes, jueves), listOf(partida(WORLD, "10", "80", "2026-01-02"))).decisiones.isEmpty())
    }

    @Test
    fun conDosEtfSinCuadresNoSeSabe() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))
        assertTrue(decidir(salidas(), listOf(lunes, jueves), partida).decisiones.isEmpty())
    }

    @Test
    fun losCuadresDicenQuePlanCompraCadaEtf() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))
        // Tres lunes de 50 € a 100 € son 1,5 del World; tres jueves de 25 € a 500 €, 0,15 del S&P 500. Trade Republic
        // compra algo más caro o más barato que el cierre: los cuadres no son exactos.
        val cuadres = listOf(cuadre(WORLD, "2026-01-23", "11.49"), cuadre(SP500, "2026-01-23", "2.1502"))
        val r = decidir(salidas(), listOf(lunes, jueves), partida, cuadres)
        assertEquals(setOf(Decision("d-lunes", WORLD, Por.CUADRES), Decision("d-jueves", SP500, Por.CUADRES)), r.decisiones.toSet())
    }

    @Test
    fun siUnPlanNoTieneCuadreQueLoConfirmeNoSeElige() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))
        // Solo hay cuadre del World, y es de antes del primer jueves: del plan de los jueves no dice nada.
        val cuadres = listOf(cuadre(WORLD, "2026-01-07", "10.5"))
        assertTrue(decidir(salidas(), listOf(lunes, jueves), partida, cuadres).decisiones.isEmpty())
    }

    @Test
    fun unPlanConEtfYUnoDetectadoSeRepartenLosEtfQueQuedan() {
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))
        val delWorld = Datos.plan("lunes-world", WORLD, "50.00", 1, "2026-01-05")
        val cuadres = listOf(cuadre(SP500, "2026-01-23", "2.15"))
        val r = decidir(salidas(), listOf(delWorld, jueves), partida, cuadres)
        assertEquals(listOf(Decision("d-jueves", SP500, Por.CUADRES)), r.decisiones)
        // Sin el cuadre que lo confirme, no: el plan nuevo podría ser de otro ETF que aún no está en Cartera.
        assertTrue(decidir(salidas(), listOf(delWorld, jueves), partida).decisiones.isEmpty())
    }

    @Test
    fun dosPlanesIgualesRecibenSuEtfDeFormaEstable() {
        // Dos planes de 30 € los viernes que Trade Republic ejecuta a la vez, sin concepto: cada viernes salen dos
        // salidas iguales. Repartir el World y el S&P 500 de una forma o de la otra dice lo mismo; antes no se elegía
        // ninguna y los dos planes se quedaban sin ETF (y fuera de la proyección).
        val a = detectado("d-a", "30.00", 5, "2026-01-09")
        val b = detectado("d-b", "30.00", 5, "2026-01-09")
        val movimientos = listOf("2026-01-09", "2026-01-16", "2026-01-23").flatMap { f ->
            listOf(mov("x$f", f, "-30.00"), mov("y$f", f, "-30.00"))
        }
        val partida = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))
        // Tres viernes de 30 € a 100 € son 0,9 del World, y a 500 €, 0,18 del S&P 500.
        val cuadres = listOf(cuadre(WORLD, "2026-01-23", "10.9"), cuadre(SP500, "2026-01-23", "2.18"))
        val esperado = setOf(Decision("d-a", WORLD, Por.CUADRES), Decision("d-b", SP500, Por.CUADRES))
        assertEquals(esperado, decidir(movimientos, listOf(a, b), partida, cuadres).decisiones.toSet())
        // En otro orden de la lista, lo mismo: decide el orden de los planes (inicio e id) y el de los ISIN.
        assertEquals(esperado, decidir(movimientos.reversed(), listOf(b, a), partida, cuadres).decisiones.toSet())
        // Sin los cuadres que los confirmen, nada.
        assertTrue(decidir(movimientos, listOf(a, b), partida).decisiones.isEmpty())
    }

    @Test
    fun soloDecideSobreLosPlanesDetectadosSinEtf() {
        val manual = Datos.plan("a-mano", null, "50.00", 1, "2026-01-05")
        assertTrue(decidir(salidas().take(3), listOf(manual), listOf(partida(WORLD, "10", "80", "2026-01-02"))).decisiones.isEmpty())
    }
}
