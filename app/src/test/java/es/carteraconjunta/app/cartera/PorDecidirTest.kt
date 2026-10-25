package es.carteraconjunta.app.cartera

import es.carteraconjunta.core.Dinero
import es.carteraconjunta.core.Persona
import es.carteraconjunta.core.modelo.AsignacionCompra
import es.carteraconjunta.core.modelo.Compra
import es.carteraconjunta.core.modelo.Fondo
import es.carteraconjunta.core.modelo.FuentePrecio
import es.carteraconjunta.core.modelo.Indice
import es.carteraconjunta.core.modelo.OrigenParticipaciones
import es.carteraconjunta.core.modelo.OrigenPlan
import es.carteraconjunta.core.modelo.Participaciones
import es.carteraconjunta.core.modelo.Plan
import es.carteraconjunta.core.modelo.Precio
import es.carteraconjunta.core.modelo.Vista
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Lo que espera una decisión en Cartera (revisión del tester, A26): la línea plegada de Cartera y el aviso de Inicio
 * dicen «N cosas por decidir» con la misma cuenta, una por cada fila de las tarjetas de lo pendiente que pide algo.
 * Cifras inventadas.
 */
class PorDecidirTest {

    private val hoy = LocalDate.parse("2026-10-25")
    private val world = Fondo("IE00B4L5Y983", "EUNL", "MSCI World inventado", Indice.WORLD, null)
    private val sp500 = Fondo("IE00B5BMR087", "SXR8", "S&P 500 inventado", Indice.SP500, null)
    private val fondos = listOf(world, sp500)

    private fun dia(texto: String) = LocalDate.parse(texto)

    private fun compra(id: String, persona: Persona, isin: String?, fecha: String) =
        Compra(id, persona, isin, null, dia(fecha), Dinero(2_500), null, null, null, AsignacionCompra.MANUAL)

    private val planes = listOf(
        // Un plan detectado al que nadie ha dado su ETF.
        Plan("detectado", Persona.P2, null, Dinero(2_500), 4, dia("2026-09-03"), null, OrigenPlan.DETECTADO),
        // Dos planes iguales de Ana: el del World se dio por parado hace dos semanas y sigue el del S&P 500.
        Plan("parado", Persona.P1, world.isin, Dinero(3_000), 1, dia("2026-08-03"), dia("2026-10-12"), OrigenPlan.DETECTADO),
        Plan("sigue", Persona.P1, sp500.isin, Dinero(3_000), 1, dia("2026-08-03"), null, OrigenPlan.DETECTADO),
    )

    private val datos = DatosPanel(
        partida = listOf(Participaciones(Persona.P1, world.isin, BigDecimal("10"), BigDecimal("80"), dia("2026-09-01"), OrigenParticipaciones.MANUAL)),
        compras = listOf(
            // Una compra sin ETF y otra de un ETF que dice el concepto y no está dado de alta.
            compra("suelta", Persona.P2, null, "2026-10-20"),
            compra("todo", Persona.P1, "IE00BK5BQT80", "2026-10-21"),
        ),
        // El cierre del World cae a la décima parte de un día para otro: un posible split que nadie ha cuadrado.
        precios = listOf(
            Precio(world.isin, dia("2026-10-20"), BigDecimal("100"), FuentePrecio.EODHD),
            Precio(world.isin, dia("2026-10-21"), BigDecimal("10"), FuentePrecio.EODHD),
        ),
    )

    @Test
    fun cuentaUnaCosaPorCadaFilaDeLoPendiente() {
        val estado = EstadoCartera.de(datos, fondos, planes, hoy, Instant.parse("2026-10-25T10:00:00Z"))

        // Una de cada: el ETF por dar de alta, el posible split, el plan sin ETF y la compra. Los dos planes iguales están,
        // pero no cuentan: la app ya ha elegido cuál sigue y no piden nada (decisión del dueño).
        assertEquals(1, estado.asignaciones.nuevos.size)
        assertEquals(1, estado.splits.size)
        assertEquals(1, estado.gemelos.size)
        assertEquals(1, estado.detectados.size)
        assertEquals(1, estado.comprasSinAsignar.size)
        assertEquals(4, estado.porDecidir)
    }

    @Test
    fun inicioCuentaLoMismoQueCartera() = runTest {
        val enCartera = EstadoCartera.de(datos, fondos, planes, hoy, Instant.parse("2026-10-25T10:00:00Z")).porDecidir

        assertEquals(enCartera, EstadoCartera.porDecidir(datos, fondos, planes, hoy, emptyList()))
        val inicio = estadosDeInicio(flowOf(datos), hoy, deLaCartera = flowOf(DeLaCartera(fondos, planes))) { Vista.TOTAL }.toList()
        assertEquals(enCartera, inicio.last().porDecidir)
    }

    @Test
    fun losPlanesIgualesSolosNoSonNadaPorDecidirNiEnInicio() = runTest {
        val soloGemelos = DatosPanel(partida = datos.partida)
        val gemelos = planes.drop(1)
        val estado = EstadoCartera.de(soloGemelos, fondos, gemelos, hoy, Instant.parse("2026-10-25T10:00:00Z"))

        assertEquals(1, estado.gemelos.size)
        assertEquals(0, estado.porDecidir)
        assertEquals(0, EstadoCartera.porDecidir(soloGemelos, fondos, gemelos, hoy, emptyList()))
        val inicio = estadosDeInicio(flowOf(soloGemelos), hoy, deLaCartera = flowOf(DeLaCartera(fondos, gemelos))) { Vista.TOTAL }.toList()
        assertEquals(0, inicio.last().porDecidir)
    }

    @Test
    fun sinNadaPendienteEsCero() {
        val limpio = DatosPanel(partida = datos.partida)
        assertEquals(0, EstadoCartera.de(limpio, fondos, emptyList(), hoy, Instant.parse("2026-10-25T10:00:00Z")).porDecidir)
        assertEquals(0, EstadoCartera.porDecidir(limpio, fondos, emptyList(), hoy, emptyList()))
    }
}
