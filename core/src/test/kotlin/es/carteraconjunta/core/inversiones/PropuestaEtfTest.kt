package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.cuadre
import es.carteraconjunta.core.inversiones.Datos.partida
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.inversiones.PropuestaEtf.Por
import es.carteraconjunta.core.inversiones.PropuestaEtf.Propuesta
import es.carteraconjunta.core.modelo.OrigenPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** El ETF más probable de lo que aún no tiene: solo se propone. Datos inventados. */
class PropuestaEtfTest {

    private val historico = precios(precio(WORLD, "2026-01-02", "100"), precio(SP500, "2026-01-02", "500"))
    private val dosEtf = listOf(partida(WORLD, "10", "80", "2026-01-02"), partida(SP500, "2", "400", "2026-01-02"))

    // 301 € sueltos: 300 € compran 3 del World o 0,6 del S&P 500.
    private val suelta = compra("m1", "2026-01-07", "301.00", null, null)

    @Test
    fun conUnSoloEtfEsEse() {
        val p = PropuestaEtf.paraCompra(suelta, listOf(partida(WORLD, "10", "80", "2026-01-02")), emptyList(), listOf(suelta), emptyList(), historico)
        assertEquals(Propuesta(WORLD, Por.UNICO_ETF), p)
    }

    @Test
    fun conVariosEsElQueTieneDeMasEnSuCuadre() {
        val cuadres = listOf(cuadre(SP500, "2026-01-09", "2.6"), cuadre(WORLD, "2026-01-09", "10"))
        assertEquals(Propuesta(SP500, Por.CUADRE), PropuestaEtf.paraCompra(suelta, dosEtf, cuadres, listOf(suelta), emptyList(), historico))
    }

    @Test
    fun conVariosYSinCuadresNoSePropone() {
        assertNull(PropuestaEtf.paraCompra(suelta, dosEtf, emptyList(), listOf(suelta), emptyList(), historico))
    }

    @Test
    fun siLoQueSobraNoEsLaCompraNoSePropone() {
        // El S&P 500 tiene 0,2 de más, no 0,6: no es esta compra.
        val cuadres = listOf(cuadre(SP500, "2026-01-09", "2.2"))
        assertNull(PropuestaEtf.paraCompra(suelta, dosEtf, cuadres, listOf(suelta), emptyList(), historico))
    }

    @Test
    fun paraUnPlanElUnicoEtfSinPlan() {
        val detectado = plan("d", null, "25.00", 4).copy(origen = OrigenPlan.DETECTADO)
        val delWorld = plan("w", WORLD, "50.00", 1)
        assertEquals(Propuesta(SP500, Por.SIN_PLAN), PropuestaEtf.paraPlan(detectado, dosEtf, emptyList(), emptyList(), listOf(delWorld, detectado)))
        assertEquals(
            Propuesta(WORLD, Por.UNICO_ETF),
            PropuestaEtf.paraPlan(detectado, dosEtf.take(1), emptyList(), emptyList(), listOf(delWorld, detectado)),
        )
        assertNull(PropuestaEtf.paraPlan(detectado, dosEtf, emptyList(), emptyList(), listOf(detectado)))
        // De la otra persona no se mira nada.
        assertNull(PropuestaEtf.paraPlan(detectado.copy(persona = Persona.P2), dosEtf, emptyList(), emptyList(), listOf(delWorld)))
    }
}
