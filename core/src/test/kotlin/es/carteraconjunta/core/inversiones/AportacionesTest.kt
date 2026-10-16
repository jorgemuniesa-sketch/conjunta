package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.d
import es.carteraconjunta.core.inversiones.Datos.euros
import es.carteraconjunta.core.modelo.AsignacionCompra
import org.junit.Assert.assertEquals
import org.junit.Test

/** Compras inventadas de Ana (P1) y Luis (P2) sobre unos días con foto. */
class AportacionesTest {

    private val dias = listOf("2026-10-01", "2026-10-02", "2026-10-05", "2026-10-06").map(::d)

    @Test
    fun cadaCompraVaASuDia() {
        val compras = listOf(
            compra("m1", "2026-10-02", "50", Datos.WORLD, "0.5"),
            compra("m2", "2026-10-02", "25", Datos.SP500, "0.2", persona = Persona.P2),
            compra("m3", "2026-10-06", "100", null, null, asignadaPor = AsignacionCompra.MANUAL),
        )
        assertEquals(listOf(Dinero.CERO, euros("75"), Dinero.CERO, euros("100")), Aportaciones.porPunto(dias, compras))
    }

    @Test
    fun lasDeUnDiaSinFotoVanAlSiguientePunto() {
        // El 3 y el 4 no hay foto: lo que se compró entonces es lo que sube del 2 al 5.
        val compras = listOf(compra("m1", "2026-10-03", "50", Datos.WORLD, "0.5"), compra("m2", "2026-10-04", "50", Datos.WORLD, "0.5"))
        assertEquals(listOf(Dinero.CERO, Dinero.CERO, euros("100"), Dinero.CERO), Aportaciones.porPunto(dias, compras))
    }

    @Test
    fun loDeAntesDelPrimerPuntoYDespuesDelUltimoNoSeMarca() {
        val compras = listOf(
            compra("antes", "2026-09-30", "50", Datos.WORLD, "0.5"),
            compra("primero", "2026-10-01", "20", Datos.WORLD, "0.2"),
            compra("despues", "2026-10-07", "50", Datos.WORLD, "0.5"),
        )
        assertEquals(listOf(euros("20"), Dinero.CERO, Dinero.CERO, Dinero.CERO), Aportaciones.porPunto(dias, compras))
    }

    @Test
    fun sinPuntosNoHayNada() {
        assertEquals(emptyList<Dinero>(), Aportaciones.porPunto(emptyList(), listOf(compra("m1", "2026-10-02", "50", null, null))))
        assertEquals(List(4) { Dinero.CERO }, Aportaciones.porPunto(dias, emptyList()))
    }
}
