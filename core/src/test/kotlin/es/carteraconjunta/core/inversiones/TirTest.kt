package es.carteraconjunta.core.inversiones

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Precio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** Cifras inventadas y hechas a mano. */
class TirTest {

    private val hoy = LocalDate.parse("2026-10-02")
    private val world = "IE00B4L5Y983"

    private fun hace(dias: Long, euros: Long) = Aportacion(hoy.minusDays(dias), Dinero(euros * 100))

    private fun pct(texto: String) = BigDecimal(texto)

    @Test
    fun unaAportacionDeHaceUnAnoQueGanaUnDiezPorCiento() {
        val r = Tir.calcular(listOf(hace(365, 1_000)), Dinero(110_000), hoy)!!
        assertEquals(hoy.minusDays(365), r.desde)
        assertEquals(365, r.dias)
        assertEquals(pct("10.00"), r.periodo)
        assertEquals(pct("10.00"), r.anual)
    }

    @Test
    fun enDosAnosElVeintiunoAcumuladoEsUnDiezAlAno() {
        val r = Tir.calcular(listOf(hace(730, 1_000)), Dinero(121_000), hoy)!!
        assertEquals(pct("21.00"), r.periodo)
        assertEquals(pct("10.00"), r.anual)
    }

    @Test
    fun loAportadoHoyNoHaTenidoTiempoDeRendir() {
        // 1.000 € hace un año que ganan un 10 % y otros 1.000 € de hoy: la ganancia simple sería un 5 %, la TIR es un 10 %.
        val r = Tir.calcular(listOf(hace(365, 1_000), hace(0, 1_000)), Dinero(210_000), hoy)!!
        assertEquals(pct("10.00"), r.anual)
    }

    @Test
    fun variasAportacionesEnFechasDistintas() {
        val r = Tir.calcular(listOf(hace(400, 1_000), hace(200, 500), hace(30, 250), hace(30, 250)), Dinero(215_000), hoy)!!
        assertEquals(400, r.dias)
        assertEquals(pct("11.73"), r.periodo)
        assertEquals(pct("10.65"), r.anual)
    }

    @Test
    fun lasPerdidasSalenEnNegativo() {
        val r = Tir.calcular(listOf(hace(365, 1_000)), Dinero(90_000), hoy)!!
        assertEquals(pct("-10.00"), r.anual)
    }

    @Test
    fun conMenosDeUnAnoNoSeAnualiza() {
        val r = Tir.calcular(listOf(hace(100, 1_000)), Dinero(102_000), hoy)!!
        assertEquals(pct("2.00"), r.periodo)
        assertNull(r.anual)
    }

    @Test
    fun sinBaseNoHayRentabilidad() {
        assertNull(Tir.calcular(emptyList(), Dinero(100_000), hoy))
        // La primera aportación es de hace menos de una semana.
        assertNull(Tir.calcular(listOf(hace(6, 1_000)), Dinero(101_000), hoy))
        // Todo en el futuro o con importes que no son aportaciones.
        assertNull(Tir.calcular(listOf(Aportacion(hoy.plusDays(1), Dinero(100_000)), hace(30, 0)), Dinero(100_000), hoy))
        // Una cartera que no vale nada, o un resultado disparatado.
        assertNull(Tir.calcular(listOf(hace(365, 1_000)), Dinero.CERO, hoy))
        assertNull(Tir.calcular(listOf(hace(365, 1_000)), Dinero(1), hoy))
        assertNull(Tir.calcular(listOf(hace(30, 1_000)), Dinero(150_000), hoy))
    }

    @Test
    fun lasParticipacionesDePartidaCuentanPorLoQueValianEnSuFecha() {
        val partida = listOf(
            Participaciones(Persona.P1, world, BigDecimal("10"), BigDecimal("80"), hoy.minusDays(365), OrigenParticipaciones.MANUAL),
            Participaciones(Persona.P2, world, BigDecimal("1"), BigDecimal("90"), hoy.minusDays(10), OrigenParticipaciones.MANUAL),
        )
        val compras = listOf(
            Compra("m1", Persona.P1, world, "plan", hoy.minusDays(100), Dinero(5_000), BigDecimal("110"), hoy.minusDays(100), BigDecimal("0.454545"), AsignacionCompra.PLAN),
            Compra("m2", Persona.P2, null, null, hoy.minusDays(50), Dinero(2_500), null, null, null, AsignacionCompra.PLAN),
            Compra("m3", Persona.P1, world, "plan", hoy.plusDays(3), Dinero(5_000), null, null, null, AsignacionCompra.PLAN),
        )
        // El último cierre hasta la fecha de la partida de p1 es de dos días antes: 100 €. Costaron 80, pero valían 100.
        val precios = HistoricoPrecios(
            listOf(
                Precio(world, hoy.minusDays(367), BigDecimal("100"), FuentePrecio.EODHD),
                Precio(world, hoy.minusDays(10), BigDecimal("120"), FuentePrecio.EODHD),
            ),
        )

        val deP1 = Tir.aportaciones(setOf(Persona.P1), partida, compras, precios, hoy)!!
        assertEquals(listOf(hace(365, 1_000), hace(100, 50)), deP1)

        val deLosDos = Tir.aportaciones(setOf(Persona.P1, Persona.P2), partida, compras, precios, hoy)!!
        assertEquals(setOf(hace(365, 1_000), hace(10, 120), hace(100, 50), hace(50, 25)), deLosDos.toSet())

        // Sin precio en la fecha de una partida no se puede saber lo que valía: no hay cálculo.
        assertNull(Tir.aportaciones(setOf(Persona.P1), partida, compras, HistoricoPrecios.VACIO, hoy))
        // Quien no tiene partida no lo necesita.
        assertEquals(emptyList<Aportacion>(), Tir.aportaciones(emptySet(), partida, compras, HistoricoPrecios.VACIO, hoy))
    }
}
