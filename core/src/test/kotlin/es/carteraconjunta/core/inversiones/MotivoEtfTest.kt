package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.Datos.CUENTAS
import es.carteraconjunta.core.inversiones.Datos.SP500
import es.carteraconjunta.core.inversiones.Datos.WORLD
import es.carteraconjunta.core.inversiones.Datos.compra
import es.carteraconjunta.core.inversiones.Datos.mov
import es.carteraconjunta.core.inversiones.Datos.plan
import es.carteraconjunta.core.inversiones.Datos.precio
import es.carteraconjunta.core.inversiones.Datos.precios
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

class MotivoEtfTest {

    private val fondos = listOf(
        Fondo(WORLD, "EUNL", "MSCI World inventado", Indice.WORLD, null),
        Fondo(SP500, "SXR8", "S&P 500 inventado", Indice.SP500, null),
    )
    private val historico = precios(precio(WORLD, "2026-01-02", "100"), precio(SP500, "2026-01-02", "500"))
    private val planLunes = plan("a", WORLD, "50.00", 1)

    private fun motivo(descripcion: String, importe: String = "-50.00") =
        mov("m1", "2026-01-05", importe, descripcion = descripcion).let { m ->
            val c = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(m), emptyList(), listOf(planLunes), historico, fondos = fondos).single()
            MotivoEtf.de(c, m, fondos, listOf(planLunes))
        }

    @Test
    fun porElPlan() = assertEquals(MotivoEtf.PorPlan(planLunes), motivo(""))

    @Test
    fun porElIsinDelConcepto() =
        assertEquals(MotivoEtf.PorConcepto(ConceptoInversion.Via.ISIN, conSusCifras = false), motivo("Savings plan execution IE00B5BMR087"))

    @Test
    fun porElConceptoConSusCifras() = assertEquals(
        MotivoEtf.PorConcepto(ConceptoInversion.Via.ISIN, conSusCifras = true),
        motivo("Savings plan execution IE00B4L5Y983, quantity: 0.5, price: 100.00"),
    )

    @Test
    fun porElTicker() = assertEquals(MotivoEtf.PorConcepto(ConceptoInversion.Via.TICKER, false), motivo("Sparplan EUNL"))

    @Test
    fun aManoYSinAsignar() {
        val m = mov("m1", "2026-01-07", "-30.00")
        assertEquals(MotivoEtf.AMano, MotivoEtf.de(compra("m1", "2026-01-07", "30.00", WORLD, null, asignadaPor = AsignacionCompra.MANUAL), m, fondos, emptyList()))
        assertEquals(MotivoEtf.SinAsignar, MotivoEtf.de(compra("m1", "2026-01-07", "30.00", null, null), m, fondos, emptyList()))
    }

    @Test
    fun cifrasDelConceptoConComision() {
        // Una compra suelta con sus cifras: el precio también es el del concepto.
        val m = mov("m1", "2026-01-07", "-1538.20", descripcion = "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR")
        val c = ComprasAutomaticas.deducir(Persona.P1, CUENTAS, listOf(m), emptyList(), emptyList(), historico, fondos = fondos).single()
        assertEquals(BigDecimal("512.40"), c.precio)
        assertEquals(MotivoEtf.PorConcepto(ConceptoInversion.Via.ISIN, true), MotivoEtf.de(c, m, fondos, emptyList()))
    }
}
