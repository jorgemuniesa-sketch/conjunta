package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.inversiones.ConceptoInversion
import es.carteraconjunta.core.inversiones.MotivoEtf
import es.carteraconjunta.core.inversiones.PropuestaEtf
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Cuenta
import es.carteraconjunta.core.modelo.EstadoCuenta
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.Movimiento
import es.carteraconjunta.core.modelo.OrigenCategoria
import es.carteraconjunta.core.modelo.OrigenMovimiento
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Titular
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Por qué cada compra va a su ETF y qué propone Cartera para lo que no tiene. Datos inventados. */
class AsignacionesTest {

    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, BigDecimal("0.20"))
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, BigDecimal("0.07"))
    private val fondos = listOf(sp500, world)
    private fun d(texto: String) = LocalDate.parse(texto)

    private fun cuenta(id: String, titular: Titular) = Cuenta(
        id, "Trade Republic", "DE", id, null, "EUR", titular, if (titular == Titular.P2) Persona.P2 else Persona.P1, null,
        null, null, null, EstadoCuenta.ACTIVA, null, "hash-$id",
    )

    private fun salida(cuenta: String, id: String, fecha: String, centimos: Long, concepto: String = "") = Movimiento(
        cuenta, id, d(fecha), Dinero(-centimos), concepto, null, OrigenMovimiento.BANCO, Categoria.INVERSION, OrigenCategoria.AUTO, null,
    )

    private fun compra(persona: Persona, id: String, isin: String?, plan: String? = null, por: AsignacionCompra = AsignacionCompra.PLAN, centimos: Long = 2500) =
        Compra(id, persona, isin, plan, d("2026-09-17"), Dinero(centimos), null, null, null, por)

    private val planDeLuis = Plan("plan-p2", Persona.P2, world.isin, Dinero(5000), 1, d("2026-09-01"), null, OrigenPlan.MANUAL)
    private val detectadoDeLuis = Plan("detectado-p2", Persona.P2, null, Dinero(2500), 4, d("2026-09-03"), null, OrigenPlan.DETECTADO)

    private val conCifras = Compra(
        "m1", Persona.P1, sp500.isin, null, d("2026-09-17"), Dinero(153_820), BigDecimal("512.40"), d("2026-09-17"),
        BigDecimal("3.000000"), AsignacionCompra.PLAN,
    )
    private val compras = listOf(
        conCifras,
        compra(Persona.P2, "m2", world.isin, plan = "plan-p2", centimos = 5000),
        compra(Persona.P2, "m3", null),
        compra(Persona.P1, "m4", "IE00BK5BQT80", centimos = 2600),
        compra(Persona.P1, "m5", world.isin, por = AsignacionCompra.MANUAL),
    )
    private val movimientos = listOf(
        salida("tr-p1", "m1", "2026-09-17", 153_820, "Kauf IE00B5BMR087 3 Stk. zu 512,40 EUR"),
        salida("tr-p2", "m2", "2026-09-14", 5000),
        salida("tr-p2", "m3", "2026-09-17", 2500),
        salida("tr-p1", "m4", "2026-09-17", 2600, "Buy trade IE00BK5BQT80 Vanguard FTSE All-World, quantity: 0.2"),
        salida("tr-p1", "m5", "2026-09-17", 2500),
    )
    private val datos = DatosPanel(
        partida = listOf(Participaciones(Persona.P2, world.isin, BigDecimal("4"), BigDecimal("90"), d("2026-09-01"), OrigenParticipaciones.MANUAL)),
        compras = compras,
        cuentas = listOf(cuenta("tr-p1", Titular.P1), cuenta("tr-p2", Titular.P2)),
    )
    private val estado = EstadoCartera.de(
        datos, fondos, listOf(planDeLuis, detectadoDeLuis), d("2026-10-01"), Instant.parse("2026-10-01T08:00:00Z"), movimientos,
    )

    @Test
    fun cadaCompraDicePorQueVaASuEtf() {
        val motivos = compras.associate { it.movimientoId to estado.motivo(it) }
        assertEquals(MotivoEtf.PorConcepto(ConceptoInversion.Via.ISIN, conSusCifras = true), motivos["m1"])
        assertEquals(MotivoEtf.PorPlan(planDeLuis), motivos["m2"])
        assertEquals(MotivoEtf.SinAsignar, motivos["m3"])
        assertEquals(MotivoEtf.PorConcepto(ConceptoInversion.Via.ISIN, conSusCifras = false), motivos["m4"])
        assertEquals(MotivoEtf.AMano, motivos["m5"])
    }

    @Test
    fun loSinEtfLlevaSuPropuesta() {
        // Luis solo tiene el World: es lo más probable de su compra sin ETF y de su plan detectado.
        assertEquals(PropuestaEtf.Propuesta(world.isin, PropuestaEtf.Por.UNICO_ETF), estado.asignaciones.propuestasCompra[Persona.P2 to "m3"])
        assertEquals(world to PropuestaEtf.Por.UNICO_ETF, estado.opciones(detectadoDeLuis).propuesta)
        // Para elegir a mano, sus ETF van delante.
        assertEquals(listOf(world, sp500), estado.fondosPara(Persona.P2))
    }

    @Test
    fun losEtfQueDiceElConceptoYNoEstanSeProponenDarDeAlta() {
        val nuevo = estado.asignaciones.nuevos.single()
        assertEquals("IE00BK5BQT80", nuevo.isin)
        // El nombre lo dice el concepto: no se inventa nada.
        assertEquals("Vanguard FTSE All-World", nuevo.nombre)
        assertEquals(1, nuevo.compras)
        assertEquals(Dinero(2600), nuevo.importe)
        assertEquals(setOf(Persona.P1), nuevo.personas)
    }
}
